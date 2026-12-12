package app.mcreatormobile.workspace.codegen.ftl

import app.mcreatormobile.workspace.elements.ModElement

/** Shared field readers for the data models of the data-driven element types (recipe, damage type, game rule, ...). */
abstract class ElementData(protected val el: ModElement, private val modElement: ModElementRef, protected val modId: String) {
    protected fun s(k: String, d: String = "") = el.values[k] ?: d
    protected fun i(k: String, d: Int) = el.values[k]?.trim()?.toIntOrNull() ?: d
    protected fun d(k: String, dflt: Double) = el.values[k]?.trim()?.toDoubleOrNull() ?: dflt
    protected fun b(k: String, dflt: Boolean = false) = el.values[k]?.let { it == "true" } ?: dflt
    fun valueOf(k: String) = el.values[k] ?: ""
    fun getModElement() = modElement
    open fun getName(): String = el.name
    fun getNamespace(): String = modId
    open fun isUnknown(): Boolean = false

    /** Older generators (Forge up to 1.19.x, Fabric 1.20.1) read the creative tab from the element itself instead of from the tab map. */
    val creativeTabs: TabList get() = TabLookup.tabs(el.name)
    val creativeTab: MappedValue get() = TabLookup.tab(el.name)
}

/** Which creative tab each element is in, for the current generation (set by the generator after the tab map is built). */
object TabLookup {
    var keys: Map<String, String> = emptyMap()
    var mappings: Mappings? = null
    fun keyOf(name: String): String? = keys[name]
    fun map(key: String): String = mappings?.map(key, "tabs") ?: key
    fun tabs(name: String): TabList = TabList(keyOf(name)?.let { listOf(map(it)) } ?: emptyList())
    fun tab(name: String): MappedValue = MappedValue(keyOf(name) ?: "No creative tab entry", "tabs", mappings ?: throw IllegalStateException("no mappings loaded"))
}

/**
 * An item/block reference typed in the element editor. Accepts `minecraft:diamond`, `diamond`, `Items.DIAMOND`,
 * `Blocks.STONE`, `TAG:minecraft:logs`, `CUSTOM:ruby` and the bare name of one of this mod's own elements.
 */
class MRecipeItem(raw: String, private val mappings: Mappings, ownElements: Set<String>) {
    private val value: String = raw.trim().let {
        when {
            it.isEmpty() -> ""
            it.startsWith("CUSTOM:") || it.startsWith("TAG:") || it.startsWith("Items.") || it.startsWith("Blocks.") -> it
            it in ownElements -> "CUSTOM:$it"
            it.startsWith("#") -> "TAG:" + it.removePrefix("#")
            else -> it
        }
    }
    fun isEmpty() = value.isEmpty()
    fun isAir() = value.isEmpty() || value == "Blocks.AIR"
    fun getUnmappedValue() = value
    fun getMappedValue(): String = mapped(0)
    fun getMappedValue(index: Int): String = mapped(index)
    fun asTagEntry(): String = value.removePrefix("TAG:")
    private fun mapped(index: Int): String = when {
        value.isEmpty() -> ""
        value.startsWith("Items.") || value.startsWith("Blocks.") -> {
            if (!mappings.isKnown(value, "blocksitems")) mappings.require(value, "blocksitems")
            mappings.keyOfForm(value, "blocksitems")?.let { mappings.map(it, "blocksitems", index) } ?: value
        }
        else -> value // a plain registry name is already the code the templates need
    }
    /** Why this ingredient or result cannot be written, or null. */
    fun problem(): String? {
        if (value.isEmpty()) return null
        if (value.startsWith("CUSTOM:") || value.startsWith("TAG:")) return null
        if (value.startsWith("Items.") || value.startsWith("Blocks.")) {
            return if (!mappings.hasTable("blocksitems") || mappings.keyOfForm(value, "blocksitems") != null) null else "'$value' is not an item or block of Minecraft"
        }
        if (':' in value) return null // another mod's or Minecraft's registry name
        if (!mappings.hasTable("blocksitems")) return null
        val up = value.uppercase()
        val known = listOf("Items.$up", "Blocks.$up").any { mappings.keyOfForm(it, "blocksitems") != null }
        return if (known) null else "'$value' is not an element of this mod nor a Minecraft item (write minecraft:name, modid:name, #tag or the name of one of your elements)"
    }
    override fun equals(other: Any?) = other is MRecipeItem && other.value == value
    override fun hashCode() = value.hashCode()
    override fun toString() = value
}

