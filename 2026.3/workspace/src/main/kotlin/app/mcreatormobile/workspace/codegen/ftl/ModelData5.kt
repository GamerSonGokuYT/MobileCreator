package app.mcreatormobile.workspace.codegen.ftl

import app.mcreatormobile.workspace.elements.ModElement

/** A block reference typed as `minecraft:dirt`, `Blocks.DIRT`, `TAG:minecraft:dirt` or the name of one of this mod's blocks. */
internal fun mappedBlock(raw: String, mappings: Mappings, own: Set<String>): MRecipeItem =
    MRecipeItem(raw.trim().let { if (it.startsWith("minecraft:")) "Blocks." + it.removePrefix("minecraft:").uppercase() else it }, mappings, own)

/** The first item of [items] the generator's block mappings do not know (tags and own elements are always fine). */
internal fun unknownBlock(items: List<MRecipeItem>): String? = items.firstNotNullOfOrNull {
    runCatching { it.getMappedValue(1) }.exceptionOrNull()?.let { _ -> it.getUnmappedValue() }
}

/** Biome ids as typed (`minecraft:plains`, `plains`, a name of one of this mod's biomes), comma or line separated. */
internal fun biomeIds(text: String, modId: String, ownBiomes: Set<String>): List<String> =
    text.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }.map { if (':' in it) it else if (it in ownBiomes) "$modId:$it" else "minecraft:$it" }

/** `#RRGGBB` as a colour the templates can ask for red, green and blue. */
class MRgb(private val rgb: Int) {
    fun getRed() = (rgb shr 16) and 255
    fun getGreen() = (rgb shr 8) and 255
    fun getBlue() = rgb and 255
    override fun toString() = "#%06X".format(rgb and 0xFFFFFF)
}

private val BLOCK_EVENT = arrayOf("x", "y", "z", "world", "blockstate")
private val BLOCK_ENTITY_EVENT = arrayOf("x", "y", "z", "world", "entity", "blockstate")

/** A text choice that templates compare (`== "WATER"`), print, or call `equals(...)`/`toString()` on. */
class MChoice(private val raw: String) {
    override fun toString() = raw
    override fun equals(other: Any?) = other == raw || (other is MChoice && other.raw == raw)
    override fun hashCode() = raw.hashCode()
}

/** `plant` element: a block-like plant (flower, grass, tall plant, crop-like column or sapling) with its own world generation. */
class MPlant(el: ModElement, private val mappings: Mappings, ref: ModElementRef, modId: String, own: Set<String>, ownBiomes: Set<String>, ownFeatures: Set<String>) : ElementData(el, ref, modId), HasProblem {
    override fun getName(): String = s("displayName").ifBlank { el.name }
    val plantType: String = s("plantType", "normal")
    val useLootTableForDrops = true
    val forceRedstoneConductor = false
    val hardness = d("hardness", 0.0)
    val resistance = d("resistance", 0.0)
    val speedFactor = d("speedFactor", 1.0)
    val jumpFactor = d("jumpFactor", 1.0)
    val luminance = i("lightLevel", 0)
    val unbreakable = b("unbreakable")
    val emissiveRendering = b("emissiveRendering")
    val offsetType: String = s("offsetType", "NONE")
    val isSolid = b("isSolid")
    val forceTicking = b("forceTicking")
    val flammability = i("flammability", 100)
    val fireSpreadSpeed = i("fireSpreadSpeed", 60)
    fun isFlammable() = flammability > 0 || fireSpreadSpeed > 0
    /** Plants have no collision box. */
    fun blocksMotion() = false
    fun hasStrippingResult() = !strippingResult.isEmpty()
    val ignitedByLava = b("ignitedByLava")
    val soundOnStep = MappedValue(s("soundOnStep", "PLANT"), "stepsounds", mappings)
    @JvmField val isCustomSoundType = false
    val breakSound = MappedValue("", "sounds", mappings)
    val stepSound = MappedValue("", "sounds", mappings)
    val placeSound = MappedValue("", "sounds", mappings)
    val hitSound = MappedValue("", "sounds", mappings)
    val fallSound = MappedValue("", "sounds", mappings)
    @JvmField val isReplaceable = b("isReplaceable", true)
    @JvmField val isBonemealable = b("isBonemealable")
    @JvmField val hasBlockItem = true
    private val waterloggable = b("isWaterloggable")
    fun isWaterloggable() = waterloggable
    val tintType: String = s("tintType", "No tint")
    @JvmField val isItemTinted = tintType != "No tint"
    fun isBlockTinted() = tintType != "No tint"
    val colorOnMap = "DEFAULT"
    val aiPathNodeType = "DEFAULT"
    val creativePickItem = MItemBlock("")
    val strippingResult = MRecipeItem(s("strippingResult"), mappings, own)
    val blockBase = ""
    val rotationMode = 0
    val enablePitch = false
    val hasTileEntity = false
    val customBoundingBox = false
    val boundingBoxes: List<Any> = emptyList()
    val specialInformation: List<String> = emptyList()
    fun hasSpecialInformation(w: Any?) = false
    fun hasCustomItemProperties() = false
    fun isBoundingBoxEmpty() = true
    fun isDoubleBlock() = plantType == "double"
    fun shouldDisableOffset() = offsetType == "NONE"
    fun hasDefaultDrop() = true
    fun hasDefaultDropPool() = true
    fun dropsWithSilkTouch() = false
    fun dropsWithShears() = false
    fun generateLootTable() = true
    fun isFullCube() = false
    val dropAmount = 1
    val xpAmountMin = 0
    val xpAmountMax = 0
    fun getDefaultDrop(): Any = MItemBlock("CUSTOM:" + el.name)
    fun getDefinedStates(): List<Any> = emptyList()
    fun getStateCombinations(): List<Any> = emptyList()
    fun getPropertiesUsedInStates(): List<Any> = emptyList()
    fun getProvidedBlocks(): List<String> = listOf("$modId:${el.name}")

