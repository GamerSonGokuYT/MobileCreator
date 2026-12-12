package app.mcreatormobile.workspace.codegen.ftl

import app.mcreatormobile.workspace.elements.ModElement
import java.io.File

/** A mapping table (`mappings/<name>.yaml`): unmapped value -> generator-specific code. */
class Mappings(private val tables: Map<String, Map<String, List<String>>>) {
    /** The mod id, used to turn `CUSTOM:name` sounds into `modid:name`. */
    var modId: String = ""

    private fun entry(value: String, table: String): List<String> {
        if (table == "sounds") {
            // sounds have no mapping table in the plugins: a name is used as typed, `CUSTOM:x` is the mod's own sound event
            val own = tables[table]?.get(value)
            if (own != null) return own
            return listOf(if (value.startsWith("CUSTOM:")) modId + ":" + value.removePrefix("CUSTOM:") else value)
        }
        val t = tables[table] ?: error("No mapping table '$table'")
        return t[value] ?: t["_default"] ?: error("No mapping for '$value' in '$table'")
    }

    /** First (usually only) mapped form. */
    fun map(value: String, table: String): String = entry(value, table).first()

    /** The [index]-th mapped form; a plain "a, b" string is split on commas, the last form repeats when there are fewer. */
    fun map(value: String, table: String, index: Int): String {
        val e = entry(value, table)
        val parts = if (e.size == 1) e[0].split(",").map { it.trim() } else e
        return parts.getOrElse(index) { parts.last() }
    }

    fun has(table: String) = tables.containsKey(table)
    /** The keys of [table] in file order (without the `_default` / `_...` helper entries). */
    fun keys(table: String): List<String> = tables[table]?.keys?.filter { !it.startsWith("_") }.orEmpty()
    fun contains(value: String, table: String) = tables[table]?.containsKey(value) == true

    /** Fails instead of silently falling back to the table's `_default` for a value the table does not know. */
    fun require(value: String, table: String) { if (tables[table]?.containsKey(value) != true) error("Unknown value '$value' for '$table'") }

    private val formCache = HashMap<String, Set<String>>()
    /** Every code form [table] can produce (the values side), e.g. `Blocks.OAK_LOG` for the legacy key `Blocks.LOG`. */
    private fun forms(table: String): Set<String> = formCache.getOrPut(table) { tables[table].orEmpty().values.flatMap { v -> v.flatMap { it.split(",").map(String::trim) } }.toSet() }

    /** True for a key of [table] or for one of the code forms the table produces (so modern names like `Blocks.OAK_LOG` work). */
    fun isKnown(value: String, table: String) = contains(value, table) || value in forms(table)

    fun hasTable(table: String) = tables[table]?.isNotEmpty() == true

    /**
     * The key of [table] to map a modern code form such as `Blocks.STONE_BRICKS` with (its keys are the legacy names, e.g. `Blocks.STONEBRICK`).
     * Entries whose second form is a plain name are preferred over the ones that map to a tag.
     */
    fun keyOfForm(value: String, table: String): String? {
        val t = tables[table] ?: return null
        if (t.containsKey(value)) return value
        val keys = t.entries.filter { (k, v) -> !k.startsWith("_") && v.firstOrNull()?.split(",")?.map(String::trim)?.contains(value) == true }
        return (keys.firstOrNull { !(it.value.getOrNull(1) ?: "").startsWith("#") } ?: keys.firstOrNull())?.key
    }

    /** The [index]-th mapped form of a key; a value that already is a code form is returned unchanged. */
    fun mapOrSelf(value: String, table: String, index: Int): String = if (contains(value, table)) map(value, table, index) else value

    /** Mapped forms of the vanilla blocks (`Blocks.X` keys of `blocksitems`), used to tell blocks from items. */
    val vanillaBlockForms: Set<String> by lazy {
        tables["blocksitems"].orEmpty().filterKeys { it.startsWith("Blocks.") }.values.flatMap { v -> v.flatMap { it.split(",").map(String::trim) } }.toSet()
    }

    companion object {
        fun load(dirs: List<File>): Mappings {
            val out = HashMap<String, Map<String, List<String>>>()
            for (d in dirs.reversed()) { // earlier generators (the importing one) win
                d.listFiles { f -> f.extension == "yaml" }.orEmpty().forEach { f ->
                    // tables of the same name are merged key by key; the importing generator's entries win
                    out[f.nameWithoutExtension] = out[f.nameWithoutExtension].orEmpty() + (Yaml.parse(f.readText()) as? Map<*, *>).orEmpty()
                        .entries.associate { (k, v) -> k.toString() to (if (v is List<*>) v.map { it.toString() } else listOf(v.toString())) }
                }
            }
            return Mappings(out)
        }
    }
}