/** `recipe` element. Item fields hold [MRecipeItem] references; slots 0..8 are the crafting grid, row by row. */
class MRecipe(el: ModElement, private val mappings: Mappings, ref: ModElementRef, modId: String, private val own: Set<String>) : HasProblem, ElementData(el, ref, modId) {
    /** 2026.3 recipe templates ask first whether the recipe is complete; recipes with problems are already left out before generation. */
    fun isValidRecipe() = problem() == null
    private fun item(k: String) = MRecipeItem(s(k), mappings, own)
    val recipeType: String = s("recipeType", "Crafting")
    val group: String = s("group")
    val craftingBookCategory: String = s("craftingBookCategory", "MISC")
    val cookingBookCategory: String = s("cookingBookCategory", "MISC")
    val recipeShapeless = b("recipeShapeless")
    val recipeSlots: List<MRecipeItem> = (0..8).map { item("slot$it") }
    val recipeReturnStack = item("recipeReturnStack")
    val recipeRetstackSize = i("recipeRetstackSize", 1)
    val xpReward = d("xpReward", 0.5)
    val cookingTime = i("cookingTime", 200)
    val smeltingInputStack = item("smeltingInputStack"); val smeltingReturnStack = item("smeltingReturnStack")
    val blastingInputStack = item("smeltingInputStack"); val blastingReturnStack = item("smeltingReturnStack")
    val smokingInputStack = item("smeltingInputStack"); val smokingReturnStack = item("smeltingReturnStack")
    val campfireCookingInputStack = item("smeltingInputStack"); val campfireCookingReturnStack = item("smeltingReturnStack")
    val stoneCuttingInputStack = item("smeltingInputStack"); val stoneCuttingReturnStack = item("smeltingReturnStack")
    val smithingInputTemplateStack = item("smithingTemplate")
    val smithingInputStack = item("smithingBase"); val smithingInputAdditionStack = item("smithingAddition")
    val smithingReturnStack = item("smeltingReturnStack")
    val unlockingItems: List<MRecipeItem> = emptyList()
    fun hasAdvancement() = false

    /** A recipe Minecraft would refuse to load (nothing to craft from, no result, an item that does not exist) is reported instead of written. */
    override fun problem(): String? {
        fun need(what: String, i: MRecipeItem) = if (i.isAir()) "the recipe has no $what" else null
        fun tagless(what: String, i: MRecipeItem) = if (i.toString().startsWith("TAG:") || i.toString().startsWith("#")) "the $what of a recipe must be an item or block, not a tag" else null
        val (inputs, result) = when (recipeType) {
            "Crafting" -> recipeSlots to recipeReturnStack
            "Smithing" -> listOf(smithingInputStack, smithingInputAdditionStack) to smithingReturnStack
            "Smelting", "Blasting", "Smoking", "Campfire cooking", "Stone cutting" -> listOf(smeltingInputStack) to smeltingReturnStack
            else -> return "unknown recipe type '$recipeType'"
        }
        if (recipeType == "Crafting") { if (inputs.all { it.isAir() }) return "the recipe has no ingredients: put at least one item in the grid" }
        else inputs.forEach { need(if (recipeType == "Smithing") "base or addition item" else "input item", it)?.let { m -> return m } }
        need("result item", result)?.let { return it }
        tagless("result", result)?.let { return it }
        (inputs + result + smithingInputTemplateStack).firstNotNullOfOrNull { it.problem() }?.let { return "$it in recipe '${el.name}'" }
        if (recipeType == "Crafting" && recipeRetstackSize !in 1..64) return "the result count must be 1 to 64"
        return null
    }

