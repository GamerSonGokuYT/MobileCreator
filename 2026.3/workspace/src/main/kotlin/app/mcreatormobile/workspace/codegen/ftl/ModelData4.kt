package app.mcreatormobile.workspace.codegen.ftl

import app.mcreatormobile.workspace.elements.ModElement

/** An item reference as the Java expression the entity/item templates want (`Items.ARROW`, or `CUSTOM:name`). */
class MMappedItem(raw: String, private val mappings: Mappings, own: Set<String>) {
    private val item = MRecipeItem(raw.trim().let { if (it.startsWith("minecraft:")) "Items." + it.removePrefix("minecraft:").uppercase() else it }, mappings, own)
    fun isEmpty() = item.isEmpty()
    fun unknown(): String? = runCatching { item.getMappedValue(0) }.exceptionOrNull()?.let { item.getUnmappedValue() }
    override fun toString(): String = if (item.getUnmappedValue().startsWith("CUSTOM:")) item.getUnmappedValue() else item.getMappedValue(0)
}

/** A sound name as the templates print it (`${data.actionSound}`), empty when none was typed. */
class MSound(private val raw: String, private val mappings: Mappings) {
    fun isEmpty() = raw.isBlank()
    fun getUnmappedValue() = raw
    fun getMappedValue(): String = if (raw.isBlank()) "" else mappings.map(raw, "sounds")
    fun getMappedValue(index: Int): String = if (raw.isBlank()) "" else mappings.map(raw, "sounds", index)
    override fun toString(): String = getMappedValue()
}

/** `projectile` element: an arrow-like entity that is shot by code or by another element. */
class MProjectile(el: ModElement, mappings: Mappings, ref: ModElementRef, modId: String, own: Set<String>) : ElementData(el, ref, modId), HasProblem {
    val projectileItem = MMappedItem(s("projectileItem", "Items.ARROW"), mappings, own)
    val actionSound = MSound(s("actionSound", "minecraft:entity.arrow.shoot").trim(), mappings)
    val power = d("power", 1.0)
    val damage = d("damage", 3.0)
    val knockback = i("knockback", 5)
    val modelWidth = d("modelWidth", 0.5)
    val modelHeight = d("modelHeight", 0.5)
    val igniteFire = b("igniteFire")
    val showParticles = b("showParticles", true)
    val disableGravity = b("disableGravity")
    val disableDiscarding = b("disableDiscarding")
    /** Custom Java entity models need a `javamodel` element, which this app does not offer; the item sprite is used. */
    val entityModel = "Default"
    val customModelTexture = ""
    fun isCustomModel() = false

    private val hit = arrayOf("x", "y", "z", "entity", "sourceentity", "immediatesourceentity", "world")
    val onHitsPlayer = procedure("onHitsPlayer", el.name, *hit)
    val onHitsEntity = procedure("onHitsEntity", el.name, *hit)
    val onHitsBlock = procedure("onHitsBlock", el.name, "x", "y", "z", "entity", "immediatesourceentity", "world")
    val onFlyingTick = procedure("onFlyingTick", el.name, "x", "y", "z", "world", "entity", "immediatesourceentity")

    private val itemProblem: String? = if (projectileItem.isEmpty()) "the projectile needs an item" else projectileItem.unknown()?.let { "unknown item '$it' (use Items.NAME, minecraft:name or one of your own items)" }
    override fun problem(): String? = itemProblem
}

enum class AnchorPoint { TOP_LEFT, TOP_CENTER, TOP_RIGHT, CENTER_LEFT, CENTER, CENTER_RIGHT, BOTTOM_LEFT, BOTTOM_CENTER, BOTTOM_RIGHT }

/** `java.awt.Color` lookalike; templates only call `getRGB()` (signed ARGB, alpha 255). */
class MColor(private val rgb: Int) {
    fun getRGB(): Int = (0xFF shl 24) or (rgb and 0xFFFFFF)
}

/**
 * One overlay component, typed as a line (`|` separated):
 * `label | text | ANCHOR | x | y | #RRGGBB | shadow [| condition]`,
 * `image | file | ANCHOR | x | y | width | height [| condition]`,
 * `sprite | file | ANCHOR | x | y | width | height | textureWidth | textureHeight | index [| condition]`.
 */
