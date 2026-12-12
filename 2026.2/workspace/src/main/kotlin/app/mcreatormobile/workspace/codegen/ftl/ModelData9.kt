package app.mcreatormobile.workspace.codegen.ftl

import app.mcreatormobile.workspace.elements.ModElement

/**
 * One component of a `gui` element. Written as a line, fields separated by `|`, then optional `key=value` settings:
 * - `label | text | x | y | #RRGGBB | shadow`
 * - `tooltip | text | x | y | width | height`
 * - `textfield | hint | x | y | width | height`
 * - `button | text | x | y | width | height`
 * - `checkbox | text | x | y`
 * - `slider | prefix | suffix | x | y | width | height | min | max | start | step`
 * - `image | file | x | y | width | height`
 * - `inputslot | x | y` and `outputslot | x | y`
 * x and y count from the top-left corner of the window.
 */
open class MGuiComponent(
    val type: String, val index: Int, val id: Int, private val f: List<String>, opts: Map<String, String>, private val proc: (String, String?) -> Procedure,
) {
    private fun txt(k: Int) = f.getOrNull(k).orEmpty()
    private fun num(k: Int) = f.getOrNull(k)?.toIntOrNull() ?: 0
    private fun dbl(k: Int) = f.getOrNull(k)?.toDoubleOrNull() ?: 0.0
    private val name = "${type.lowercase()}_$index"
    fun getName() = name
    private val px = if (type == "Slider") 3 else if (type == "InputSlot" || type == "OutputSlot") 1 else 2
    val x = num(px)
    val y = num(px + 1)
    fun gx(windowWidth: Int) = x
    fun gy(windowHeight: Int) = y
    private val sizeAt = when (type) { "Slider" -> 5; "Image", "Tooltip", "TextField", "Button" -> 4; else -> -1 }
    val width = if (sizeAt >= 0) num(sizeAt) else 0
    val height = if (sizeAt >= 0) num(sizeAt + 1) else 0
    fun getWidth(workspace: Any?) = width
    fun getHeight(workspace: Any?) = height
    fun getTextureWidth(workspace: Any?) = width
    fun getTextureHeight(workspace: Any?) = height

    // text-bearing components
    private val shown = when (type) { "Label", "Tooltip", "Button", "Checkbox" -> txt(1); else -> "" }
    fun getRenderText() = shown
    val text: String = if (type == "Button" || type == "Checkbox") txt(1) else ""
    val placeholder: String = if (type == "TextField") txt(1) else ""
    val prefix: String = if (type == "Slider") txt(1) else ""
    val suffix: String = if (type == "Slider") txt(2) else ""
    val color = MColor(if (type == "Label") (txt(4).removePrefix("#").toIntOrNull(16) ?: 0xFFFFFF) else 0xFFFFFF)
    @JvmField val hasShadow: Boolean = type == "Label" && txt(5).lowercase() != "false"
    @JvmField val isUndecorated: Boolean = opts["plain"] == "true"
    val image: String = if (type == "Image") txt(1).removeSuffix(".png") + ".png" else ""
    val sprite: String = ""
    val hoveredImage: String = ""
    val min = dbl(7); val max = dbl(8); val value = dbl(9); val step = dbl(10)
    val scale = 30; val rotationX = 0; val followMouseMovement = false
    val entityModel: Procedure = Procedure()
    val spriteIndex: Procedure = FixedProcedure(0.0)

    // procedures
    val displayCondition: Procedure = proc("if", "logic") .let { if (it.getName() == null) FixedProcedure(true) else it }
    val onClick: Procedure = proc("onClick", null)
    @JvmField val isCheckedProcedure: Procedure = proc("checked", "logic")
    val whenSliderMoves: Procedure = proc("moves", null)
    val onSlotChanged: Procedure = proc("onChanged", null)
    val onTakenFromSlot: Procedure = proc("onTaken", null)
    val onStackTransfer: Procedure = proc("onTransfer", null)
    val disablePlacement: Procedure = FixedProcedure(false)
    val disablePickup: Procedure = FixedProcedure(false)
    val dropItemsWhenNotBound: Boolean = opts["drop"] != "false"
}

class InputSlot(index: Int, id: Int, f: List<String>, opts: Map<String, String>, proc: (String, String?) -> Procedure, private val limit: MRecipeItem) : MGuiComponent("InputSlot", index, id, f, opts, proc) {
    val inputLimit: MRecipeItem get() = limit
}
class OutputSlot(index: Int, id: Int, f: List<String>, opts: Map<String, String>, proc: (String, String?) -> Procedure) : MGuiComponent("OutputSlot", index, id, f, opts, proc)

/** `gui` element: a menu with a screen of labels, buttons, text fields, checkboxes, sliders, images and item slots. */
class MGui(el: ModElement, private val mappings: Mappings, ref: ModElementRef, modId: String, private val own: Set<String>) : ElementData(el, ref, modId), HasProblem {
    val type: Int = if (s("guiType", "Without inventory") == "With inventory") 1 else 0
    val width = i("width", 176)
    /** the size of the screen the GUI designer lays out in (older templates centre the window with these) */
    @JvmField val W = 427
    @JvmField val H = 240
    val height = i("height", 166)
    @JvmField val renderBgLayer = b("renderBgLayer", true)
    @JvmField val doesPauseGame = b("doesPauseGame")
    private val inventoryX = i("inventorySlotsX", 0)
    private val inventoryY = i("inventorySlotsY", 0)
    fun getInventorySlotsX() = inventoryX
    fun getInventorySlotsY() = inventoryY
    private val deps = arrayOf("x", "y", "z", "world", "entity")
    val onOpen = procedure("onOpen", el.name, *deps)
    val onTick = procedure("onTick", el.name, *deps)
    val onClosed = procedure("onClosed", el.name, *deps)