    /** The grid with empty outer rows and columns removed (what MCreator writes as the shaped pattern). */
    fun getOptimisedRecipe(): List<List<MRecipeItem>> {
        val rows = (0..2).map { r -> (0..2).map { c -> recipeSlots[r * 3 + c] } }
        val usedRows = rows.indices.filter { r -> rows[r].any { !it.isEmpty() } }
        val usedCols = (0..2).filter { c -> rows.any { !it[c].isEmpty() } }
        if (usedRows.isEmpty()) return emptyList()
        return (usedRows.first()..usedRows.last()).map { r -> (usedCols.first()..usedCols.last()).map { c -> rows[r][c] } }
    }

    /** Pattern letters (A, B, C ...) for each distinct ingredient, in order of first use. */
    fun getPatternKeys(): Map<MRecipeItem, String> {
        val out = LinkedHashMap<MRecipeItem, String>()
        for (it in recipeSlots) if (!it.isEmpty() && it !in out) out[it] = ('A' + out.size).toString()
        return out
    }
}

/** `damagetype` element. */
class MDamageType(el: ModElement, ref: ModElementRef, modId: String) : ElementData(el, ref, modId) {
    val exhaustion = d("exhaustion", 0.1)
    val scaling: String = s("scaling", "when_caused_by_living_non_player")
    val effects: String = s("effects", "hurt")
    val normalDeathMessage: String = s("normalDeathMessage", "%1\$s died")
    val itemDeathMessage: String = s("itemDeathMessage", "%1\$s was killed by %2\$s using %3\$s")
    val playerDeathMessage: String = s("playerDeathMessage", "%1\$s was killed by %2\$s")
}

/** `gamerule` element. */
class MGameRule(el: ModElement, ref: ModElementRef, modId: String) : ElementData(el, ref, modId) {
    val displayName: String = s("displayName").ifBlank { el.name }
    val description: String = s("description")
    val type: String = s("type", "Logic")
    val category: String = s("category", "MISC")
    val defaultValueNumber = i("defaultValueNumber", 0)
    val defaultValueLogic = b("defaultValueLogic")
}

/** `painting` element; width and height are in pixels (16 per block). */
class MPainting(el: ModElement, ref: ModElementRef, modId: String) : ElementData(el, ref, modId) {
    val title: String = s("title").ifBlank { el.name }
    val author: String = s("author")
    val width = i("width", 16)
    val height = i("height", 16)
    val texture = TextureHolder(el.name, modId)
}

/** `enchantment` element (data-pack style, 1.21+). */
class MEnchantment(el: ModElement, private val mappings: Mappings, ref: ModElementRef, modId: String, own: Set<String>) : ElementData(el, ref, modId) {
    /** The display name (`data.name` in the enchantment template). */
    override fun getName(): String = s("name").ifBlank { el.name }
    val supportedItems: List<MRecipeItem> = s("supportedItems").split(',').map { it.trim() }.filter { it.isNotEmpty() }.map { MRecipeItem(it, mappings, own) }
    val supportedSlots = MappedValue(s("supportedSlots", "any"), "equipmentslots", mappings, strict = true)
    val incompatibleEnchantments: List<MappedValue> = s("incompatibleEnchantments").split(',').map { it.trim() }.filter { it.isNotEmpty() }.map { MappedValue(it, "enchantments", mappings, strict = true) }
    val weight = i("weight", 5)
    val maxLevel = i("maxLevel", 3)
    val anvilCost = i("anvilCost", 2)
    val damageModifier = i("damageModifier", 0)
    val canVillagerTrade = b("canVillagerTrade", true)
    val isCurse = b("isCurse")
    val canGenerateInLootTables = b("canGenerateInLootTables", true)
    val isTreasureEnchantment = b("isTreasureEnchantment")
    val effectsxml = ""
}