class MOverlayComponent(val type: String, val index: Int, f: List<String>, condition: Procedure, val error: String?) {
    private val num = { k: Int -> f.getOrNull(k)?.trim()?.toIntOrNull() ?: 0 }
    private val name = "${type.lowercase()}_$index"
    fun getName() = name
    val anchorPoint: AnchorPoint = f.getOrNull(2)?.trim()?.uppercase()?.let { a -> AnchorPoint.values().firstOrNull { it.name == a } } ?: AnchorPoint.TOP_LEFT
    val x = num(3)
    val y = num(4)
    val displayCondition: Procedure = condition
    // label
    private val text0 = if (type == "Label") f.getOrNull(1)?.trim().orEmpty() else ""
    fun getRenderText() = text0
    val text = Procedure()
    val color = MColor(if (type == "Label") (f.getOrNull(5)?.trim()?.removePrefix("#")?.toIntOrNull(16) ?: 0xFFFFFF) else 0xFFFFFF)
    @JvmField val hasShadow: Boolean = type == "Label" && f.getOrNull(6)?.trim()?.lowercase() != "false"
    // image / sprite
    val file: String = if (type != "Label") f.getOrNull(1)?.trim().orEmpty().removeSuffix(".png") else ""
    val image: String = "$file.png"
    val sprite: String = "$file.png"
    private val w = num(5)
    private val h = num(6)
    fun getWidth(workspace: Any?) = w
    fun getHeight(workspace: Any?) = h
    fun getTextureWidth(workspace: Any?) = if (type == "Sprite") num(7) else w
    fun getTextureHeight(workspace: Any?) = if (type == "Sprite") num(8) else h
    val spriteIndex: Procedure = FixedProcedure(if (type == "Sprite") num(9).toDouble() else 0.0)
}

/** `overlay` element: components drawn on the HUD or on top of a vanilla screen. */
class MOverlay(el: ModElement, ref: ModElementRef, modId: String) : ElementData(el, ref, modId), HasProblem {
    val overlayTarget: String = s("overlayTarget", "Ingame")
    val priority: String = s("priority", "NORMAL")
    val baseTexture: String = ""
    private val deps = arrayOf("x", "y", "z", "world", "entity")
    private fun cond(name: String): Procedure {
        if (name.isBlank()) return FixedProcedure(true)
        return procedureReturningName(name, "logic", *deps)
    }
    private fun procedureReturningName(name: String, returns: String, vararg allowed: String): Procedure =
        ProcedureTable.current.ref(el.name, name, allowed.toSet(), returns)
    val displayCondition: Procedure = procedureReturning("displayCondition", el.name, "logic", *deps).let { if (it.getName() == null) FixedProcedure(true) else it }

    private val shape = mapOf("label" to ("Label" to 7), "image" to ("Image" to 7), "sprite" to ("Sprite" to 10))
    private val parseErrors = ArrayList<String>()
    val components: List<MOverlayComponent> = s("components").lines().filter { it.isNotBlank() }.mapIndexed { i, line ->
        val f = line.split('|').map { it.trim() }
        val (type, fixed) = shape[f[0].lowercase()] ?: run { parseErrors += "component ${i + 1}: unknown kind '${f[0]}' (use label, image or sprite)"; return@mapIndexed null }
        if (f.size != fixed && f.size != fixed + 1) { parseErrors += "component ${i + 1} ($type): expected $fixed fields (plus an optional condition), found ${f.size}"; return@mapIndexed null }
        if (f.getOrNull(2)?.uppercase() !in AnchorPoint.values().map { it.name }) parseErrors += "component ${i + 1}: unknown anchor '${f.getOrNull(2)}' (${AnchorPoint.values().joinToString { it.name }})"
        val numeric = when (type) { "Label" -> listOf(3, 4); "Image" -> listOf(3, 4, 5, 6); else -> listOf(3, 4, 5, 6, 7, 8, 9) }
        numeric.filter { f[it].toIntOrNull() == null }.forEach { parseErrors += "component ${i + 1} ($type): field ${it + 1} must be a whole number" }
        if (type != "Label" && !Regex("[a-z0-9_]+(\\.png)?").matches(f[1])) parseErrors += "component ${i + 1} ($type): texture name must use a-z, 0-9 and _"
        MOverlayComponent(type, i, f, cond(f.getOrNull(fixed).orEmpty()), null)
    }.filterNotNull()

    fun getComponentsOfType(type: String): List<MOverlayComponent> = components.filter { it.type == type }
    fun hasTextures() = components.any { it.type != "Label" }
    fun getFixedTextLabels(): List<MOverlayComponent> = getComponentsOfType("Label")

    override fun problem(): String? = parseErrors.firstOrNull() ?: if (components.isEmpty()) "the overlay has no components" else null
}