/** A value that renders as its mapped code but still knows the raw value (MCreator's MappableElement). */
class MappedValue(private val raw: String, private val table: String, private val mappings: Mappings, strict: Boolean = false) {
    init { if (strict && raw.isNotBlank()) mappings.require(raw, table) }
    fun getUnmappedValue() = raw
    fun getMappedValue(): String = if (raw.isBlank()) "" else mappings.map(raw, table)
    fun getMappedValue(index: Int): String = if (raw.isBlank()) "" else mappings.map(raw, table, index)
    override fun toString() = mappings.map(raw, table)
}

/** Minecraft item/block reference as stored in a workspace (`Items.DIAMOND`, `CUSTOM:name`). */
class MItemBlock(private val raw: String) {
    fun isEmpty() = raw.isBlank()
    fun getUnmappedValue() = raw
    fun getMappedValue(): String = raw
    fun getMappedValue(index: Int): String = raw
    fun asTagEntry(): String = raw.removePrefix("TAG:")
    override fun toString() = raw
}

/** A procedure slot. Slots without a procedure have a null name, as in MCreator. */
open class Procedure(private val name: String? = null) {
    fun getName(): String? = name
    open fun getDependencies(workspace: Any?): List<Any> = emptyList()
    open fun getReturnValueType(workspace: Any?): String = ""
    open fun getFixedValue(): Any = false
}

/** A procedure slot with a fixed fallback value (NumberProcedure / LogicProcedure in MCreator). */
class FixedProcedure(private val fixed: Any, name: String? = null) : Procedure(name) {
    override fun getFixedValue(): Any = fixed
}

class ModElementRef(private val name: String, private val type: String) {
    /** The element's data model; older generators reach it as `getModElement().getGeneratableElement()`. */
    var generatable: Any? = null
    fun getGeneratableElement(): Any = generatable ?: error("element $name has no data model")
    fun getName() = name.split('_').filter { it.isNotEmpty() }.joinToString("") { it.replaceFirstChar(Char::uppercaseChar) }
    fun getTypeString() = type
    fun getType(): Any = ElementTypeRef(type)
    fun getRegistryName() = name
    fun getRegistryNameUpper() = name.uppercase()
    /** Metadata is only set by MCreator's own editors; none is set here. */
    fun getMetadata(key: String): Any? = null
}

/** Data model of an `item` or `food` element, with the names the MCreator item templates use. */
class MItem(private val el: ModElement, private val mappings: Mappings, private val modElement: ModElementRef, modId: String) {
    val creativeTabs: TabList get() = TabLookup.tabs(el.name)
    val creativeTab: MappedValue get() = TabLookup.tab(el.name)
    fun isUnknown(): Boolean = false
    private fun s(k: String, d: String = "") = el.values[k] ?: d
    private fun i(k: String, d: Int) = el.values[k]?.trim()?.toIntOrNull() ?: d
    private fun d(k: String, dflt: Double) = el.values[k]?.trim()?.toDoubleOrNull() ?: dflt
    private fun b(k: String) = el.values[k] == "true"

    fun getModElement() = modElement
    val name: String = s("displayName").ifBlank { el.name }
    val rarity: String = s("rarity", "COMMON")
    @JvmField val isFood: Boolean = el.typeId == "food"
    val nutritionalValue: Int = i("nutritionalValue", 4)
    val saturation: Double = d("saturation", 0.3)
    @JvmField val isAlwaysEdible: Boolean = b("isAlwaysEdible")
    val useDuration: Int = if (isFood) i("useDuration", 32) else 0
    val animation = MappedValue(if (isFood) s("animation", "eat") else "none", "itemuseanimations", mappings)
    val damageCount: Int = if (isFood) 0 else i("durability", 0)
    val stackSize: Int = i("maxStackSize", 64)
    val enchantability: Int = if (isFood) 0 else i("enchantability", 0)
    val immuneToFire: Boolean = !isFood && b("immuneToFire")
    val toolType: Double = 1.0
    val enableMeleeDamage = false
    val damageVsEntity = 1.0
    val attackSpeed = 4.0
    val attributeModifiers: List<Any> = emptyList()
    val repairItems: List<MItemBlock> = emptyList()
    val stayInGridWhenCrafting = false
    val damageOnCrafting = false
    @JvmField val isMusicDisc = false
    @JvmField val isPiglinCurrency = false
    val destroyAnyBlock = false
    val enableRanged = false
    val shootConstantly = false
    val rangedItemChargesPower = false
    val projectileDisableAmmoCheck = false
    val customProperties: Map<String, Any> = emptyMap()
    val specialInformation: List<String> = emptyList()
    val eatResultItem = MItemBlock("")
    val recipeRemainder = MItemBlock("")
    val guiBoundTo = ""
    val texture = TextureHolder(el.name, modId)
    val renderType = 0
    val projectile = MappedValue("", "projectiles", mappings)