    val suspiciousStewEffect: String = s("suspiciousStewEffect", "MobEffects.SATURATION").trim().ifEmpty { "MobEffects.SATURATION" }
    val suspiciousStewDuration = i("suspiciousStewDuration", 0)
    val growapableSpawnType = MappedValue(s("growapableSpawnType", "Plains"), "planttypes", mappings)
    val growapableMaxHeight = i("growapableMaxHeight", 3)
    val canBePlacedOn: List<MRecipeItem> = s("canBePlacedOn").lines().filter { it.isNotBlank() }.map { mappedBlock(it, mappings, own) }
    val megaTrees: List<String> = listOf(s("megaTree").trim(), "")
    val trees: List<String> = listOf(s("tree").trim(), "")
    val flowerTrees: List<String> = listOf(s("flowerTree").trim(), "")
    val secondaryTreeChance = 0.0

    val generateFeature = b("generateFeature")
    val generationType: String = s("generationType", "Flower")
    val frequencyOnChunks = i("frequencyOnChunks", 5)
    val patchSize = i("patchSize", 32)
    val generateAtAnyHeight = b("generateAtAnyHeight")
    val restrictionBiomes: List<String> = biomeIds(s("restrictionBiomes"), modId, ownBiomes)

    val texture = TextureHolder(el.name, modId)
    val itemTexture = TextureHolder("", modId)
    val particleTexture = TextureHolder("", modId)
    fun textureBottom() = TextureHolder(el.name + "_bottom", modId)
    fun getParticleTexture(parent: Any? = null) = if (plantType == "double") textureBottom() else texture
    val renderType: Int = if (s("renderType", "cross") == "crop") 13 else if (tintType != "No tint") 120 else 12

    private val ev = BLOCK_EVENT
    private val evE = BLOCK_ENTITY_EVENT
    val placingCondition = procedureReturning("placingCondition", el.name, "logic", "x", "y", "z", "world", "blockstate")
    val onBlockAdded = procedure("onBlockAdded", el.name, *ev)
    val onNeighbourBlockChanges = procedure("onNeighbourBlockChanges", el.name, *ev)
    val onTickUpdate = procedure("onTickUpdate", el.name, *ev)
    val onRandomUpdateEvent = procedure("onRandomUpdateEvent", el.name, *ev)
    val onDestroyedByPlayer = procedure("onDestroyedByPlayer", el.name, *evE)
    val onDestroyedByExplosion = procedure("onDestroyedByExplosion", el.name, "x", "y", "z", "world")
    val onStartToDestroy = procedure("onStartToDestroy", el.name, *evE)
    val onEntityCollides = procedure("onEntityCollides", el.name, *evE)
    val onEntityWalksOn = procedure("onEntityWalksOn", el.name, *evE)
    val onEntityFallsOn = procedure("onEntityFallsOn", el.name, *evE)
    val onRightClicked = procedure("onRightClicked", el.name, *evE, "direction")
    val onBlockPlacedBy = procedure("onBlockPlacedBy", el.name, *evE)
    val onHitByProjectile = procedure("onHitByProjectile", el.name, *evE)
    val onBonemealSuccess = procedure("onBonemealSuccess", el.name, *ev)
    val bonemealSuccessCondition = procedureReturning("bonemealSuccessCondition", el.name, "logic", *ev)
    val isBonemealTargetCondition = procedureReturning("isBonemealTargetCondition", el.name, "logic", *ev)