    private val errors = ArrayList<String>()
    /** (positional field count, optional settings) per kind */
    private val shape = mapOf("label" to ("Label" to 6), "tooltip" to ("Tooltip" to 6), "textfield" to ("TextField" to 6), "button" to ("Button" to 6),
        "checkbox" to ("Checkbox" to 4), "slider" to ("Slider" to 11), "image" to ("Image" to 6), "inputslot" to ("InputSlot" to 3), "outputslot" to ("OutputSlot" to 3))
    private val numericAt = mapOf("Label" to listOf(2, 3), "Tooltip" to listOf(2, 3, 4, 5), "TextField" to listOf(2, 3, 4, 5), "Button" to listOf(2, 3, 4, 5), "Checkbox" to listOf(2, 3),
        "Slider" to listOf(3, 4, 5, 6, 7, 8, 9, 10), "Image" to listOf(2, 3, 4, 5), "InputSlot" to listOf(1, 2), "OutputSlot" to listOf(1, 2))
    val components: List<MGuiComponent> = parseComponents()

    private fun parseComponents(): List<MGuiComponent> {
        val out = ArrayList<MGuiComponent>(); var slotId = 0
        for ((n, line) in s("components").lines().filter { it.isNotBlank() }.withIndex()) {
            val parts = line.split('|').map { it.trim() }
            val kind = parts[0].lowercase()
            val (type, fixed) = shape[kind] ?: run { errors += "component ${n + 1}: unknown kind '${parts[0]}' (use ${shape.keys.joinToString()})"; null } ?: continue
            val optionStart = parts.indexOfFirst { it.contains('=') && !it.contains(' ') && Regex("^[a-zA-Z]+=").containsMatchIn(it) }.let { if (it < 0) parts.size else it }
            val positional = parts.take(optionStart)
            val opts = parts.drop(optionStart).mapNotNull { kv -> kv.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0].trim() to it[1].trim() } }.toMap()
            // fields: kind first, so [fixed] counts the kind too; trailing empty text fields may be left out
            if (positional.size != fixed && !(type == "Label" && positional.size == fixed - 1)) {
                errors += "component ${n + 1} ($type): expected $fixed fields separated by |, found ${positional.size}"; continue
            }
            val f = positional + List((fixed - positional.size).coerceAtLeast(0)) { "" }
            val bad = numericAt.getValue(type).filter { f.getOrNull(it)?.toDoubleOrNull() == null && !(type == "Label" && it == 4) }
            if (bad.isNotEmpty()) { errors += "component ${n + 1} ($type): field ${bad.first() + 1} must be a number"; continue }
            if (type == "Image" && !Regex("[a-z0-9_]+(\\.png)?").matches(f[1])) { errors += "component ${n + 1} (Image): texture name must use a-z, 0-9 and _"; continue }
            val allowed = if (type.endsWith("Slot")) setOf("x", "y", "z", "world", "entity", "amount") else deps.toSet()
            val proc = { key: String, returns: String? ->
                val name = opts[key].orEmpty()
                if (name.isEmpty()) Procedure() else ProcedureTable.current.ref(el.name, name, allowed, returns)
            }
            when (type) {
                "InputSlot" -> out += InputSlot(out.size, slotId++, f, opts, proc, MRecipeItem(opts["limit"].orEmpty().let { if (it.startsWith("minecraft:")) "Items." + it.removePrefix("minecraft:").uppercase() else it }, mappings, own))
                "OutputSlot" -> out += OutputSlot(out.size, slotId++, f, opts, proc)
                else -> out += MGuiComponent(type, out.size, -1, f, opts, proc)
            }
        }
        // names count per kind, like MCreator's `label_0`, `button_1`
        return out
    }

    fun getComponentsOfType(type: String): List<MGuiComponent> = components.filter { it.type == type }
    fun getFixedTextLabels(): List<MGuiComponent> = getComponentsOfType("Label")
    fun getFixedTooltips(): List<MGuiComponent> = getComponentsOfType("Tooltip")
    fun getMaxSlotID(): Int = components.filter { it.id >= 0 }.maxOfOrNull { it.id } ?: -1
    fun hasButtonEvents() = getComponentsOfType("Button").any { it.onClick.getName() != null }
    fun hasSlotEvents() = components.any { it.id >= 0 && (it.onSlotChanged.getName() != null || it.onTakenFromSlot.getName() != null || it.onStackTransfer.getName() != null) }
    fun hasSliderEvents() = getComponentsOfType("Slider").any { it.whenSliderMoves.getName() != null }
    fun usesBackground() = renderBgLayer

    override fun problem(): String? {
        errors.firstOrNull()?.let { return it }
        if (components.isEmpty() && type == 0) return "the GUI has no components"
        if (type == 0 && components.any { it.id >= 0 }) return "slots need the 'With inventory' type"
        (components.filterIsInstance<InputSlot>()).firstNotNullOfOrNull { s -> s.inputLimit.takeIf { !it.isEmpty() }?.let { l -> if (l.getUnmappedValue().startsWith("TAG:") || l.getUnmappedValue().startsWith("CUSTOM:")) null else runCatching { l.getMappedValue(0) }.exceptionOrNull()?.let { _ -> l.getUnmappedValue() } } }
            ?.let { return "unknown item '$it' in a slot limit (use Items.NAME, minecraft:name, TAG:... or one of your items)" }
        return null
    }
}