    val glowCondition = Procedure()
    val openGUIOnRightClick = Procedure()
    val onRightClickedInAir = Procedure(); val onRightClickedOnBlock = Procedure(); val onFinishUsingItem = Procedure()
    val onEntityHitWith = Procedure(); val onEntitySwing = Procedure(); val onCrafted = Procedure()
    val onItemInUseTick = Procedure(); val onItemInInventoryTick = Procedure(); val onDroppedByPlayer = Procedure()
    val onItemEntityDestroyed = Procedure(); val onStoppedUsing = Procedure(); val everyTickWhileUsing = Procedure()
    val onRangedItemUsed = Procedure(); val rangedUseCondition = Procedure()

    fun hasNonDefaultAnimation() = animation.getUnmappedValue() != "none"
    @JvmField val isMeat = false
    val musicDiscAnalogOutput = 0
    val musicDiscLengthInTicks = 0
    val musicDiscMusic = MItemBlock("")
    fun hasInventory() = false
    fun hasBannerPatterns() = false
    fun hasEatResultItem() = false
    fun hasCustomEatResultItem() = false
    fun hasCustomFoodConsumable() = isFood && (animation.getUnmappedValue() !in setOf("eat", "drink") || useDuration != 32)
    fun hasNormalModel() = true
    fun hasCustomJAVAModel() = false
    fun hasCustomJSONModel() = false
    fun hasCustomOBJModel() = false
    fun hasToolModel() = false
    fun hasRangedItemModel() = false
    fun hasGUITexture() = false
    fun getModels(): List<Any> = emptyList()
    val states: List<Any> = emptyList()
    fun getItemTextureFor(x: Any?) = texture
}

/** A texture file reference; `format` fills `%s:item/%s` with the mod id and texture name. */
class TextureHolder(private val name: String, private val modId: String) {
    fun format(pattern: String) = pattern.replaceFirst("%s", modId).replaceFirst("%s", name)
    override fun toString() = name
}

/** Data model of a `tool` element (pickaxe, sword, shield, ...), with the names the MCreator tool templates use. */
class MTool(private val el: ModElement, private val modElement: ModElementRef, modId: String) {
    val creativeTabs: TabList get() = TabLookup.tabs(el.name)
    val creativeTab: MappedValue get() = TabLookup.tab(el.name)
    fun isUnknown(): Boolean = false
    private fun s(k: String, d: String = "") = el.values[k] ?: d
    private fun i(k: String, d: Int) = el.values[k]?.trim()?.toIntOrNull() ?: d
    private fun d(k: String, dflt: Double) = el.values[k]?.trim()?.toDoubleOrNull() ?: dflt
    private fun b(k: String) = el.values[k] == "true"

    fun getModElement() = modElement
    val name: String = s("displayName").ifBlank { el.name }
    val rarity: String = s("rarity", "COMMON")
    val toolType: String = s("toolType", "Pickaxe")
    /** MCreator's mining level; CUSTOM has no vanilla equivalent and falls back to IRON. */
    val blockDropsTier: String = s("tier", "IRON").let { if (it == "CUSTOM") "IRON" else it }
    val usageCount: Int = i("usageCount", 250)
    val efficiency: Double = d("efficiency", 6.0)
    val damageVsEntity: Double = d("damageVsEntity", 3.0)
    val attackSpeed: Double = d("attackSpeed", 4.0)
    val enchantability: Int = i("enchantability", 14)
    val immuneToFire: Boolean = b("immuneToFire")
    val repairItems: List<MItemBlock> = emptyList()
    val attributeModifiers: List<Any> = emptyList()
    val blocksAffected: List<MItemBlock> = emptyList()
    val stayInGridWhenCrafting = false
    val damageOnCrafting = false
    val specialInformation: List<String> = emptyList()
    val customProperties: Map<String, Any> = emptyMap()
    val texture = TextureHolder(el.name, modId)
    val renderType = 0
    val states: List<Any> = emptyList()
    val guiBoundTo = ""

    val additionalDropCondition = Procedure(); val glowCondition = Procedure()
    val onRightClickedInAir = Procedure(); val onRightClickedOnBlock = Procedure()
    val onBlockDestroyedWithTool = Procedure(); val onEntityHitWith = Procedure(); val onEntitySwing = Procedure()
    val onCrafted = Procedure(); val onItemInUseTick = Procedure(); val onItemInInventoryTick = Procedure()
    val onDroppedByPlayer = Procedure(); val onItemEntityDestroyed = Procedure()

    fun hasGUITexture() = false
    fun hasInventory() = false
    fun hasNormalModel() = true
    fun hasCustomJAVAModel() = false
    fun hasCustomJSONModel() = false
    fun hasCustomOBJModel() = false
    fun hasToolModel() = false
    fun hasRangedItemModel() = false
    fun getModels(): List<Any> = emptyList()
    fun getItemTextureFor(x: Any?) = texture
    fun getRepairItemsAsStringList(): List<String> = repairItems.map { it.toString() }
    fun getFixedSpecialInformation(): List<String> = specialInformation
}