    override fun problem(): String? {
        if (plantType !in setOf("normal", "growapable", "double", "sapling")) return "unknown plant type '$plantType'"
        if (plantType == "sapling" && trees[0].isEmpty() && megaTrees[0].isEmpty() && flowerTrees[0].isEmpty())
            return "a sapling needs the name of the feature it grows (field 'tree', e.g. ${modId}:my_tree)"
        if (plantType == "sapling" && trees[0].let { it.isNotEmpty() && !Regex("[a-z0-9_.-]+:[a-z0-9_./-]+").matches(it) && !Regex("[a-z0-9_]+").matches(it) })
            return "sapling feature '${trees[0]}' is not a feature id"
        unknownBlock(canBePlacedOn)?.let { return "unknown block '$it' in 'can be placed on' (use Blocks.NAME, minecraft:name, TAG:minecraft:dirt or one of your blocks)" }
        if (!MappingsCheck.ok(mappings, "planttypes", growapableSpawnType.getUnmappedValue())) return "unknown ground type '${growapableSpawnType.getUnmappedValue()}'"
        if (generateFeature && patchSize < 1) return "the patch size must be at least 1"
        return null
    }
}

internal object MappingsCheck {
    fun ok(m: Mappings, table: String, key: String) = !m.has(table) || runCatching { m.require(key, table) }.isSuccess
}

/** `fluid` element: a water- or lava-like liquid with an optional bucket. */
class MFluid(el: ModElement, private val mappings: Mappings, ref: ModElementRef, modId: String) : ElementData(el, ref, modId), HasProblem {
    override fun getName(): String = s("displayName").ifBlank { el.name }
    val forceRedstoneConductor = false
    val bucketName: String = s("bucketName").ifBlank { getName() + " Bucket" }
    fun extendsFluidAttributes() = false
    private val typeRaw: String = s("type", "WATER")
    val type = MChoice(typeRaw)
    val rarity: String = s("rarity", "COMMON")
    val resistance = d("resistance", 100.0)
    val luminance = i("lightLevel", 0)
    val luminosity = i("luminosity", 0)
    val lightOpacity = i("lightOpacity", 1)
    val flammability = i("flammability", 0)
    val fireSpreadSpeed = i("fireSpreadSpeed", 0)
    fun isFlammable() = flammability > 0 || fireSpreadSpeed > 0
    val ignitedByLava = b("ignitedByLava")
    val emissiveRendering = b("emissiveRendering")
    val density = i("density", 1000)
    val viscosity = i("viscosity", 1000)
    val temperature = i("temperature", 300)
    val flowStrength = i("flowStrength", 1)
    val flowRate = i("flowRate", 5)
    val levelDecrease = i("levelDecrease", 1)
    val slopeFindDistance = i("slopeFindDistance", 4)
    val tickRate = i("tickRate", 0)
    val canMultiply = b("canMultiply", true)
    val generateBucket = b("generateBucket", true)
    val spawnParticles = b("spawnParticles")
    val dripParticle: String = s("dripParticle", "ParticleTypes.DRIPPING_WATER").trim()
    val emptySound = MSound(s("emptySound", "minecraft:item.bucket.empty").trim(), mappings)
    val tintType: String = s("tintType", "No tint")
    fun isFluidTinted() = tintType != "No tint"
    val colorOnMap = "DEFAULT"
    val specialInformation: List<String> = emptyList()
    fun hasSpecialInformation(w: Any?) = false
    fun hasCustomBucketTexture() = generateBucket
    val textureStill = TextureHolder(el.name + "_still", modId)
    val textureFlowing = TextureHolder(el.name + "_flowing", modId)
    val textureRenderOverlay = TextureHolder("", modId)
    val textureBucket = TextureHolder(el.name + "_bucket", modId)
    val hasFog = b("hasFog")
    val fogColor = MRgb(s("fogColor", "#4D80E6").trim().removePrefix("#").toIntOrNull(16) ?: 0x4D80E6)
    val fogStartDistance = FixedProcedure(d("fogStartDistance", 0.0))
    val fogEndDistance = FixedProcedure(d("fogEndDistance", 6.0))

    private val ev = BLOCK_EVENT
    val onBlockAdded = procedure("onBlockAdded", el.name, *ev)
    val onNeighbourChanges = procedure("onNeighbourChanges", el.name, *ev)
    val onTickUpdate = procedure("onTickUpdate", el.name, *ev)
    val onEntityCollides = procedure("onEntityCollides", el.name, *BLOCK_ENTITY_EVENT)
    val onRandomUpdateEvent = procedure("onRandomUpdateEvent", el.name, *ev)
    val onDestroyedByExplosion = procedure("onDestroyedByExplosion", el.name, "x", "y", "z", "world")
    val flowCondition = procedureReturning("flowCondition", el.name, "logic", "x", "y", "z", "world", "blockstate")
    val beforeReplacingBlock = procedure("beforeReplacingBlock", el.name, "x", "y", "z", "world", "blockstate")

    override fun problem(): String? {
        if (typeRaw != "WATER" && typeRaw != "LAVA") return "unknown fluid type '$typeRaw' (WATER or LAVA)"
        if (flowRate < 1) return "the flow rate must be at least 1"
        if (spawnParticles && !Regex("ParticleTypes\\.[A-Z_]+").matches(dripParticle)) return "drip particle '$dripParticle' must look like ParticleTypes.DRIPPING_WATER"
        return null
    }
}