/** Data model of an `armor` element: up to four pieces sharing one material. */
class MArmor(private val el: ModElement, private val mappings: Mappings, private val modElement: ModElementRef, private val modId: String) {
    val creativeTabs: TabList get() = TabLookup.tabs(el.name)
    val creativeTab: MappedValue get() = TabLookup.tab(el.name)
    fun isUnknown(): Boolean = false
    private fun s(k: String, d: String = "") = el.values[k] ?: d
    private fun i(k: String, d: Int) = el.values[k]?.trim()?.toIntOrNull() ?: d
    private fun d(k: String, dflt: Double) = el.values[k]?.trim()?.toDoubleOrNull() ?: dflt
    private fun b(k: String, dflt: Boolean = false) = el.values[k]?.let { it == "true" } ?: dflt

    fun getModElement() = modElement
    val name: String = s("displayName").ifBlank { el.name }
    val rarity: String = s("rarity", "COMMON")
    /** 2026.3 armor layer translucency: this app draws opaque layers. */
    val helmetTranslucency = el.values["translucentLayers"] == "true"; val bodyTranslucency = helmetTranslucency; val leggingsTranslucency = helmetTranslucency; val bootsTranslucency = helmetTranslucency
    @JvmField val enableHelmet = b("enableHelmet", true)
    @JvmField val enableBody = b("enableBody", true)
    @JvmField val enableLeggings = b("enableLeggings", true)
    @JvmField val enableBoots = b("enableBoots", true)
    val damageValueHelmet = i("damageValueHelmet", 2)
    val damageValueBody = i("damageValueBody", 6)
    val damageValueLeggings = i("damageValueLeggings", 5)
    val damageValueBoots = i("damageValueBoots", 2)
    val maxDamage = i("maxDamage", 15)
    val enchantability = i("enchantability", 9)
    val toughness = d("toughness", 0.0)
    val knockbackResistance = d("knockbackResistance", 0.0)
    val equipSound = MappedValue("", "sounds", mappings)
    val repairItems: List<MItemBlock> = emptyList()
    val attributeModifiers: List<Any> = emptyList()
    val armorTextureFile: String = el.name
    val helmetName = name + " Helmet"; val bodyName = name + " Chestplate"
    val leggingsName = name + " Leggings"; val bootsName = name + " Boots"

    val helmetImmuneToFire = false; val bodyImmuneToFire = false; val leggingsImmuneToFire = false; val bootsImmuneToFire = false
    val helmetPiglinNeutral = Procedure(); val bodyPiglinNeutral = Procedure(); val leggingsPiglinNeutral = Procedure(); val bootsPiglinNeutral = Procedure()
    val helmetSpecialInformation: List<String> = emptyList(); val bodySpecialInformation: List<String> = emptyList()
    val leggingsSpecialInformation: List<String> = emptyList(); val bootsSpecialInformation: List<String> = emptyList()
    val helmetGlowCondition = Procedure(); val bodyGlowCondition = Procedure(); val leggingsGlowCondition = Procedure(); val bootsGlowCondition = Procedure()
    val onHelmetTick = Procedure(); val onBodyTick = Procedure(); val onLeggingsTick = Procedure(); val onBootsTick = Procedure()
    val helmetItemRenderType = 0; val bodyItemRenderType = 0; val leggingsItemRenderType = 0; val bootsItemRenderType = 0
    fun hasHelmetNormalModel() = true; fun hasBodyNormalModel() = true; fun hasLeggingsNormalModel() = true; fun hasBootsNormalModel() = true
    fun hasHelmetToolModel() = false; fun hasBodyToolModel() = false; fun hasLeggingsToolModel() = false; fun hasBootsToolModel() = false
    fun getHelmetModel(): Any? = null; fun getBodyModel(): Any? = null; fun getLeggingsModel(): Any? = null; fun getBootsModel(): Any? = null
    val helmetModelName = "Default"; val bodyModelName = "Default"; val leggingsModelName = "Default"; val bootsModelName = "Default"
    val helmetModelPart = "head"; val bodyModelPart = "body"; val armsModelPartL = "left_arm"; val armsModelPartR = "right_arm"
    val leggingsModelPartL = "left_leg"; val leggingsModelPartR = "right_leg"; val bootsModelPartL = "left_leg"; val bootsModelPartR = "right_leg"
    val helmetModelTexture = ""; val bodyModelTexture = ""; val leggingsModelTexture = ""; val bootsModelTexture = ""
    val states: List<Any> = emptyList()
    fun hasGUITexture() = false
    fun hasInventory() = false
    fun getModels(): List<Any> = emptyList()
    fun getRepairItemsAsStringList(): List<String> = repairItems.map { it.toString() }
    /** Item texture of one piece (`helmet`, `body`, `leggings`, `boots`). */
    fun getItemTextureFor(piece: Any?) = TextureHolder(el.name + "_" + when (piece.toString()) { "body" -> "chestplate"; else -> piece.toString() }, modId)
    val texture = TextureHolder(el.name, modId)
    fun enabledPieces(): List<String> = listOfNotNull(
        "helmet".takeIf { enableHelmet }, "chestplate".takeIf { enableBody }, "leggings".takeIf { enableLeggings }, "boots".takeIf { enableBoots })
}

/** Data model of a `block` element (a plain full cube with one texture), with the names the MCreator block templates use. */
/** Suffixes of the per-face block textures, in the order the editor lists them. */
val FACE_SUFFIXES = listOf("top", "left", "front", "right", "back")

class MBlock(private val el: ModElement, private val mappings: Mappings, private val modElement: ModElementRef, private val modId: String, own: Set<String> = emptySet(), private val multipartSupported: Boolean = true) : HasProblem {
    val creativeTabs: TabList get() = TabLookup.tabs(el.name)
    val creativeTab: MappedValue get() = TabLookup.tab(el.name)
    /** 2026.3 block options this app does not edit: no forced redstone conduction, no multipart block states. */
    val forceRedstoneConductor = el.values["forceRedstoneConductor"] == "true"
    /** Block states: custom properties and one model per state (text fields `blockProperties`, `blockStates`). */
    private val blockStates = BlockStates(s("blockProperties"), s("blockStates"), el.name, modId, TextureHolder(el.name, modId), s("blockStateShapes"))
    private val shapeParsed = BoxShape.parse(s("blockShape"), Regex("\\n"))
    private val shape: BoxShape? = shapeParsed.first
    val multipartModel = el.values["multipartModel"] == "true" && blockStates.stateCount > 0
    private val definedStates: List<StateModel> = if (multipartModel) blockStates.parts() else blockStates.combinations()
    override fun problem(): String? = blockStates.problems.firstOrNull() ?: shapeParsed.second
        ?: if (el.values["multipartModel"] == "true" && !multipartSupported) "this generator cannot write multipart block states; switch off 'multipart model' or use another generator" else null
    /** Texture keys of the states, in state order (for the texture files). */
    fun stateTextureKeys(): List<String> = (0 until blockStates.stateCount).map { blockStates.stateTextureKey(it) }
    fun isUnknown(): Boolean = false
    private fun s(k: String, d: String = "") = el.values[k] ?: d
    private fun i(k: String, d: Int) = el.values[k]?.trim()?.toIntOrNull() ?: d
    private fun d(k: String, dflt: Double) = el.values[k]?.trim()?.toDoubleOrNull() ?: dflt
    private fun b(k: String) = el.values[k] == "true"

    fun getModElement() = modElement
    val name: String = s("displayName").ifBlank { el.name }
    val hardness = d("hardness", 1.0)
    val resistance = d("resistance", 10.0)
    val slipperiness = d("slipperiness", 0.6)
    val speedFactor = d("speedFactor", 1.0)
    val jumpFactor = d("jumpFactor", 1.0)
    val luminance = FixedProcedure(i("lightLevel", 0))
    val requiresCorrectTool = b("requiresTool")
    val destroyTool: String = s("destroyTool", "Not specified")
    val unbreakable = b("unbreakable")

    // block characteristics left at MCreator's defaults
    /** null like MCreator (no base block type); templates test `data.blockBase??` */
    val blockBase: String? = null
    fun renderType() = 10
    fun getRenderType() = 10
    val rotationMode = 0
    val customModelName = "Normal"
    val tintType = "No tint"
    @JvmField val isItemTinted = false
    val hasTransparency = false
    /** Older generators (Forge up to 1.18, Fabric 1.21.x) pick the render layer from this instead of renderType. */
    val transparencyType: String get() = if (el.values["renderType"] == "TRANSLUCENT") "TRANSLUCENT" else "SOLID"
    val useLootTableForDrops = true
    val hasCustomOpacity = false
    val lightOpacity = i("lightOpacity", 15)
    val emissiveRendering = false
    val displayFluidOverlay = false
    val offsetType = "NONE"
    val reactionToPushing = "NORMAL"
    val noteBlockInstrument = MappedValue("harp", "noteblockinstruments", mappings)
    val colorOnMap = "DEFAULT"
    val aiPathNodeType = "DEFAULT"
    val blockSetType = "STONE"
    val beaconColorModifier: Any? = null
    @JvmField val isLadder = false
    @JvmField val isNotColidable = b("isNotColidable")
    @JvmField val isReplaceable = b("isReplaceable")
    @JvmField val isWaterloggable = false
    val hasGravity = b("hasGravity")
    val tickRandomly = false
    val tickRate = 10
    val canProvidePower = false
    val canRedstoneConnect = false
    val inventoryComparatorPower = false
    val inventoryDropWhenDestroyed = true
    val sensitiveToVibration = false
    @JvmField val isBonemealable = false
    val enablePitch = false
    val ignitedByLava = false
    val flammability = i("flammability", 0)
    val fireSpreadSpeed = i("fireSpreadSpeed", 0)
    /** 2026.3 writes flammability as a NeoForge data map for blocks that are flammable. */
    fun isFlammable() = flammability > 0 || fireSpreadSpeed > 0
    fun blocksMotion() = !isNotColidable
    /** 2026.3 stripping (axe) result: a block or `CUSTOM:` element the axe turns this block into. */
    fun hasStrippingResult() = !strippingResult.isEmpty()
    val enchantPowerBonus = d("enchantPowerBonus", 0.0)
    val connectedSides = false
    val plantsGrowOn = false
    val leavesParticleType = "none"
    val leavesParticleChance = 0.0
    val guiBoundTo = ""
    val generateFeature = false
    val restrictionBiomes: List<Any> = emptyList()
    val boundingBoxes: List<Any> = shape?.boxes.orEmpty()
    val customProperties: List<PropEntry> = blockStates.defaults
    val specialInformation: List<String> = emptyList()
    val dropAmount = 1
    val xpAmountMin = 0
    val xpAmountMax = 0
    @JvmField val hasBlockItem = true
    val creativePickItem = MItemBlock("")
    val pottedPlant = MItemBlock("")
    val strippingResult = MRecipeItem(s("strippingResult"), mappings, own)
    val plantsGrowOnBlocks: List<Any> = emptyList()
    /** A sound typed in the editor, or the stone one when only some of the five sounds are set. */
    private fun customSound(k: String, vanilla: String) = s(k).trim().ifEmpty { "minecraft:$vanilla" }
    val soundOnStep = MappedValue(s("soundOnStep", "STONE"), "stepsounds", mappings)
    val breakSound = MappedValue(customSound("breakSound", "block.stone.break"), "sounds", mappings)
    val stepSound = MappedValue(customSound("stepSound", "block.stone.step"), "sounds", mappings)
    val placeSound = MappedValue(customSound("placeSound", "block.stone.place"), "sounds", mappings)
    val hitSound = MappedValue(customSound("hitSound", "block.stone.hit"), "sounds", mappings)
    val fallSound = MappedValue(customSound("fallSound", "block.stone.fall"), "sounds", mappings)
    @JvmField val isCustomSoundType = listOf("breakSound", "stepSound", "placeSound", "hitSound", "fallSound").any { s(it).isNotBlank() }

    val texture = TextureHolder(el.name, modId)
    val itemTexture = TextureHolder("", modId)
    /** One texture per face (top, left, front, right, back; the main texture is the bottom) when `faceTextures` is on. */
    private val perFace = el.values["faceTextures"] == "true"
    fun faceTextureKeys(): List<String> = if (perFace) FACE_SUFFIXES.map { "${el.name}_$it" } else emptyList()
    private fun face(suffix: String) = if (perFace) TextureHolder("${el.name}_$suffix", modId) else texture
    fun textureTop() = face("top"); fun textureLeft() = face("left"); fun textureFront() = face("front")
    fun textureRight() = face("right"); fun textureBack() = face("back")
    fun getParticleTexture() = texture
    fun getTextureMap(): Map<String, Any> = emptyMap()
    /** Multipart: the parts; otherwise every property combination the states use (the generator names model files by list position). */
    fun getDefinedStates(): List<Any> = definedStates
    /** States with their own collision shape are not editable here. */
    fun getDefinedStatesWithCustomShape(): List<Any> = definedStates.filter { it.hasCustomShape() }
    /** The block's own shape; without one it is the full cube (states that have their own shape still fall back to it). */
    fun positiveBoundingBoxes(): List<MBox> = shape?.positiveBoundingBoxes() ?: listOf(MBox(0.0, 0.0, 0.0, 16.0, 16.0, 16.0, false))
    fun negativeBoundingBoxes(): List<MBox> = shape?.negativeBoundingBoxes().orEmpty()
    /** A text, because the template asks it `?contains(name)`; a name that is part of another can only make a property count as used, which is safe. */
    fun getPropertiesUsedInStates(): String = blockStates.usedProperties.joinToString(",") { it.getName() }
    fun getStateCombinations(): List<Any> = definedStates
    fun getLeavesParticleColor(): Any? = null
    fun getProvidedBlocks(): List<String> = listOf(modId + ":" + el.name)
    fun getDefaultDrop(): Any = MItemBlock("CUSTOM:" + el.name)
    fun getWallName() = name + "Wall"
    fun getWallRegistryNameUpper() = el.name.uppercase() + "_WALL"
    fun hasDefaultDrop() = true
    fun hasDefaultDropPool() = true
    fun dropsWithSilkTouch() = false
    fun dropsWithShears() = false
    fun generateLootTable() = true
    fun isFullCube() = shape?.isFullCube() ?: true
    fun isBoundingBoxEmpty() = false
    fun isDoubleBlock() = false
    fun isSign() = false
    fun shouldDisableOffset() = false
    fun shouldOpenGUIOnRightClick() = false
    fun shouldScheduleTick() = false
    fun hasInventory() = false
    fun hasSpecialInformation(w: Any?) = false
    fun hasCustomItemProperties() = false
    fun hasCustomJAVAModel() = false

    val additionalHarvestCondition = Procedure(); val bonemealSuccessCondition = Procedure(); val isBonemealTargetCondition = Procedure()
    val placingCondition = Procedure(); val emittedRedstonePower = FixedProcedure(0)
    val onBlockAdded = Procedure(); val onBlockPlayedBy = Procedure(); val onBonemealSuccess = Procedure()
    val onDestroyedByExplosion = Procedure(); val onDestroyedByPlayer = Procedure(); val onEntityCollides = Procedure()
    val onEntityFallsOn = Procedure(); val onEntityWalksOn = Procedure(); val onHitByProjectile = Procedure()
    val onNeighbourBlockChanges = Procedure(); val onRandomUpdateEvent = Procedure(); val onRedstoneOff = Procedure()
    val onRedstoneOn = Procedure(); val onRightClicked = Procedure(); val onStartToDestroy = Procedure(); val onTickUpdate = Procedure()
}

/** Data model of a `mob` element (MCreator "living entity") using a vanilla base model and AI. */
class MLivingEntity(private val el: ModElement, private val mappings: Mappings, private val modElement: ModElementRef, private val modId: String) : HasProblem {
    /** The model of the mob: one of the game's own (see [JavaModelSpec.BUILT_IN]) or the class of a `javamodel` element. */
    val mobModelName: String = el.values["mobModelName"].orEmpty().trim().ifEmpty { "Default" }
    override fun problem(): String? =
        if (parsedAnimations.second != null) parsedAnimations.second
        else if (mobModelName in JavaModelSpec.BUILT_IN || mobModelName in JavaModelSpec.known) null
        else "model '$mobModelName' is neither a built-in model (${JavaModelSpec.BUILT_IN.joinToString()}) nor the class of a model element"
    val creativeTabs: TabList get() = TabLookup.tabs(el.name)
    val creativeTab: MappedValue get() = TabLookup.tab(el.name)
    fun isUnknown(): Boolean = false
    private fun s(k: String, d: String = "") = el.values[k] ?: d
    private fun i(k: String, d: Int) = el.values[k]?.trim()?.toIntOrNull() ?: d
    private fun d(k: String, dflt: Double) = el.values[k]?.trim()?.toDoubleOrNull() ?: dflt
    private fun b(k: String, dflt: Boolean = false) = el.values[k]?.let { it == "true" } ?: dflt
    private fun sound(k: String) = MappedValue(s(k), "sounds", mappings)

    fun getModElement() = modElement
    val mobName: String = s("mobName").ifBlank { el.name }
    val mobLabel = ""
    internal val spawnTypeRaw: String = s("mobSpawningType", "monster")
    val mobSpawningType = MappedValue(spawnTypeRaw, "mobspawntypes", mappings)
    val mobBehaviourType = "Mob"
    val mobCreatureType = "UNDEFINED"
    val aiBase = "(none)"
    val mobModelTexture: String = el.name + ".png"
    val modelLayers: List<Any> = emptyList()
    private val parsedAnimations = JavaModelSpec.parseMobAnimations(el.values["mobAnimations"].orEmpty())
    val animations: List<Any> = parsedAnimations.first
    val visualScale = FixedProcedure(1)
    val boundingBoxScale = FixedProcedure(1)
    val modelShadowSize = 0.5
    val mountedYOffset = 0.0
    val stepHeight = 0.6
    val spawnEggTexture = TextureHolder(el.name + "_spawn_egg", modId)
    @JvmField val hasSpawnEgg = true
    val spawnEggBaseColor = MColor(el.values["spawnEggBaseColor"]?.removePrefix("#")?.toIntOrNull(16) ?: 0x4A6B3A)
    val spawnEggDotColor = MColor(el.values["spawnEggDotColor"]?.removePrefix("#")?.toIntOrNull(16) ?: 0xD9D2B8)
    val hasAI = b("hasAI", true)
    /** The AI behaviours picked in the editor (aiPreset = custom); null means the default set by category. */
    fun customAi(): Set<String>? = if (el.values["aiPreset"] != "custom") null else buildSet {
        if (b("aiSwim", true)) add("swim"); if (b("aiMelee")) add("melee"); if (b("aiPanic", true)) add("panic"); if (b("aiWander", true)) add("wander")
        if (b("aiWatchPlayer", true)) add("watch"); if (b("aiLookAround", true)) add("look"); if (b("aiLeap")) add("leap")
        if (b("aiAvoidPlayer")) add("avoid"); if (b("aiEatGrass")) add("eat")
    }
    val aiSpeedValue: Double get() = d("aiSpeed", 1.0)
    @JvmField val isBoss = b("isBoss")
    val bossBarColor = "PINK"
    val bossBarType = "PROGRESS"
    val health = d("health", 10.0)
    val movementSpeed = d("movementSpeed", 0.3)
    val attackStrength = d("attackStrength", 3.0)
    val attackKnockback = d("attackKnockback", 0.0)
    val armorBaseValue = d("armorBaseValue", 0.0)
    val followRange = d("followRange", 16.0)
    val knockbackResistance = d("knockbackResistance", 0.0)
    val xpAmount = i("xpAmount", 0)
    val spawnThisMob = b("spawnThisMob", true)
    val spawningProbability = i("spawningProbability", 20)
    val minNumberOfMobsPerGroup = i("minNumberOfMobsPerGroup", 4)
    val maxNumberOfMobsPerGroup = i("maxNumberOfMobsPerGroup", 4)
    val doesDespawnWhenIdle = b("doesDespawnWhenIdle", true)
    val spawnInDungeons = false
    val restrictionBiomes: List<Any> = emptyList()
    val ridable = b("ridable"); val canControlForward = false; val canControlStrafe = false
    val breedable = b("breedable"); val tameable = false
    val breedTriggerItems: List<Any> = emptyList()
    val waterMob = b("waterMob"); val flyingMob = b("flyingMob"); val breatheUnderwater = FixedProcedure(b("breatheUnderwater"))
    val pushedByFluids = FixedProcedure(true); val disableCollisions = false; val solidBoundingBox = FixedProcedure(false)
    val immuneToFire = b("immuneToFire"); val immuneToArrows = b("immuneToArrows")
    val immuneToExplosion = b("immuneToExplosion"); val immuneToFallDamage = b("immuneToFallDamage")
    val immuneToAnvil = false; val immuneToCactus = b("immuneToCactus"); val immuneToDragonBreath = false; val immuneToDrowning = b("immuneToDrowning")
    val immuneToLightning = false; val immuneToPlayer = false; val immuneToPotions = b("immuneToPotions"); val immuneToTrident = false; val immuneToWither = b("immuneToWither")
    val sensitiveToVibration = false; val vibrationSensitivityRadius = FixedProcedure(16); val vibrationalEvents: List<String> = emptyList()
    val ranged = false; val rangedItemType = "Default item"; val rangedAttackItem = MItemBlock("")
    val rangedAttackInterval = 20; val rangedAttackRadius = 10.0
    val raidSpawnsCount: List<Any> = emptyList(); val raidCelebrationSound = sound("raidCelebrationSound")
    val inventorySize = 0; val inventoryStackSize = 64; val guiBoundTo = ""
    val livingSound = sound("livingSound"); val hurtSound = sound("hurtSound"); val deathSound = sound("deathSound"); val stepSound = sound("stepSound")
    val mobDrop = MItemBlock("")
    val equipmentMainHand = MItemBlock(""); val equipmentOffHand = MItemBlock(""); val equipmentHelmet = MItemBlock("")
    val equipmentBody = MItemBlock(""); val equipmentLeggings = MItemBlock(""); val equipmentBoots = MItemBlock("")
    val entityDataEntries: List<Any> = emptyList()

    val onInitialSpawn = Procedure(); val onMobTickUpdate = Procedure(); val onPlayerCollidesWith = Procedure()
    val onReceivedVibration = Procedure(); val onRightClickedOn = Procedure(); val onStruckByLightning = Procedure()
    val whenMobDies = Procedure(); val whenMobFalls = Procedure(); val whenMobIsHurt = Procedure(); val whenThisMobKillsAnother = Procedure()
    val canReceiveVibrationCondition = Procedure(); @JvmField val isShakingCondition = Procedure()
    val transparentModelCondition = Procedure(); val spawningCondition = Procedure()

    val modelWidth = 0.6
    val modelHeight = 1.8
    val trackingRange = 64
    fun hasCustomProjectile() = false
    fun isBuiltInModel() = mobModelName in JavaModelSpec.BUILT_IN
    fun isCustomModel() = false
    fun isAnyRaft() = false
    fun hasInventory() = false
}

/** `modElement.getType()`: templates only ask for its registry name (`block`, `plant`, `fluid`...). */
class ElementTypeRef(private val type: String) { fun getRegistryName() = type }
