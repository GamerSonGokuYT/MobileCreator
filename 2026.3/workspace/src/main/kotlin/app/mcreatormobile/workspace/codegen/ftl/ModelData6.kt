package app.mcreatormobile.workspace.codegen.ftl

import app.mcreatormobile.workspace.elements.ModElement

/** A colour typed as `#RRGGBB`; empty means "use the generator's default" (templates test it with `?has_content`). */
class MHexColor(private val rgb: Int?) {
    fun getRed() = ((rgb ?: 0) shr 16) and 255
    fun getGreen() = ((rgb ?: 0) shr 8) and 255
    fun getBlue() = (rgb ?: 0) and 255
    fun getRGB(): Int = (0xFF shl 24) or ((rgb ?: 0) and 0xFFFFFF)
    fun isEmpty() = rgb == null
    override fun toString() = if (rgb == null) "" else "#%06X".format(rgb)
}

internal fun hexColorOrNull(text: String): MHexColor? = text.trim().removePrefix("#").takeIf { it.isNotEmpty() }?.toIntOrNull(16)?.let { MHexColor(it) }
internal fun isHexColor(text: String) = text.isBlank() || Regex("#?[0-9A-Fa-f]{6}").matches(text.trim())

/** A climate range typed as `min max`; the generator's biome templates read `.min` and `.max`. */
class MRange(text: String, dMin: Double, dMax: Double) {
    private val parts = text.trim().split(Regex("[\\s,]+")).filter { it.isNotEmpty() }
    val min: Double = parts.getOrNull(0)?.toDoubleOrNull() ?: dMin
    val max: Double = parts.getOrNull(1)?.toDoubleOrNull() ?: parts.getOrNull(0)?.toDoubleOrNull() ?: dMax
    fun valid() = text.isBlank() || (parts.size in 1..2 && parts.all { it.toDoubleOrNull() != null } && min <= max && min >= -2.0 && max <= 2.0)
    private val text = text
}

/** An entity as the generator maps it (`EntityPig` / `minecraft:pig` / one of this mod's mobs). */
class MEntityRef(raw: String, private val mappings: Mappings, private val modId: String, own: Set<String>) {
    private val key: String = raw.trim().let {
        when {
            it.startsWith("CUSTOM:") -> it
            it in own -> "CUSTOM:$it"
            it.startsWith("minecraft:") -> "Entity" + it.removePrefix("minecraft:").split('_').joinToString("") { p -> p.replaceFirstChar(Char::uppercaseChar) }
            else -> it
        }
    }
    fun isCustom() = key.startsWith("CUSTOM:")
    fun getUnmappedValue() = key
    fun known() = isCustom() || mappings.contains(key, "entities")
    fun getMappedValue(index: Int): String {
        if (isCustom()) {
            val name = key.removePrefix("CUSTOM:")
            return mappings.map("_mcreator_map_template", "entities", index).replace("@NAME", name.split('_').joinToString("") { it.replaceFirstChar(Char::uppercaseChar) })
                .replace("@JavaModName", javaModName(modId)).replace("@REGISTRYNAME", name.uppercase()).replace("@registryname", name).replace("@modid", modId)
        }
        return mappings.map(key, "entities", index)
    }
    override fun toString() = getMappedValue(0)
}

/** One `type | entity | weight | min | max` line of a biome's mob spawns. */
class MSpawnEntry(line: String, mappings: Mappings, modId: String, own: Set<String>) {
    private val f = line.split('|').map { it.trim() }
    val spawnType = MappedValue(f.getOrElse(0) { "" }, "mobspawntypes", mappings)
    val entity = MEntityRef(f.getOrElse(1) { "" }, mappings, modId, own)
    val weight = f.getOrNull(2)?.toIntOrNull() ?: 10
    val minGroup = f.getOrNull(3)?.toIntOrNull() ?: 1
    val maxGroup = f.getOrNull(4)?.toIntOrNull() ?: 4
    val raw = line
    val shapeOk = f.size == 5 && f[2].toIntOrNull() != null && f[3].toIntOrNull() != null && f[4].toIntOrNull() != null
}

private val SPAWN_TYPES = setOf("monster", "creature", "ambient", "waterCreature", "waterAmbient", "axolotls", "undergroundWaterCreature", "misc")
private val VANILLA_STRUCTURE_FLAGS = mapOf(
    "mineshaft" to "spawnMineshaft", "igloo" to "spawnIgloo", "stronghold" to "spawnStronghold", "mineshaft_mesa" to "spawnMineshaftMesa",
    "pillager_outpost" to "spawnPillagerOutpost", "woodland_mansion" to "spawnWoodlandMansion", "jungle_temple" to "spawnJungleTemple",
    "desert_pyramid" to "spawnDesertPyramid", "swamp_hut" to "spawnSwampHut", "ocean_monument" to "spawnOceanMonument", "shipwreck" to "spawnShipwreck",
    "shipwreck_beached" to "spawnShipwreckBeached", "buried_treasure" to "spawnBuriedTreasure", "nether_fortress" to "spawnNetherBridge",
    "nether_fossil" to "spawnNetherFossil", "bastion_remnant" to "spawnBastionRemnant", "end_city" to "spawnEndCity")

/** `biome` element: a world region with its own colours, sounds, mobs, vegetation and place in the climate map. */
class MBiome(el: ModElement, private val mappings: Mappings, ref: ModElementRef, modId: String, private val own: Set<String>, ownMobs: Set<String>, ownParticles: Set<String>) : ElementData(el, ref, modId), HasProblem {
    override fun getName(): String = s("displayName").ifBlank { el.name }
    val temperature = d("temperature", 0.5)
    val rainingPossibility = d("rainingPossibility", 0.5)
    val grassColor = hexColorOrNull(s("grassColor")) ?: MHexColor(null)
    val foliageColor = hexColorOrNull(s("foliageColor")) ?: MHexColor(null)
    val dryFoliageColor = hexColorOrNull(s("dryFoliageColor")) ?: MHexColor(null)
    val waterColor = hexColorOrNull(s("waterColor")) ?: MHexColor(null)
    val waterFogColor = hexColorOrNull(s("waterFogColor")) ?: MHexColor(null)
    val airColor = hexColorOrNull(s("airColor")) ?: MHexColor(null)
    val fogColor = hexColorOrNull(s("fogColor")) ?: MHexColor(null)
    val ambientSound = MSound(s("ambientSound").trim(), mappings)
    val moodSound = MSound(s("moodSound").trim(), mappings)
    val moodSoundDelay = i("moodSoundDelay", 6000)
    val additionsSound = MSound(s("additionsSound").trim(), mappings)
    val music = MSound(s("music").trim(), mappings)
    val spawnParticles = b("spawnParticles")
    private val particleKey = s("particleToSpawn", "CRIT").trim().let { if (it in ownParticles) "CUSTOM:$it" else it }
    val particleToSpawn = MappedValue(particleKey, "particles", mappings)
    val particlesProbability = d("particlesProbability", 1.0)
    val spawnEntries: List<MSpawnEntry> = s("spawnEntries").lines().filter { it.isNotBlank() }.map { MSpawnEntry(it, mappings, modId, ownMobs) }
    val defaultFeatures: List<String> = s("defaultFeatures").split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }

    val treesPerChunk = i("treesPerChunk", 0)
    val treeType: String = s("treeType", "Default")
    val TREES_CUSTOM = "Custom"
    val vanillaTreeType: String = s("vanillaTreeType", "Default trees")
    val minHeight = i("minHeight", 5)
    val treeStem = mappedBlock(s("treeStem", "Blocks.OAK_LOG"), mappings, own)
    val treeBranch = mappedBlock(s("treeBranch", "Blocks.OAK_LEAVES"), mappings, own)
    val treeVines = mappedBlock(s("treeVines"), mappings, own)
    val treeFruits = mappedBlock(s("treeFruits"), mappings, own)
    fun hasTrees() = treesPerChunk > 0
    fun hasVines() = hasTrees() && !treeVines.isEmpty()
    fun hasFruits() = hasTrees() && !treeFruits.isEmpty()
    val groundBlock = MMappedBlock(s("groundBlock", "Blocks.GRASS_BLOCK"), mappings, own)
    val undergroundBlock = MMappedBlock(s("undergroundBlock", "Blocks.DIRT"), mappings, own)
    private val underwaterRaw = s("underwaterBlock", "Blocks.DIRT")
    fun getUnderwaterBlock() = MMappedBlock(underwaterRaw, mappings, own)

    val spawnBiome = b("spawnBiome", true)
    val spawnInCaves = b("spawnInCaves")
    val spawnBiomeNether = b("spawnBiomeNether")
    val genTemperature = MRange(s("genTemperature"), -1.0, 1.0)
    val genHumidity = MRange(s("genHumidity"), -1.0, 1.0)
    val genContinentalness = MRange(s("genContinentalness"), -1.0, 1.0)
    val genErosion = MRange(s("genErosion"), -1.0, 1.0)
    val genWeirdness = MRange(s("genWeirdness"), -1.0, 1.0)
    val genDepth = MRange(s("genDepth"), 0.0, 0.0)

    private val structures = s("vanillaStructures").split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }
    val spawnMineshaft = "mineshaft" in structures; val spawnIgloo = "igloo" in structures; val spawnStronghold = "stronghold" in structures
    val spawnMineshaftMesa = "mineshaft_mesa" in structures; val spawnPillagerOutpost = "pillager_outpost" in structures
    val spawnWoodlandMansion = "woodland_mansion" in structures; val spawnJungleTemple = "jungle_temple" in structures
    val spawnDesertPyramid = "desert_pyramid" in structures; val spawnSwampHut = "swamp_hut" in structures
    val spawnOceanMonument = "ocean_monument" in structures; val spawnShipwreck = "shipwreck" in structures
    val spawnShipwreckBeached = "shipwreck_beached" in structures; val spawnBuriedTreasure = "buried_treasure" in structures
    val spawnNetherBridge = "nether_fortress" in structures; val spawnNetherFossil = "nether_fossil" in structures
    val spawnBastionRemnant = "bastion_remnant" in structures; val spawnEndCity = "end_city" in structures
    val villageType = MChoice(s("villageType", "none"))
    val oceanRuinType = MChoice(s("oceanRuinType", "NONE"))
    val spawnRuinedPortal = MChoice(s("spawnRuinedPortal", "NONE"))

    override fun problem(): String? {
        listOf("grassColor", "foliageColor", "dryFoliageColor", "waterColor", "waterFogColor", "airColor", "fogColor").firstOrNull { !isHexColor(s(it)) }?.let { return "$it must look like #RRGGBB" }
        if (temperature < -2.0 || temperature > 2.0) return "temperature must be between -2 and 2"
        if (rainingPossibility < 0.0 || rainingPossibility > 1.0) return "rain chance must be between 0 and 1"
        if (spawnParticles && !MappingsCheck.ok(mappings, "particles", particleKey) && !particleKey.startsWith("CUSTOM:")) return "unknown particle '$particleKey' (use a vanilla particle name such as CRIT or ASH, or the name of one of your particles)"
        for (line in spawnEntries) {
            if (!line.shapeOk) return "mob spawn '${line.raw}' must be: type | mob | weight | min group | max group"
            if (line.spawnType.getUnmappedValue() !in SPAWN_TYPES) return "mob spawn type '${line.spawnType.getUnmappedValue()}' is not one of ${SPAWN_TYPES.joinToString()}"
            if (!line.entity.known()) return "unknown mob '${line.entity.getUnmappedValue()}' in the spawn list (use minecraft:zombie or the name of one of your mobs)"
            if (line.minGroup > line.maxGroup || line.minGroup < 1) return "mob spawn '${line.raw}': the group sizes must satisfy 1 <= min <= max"
        }
        defaultFeatures.firstOrNull { it != "null" && !mappings.contains(it, "defaultfeatures") }?.let { return "unknown default feature '$it' (known: ${mappings.keys("defaultfeatures").joinToString()})" }
        structures.firstOrNull { it !in VANILLA_STRUCTURE_FLAGS }?.let { return "unknown vanilla structure '$it' (known: ${VANILLA_STRUCTURE_FLAGS.keys.joinToString()})" }
        unknownBlock(listOf(treeStem, treeBranch, treeVines, treeFruits).filter { !it.isEmpty() })?.let { return "unknown block '$it' in the tree settings" }
        listOf("genTemperature" to genTemperature, "genHumidity" to genHumidity, "genContinentalness" to genContinentalness, "genErosion" to genErosion, "genWeirdness" to genWeirdness, "genDepth" to genDepth)
            .firstOrNull { !it.second.valid() }?.let { return "${it.first} must be 'min max' between -2 and 2" }
        if (treeType != "Default" && treeType != "Custom") return "unknown tree type '$treeType'"
        if (villageType.toString() !in setOf("none", "desert", "plains", "savanna", "snowy", "taiga")) return "unknown village type '$villageType'"
        if (spawnBiomeNether && spawnBiome) return "a biome cannot generate in both the Overworld and the Nether"
        return null
    }

}

/** A biome as dimensions refer to it: a vanilla biome (`minecraft:plains`, `plains`) or one of this mod's biomes. */
class MBiomeRef(raw: String, private val mappings: Mappings, private val modId: String, ownBiomes: Set<String>) {
    private val key: String = raw.trim().removePrefix("minecraft:").let { if (it in ownBiomes) "CUSTOM:$it" else it }
    fun getUnmappedValue() = key
    fun isCustom() = key.startsWith("CUSTOM:")
    fun known() = isCustom() || mappings.isKnown(key, "biomes")
    fun getMappedValue(index: Int = 0): String =
        if (isCustom()) mappings.map("_mcreator_map_template", "biomes", index).replace("@modid", modId).replace("@registryname", key.removePrefix("CUSTOM:"))
        else mappings.mapOrSelf(key, "biomes", index)
    override fun toString() = getMappedValue(0)
}

/** The particles a portal can show (class constants of `ParticleTypes`). */
val PORTAL_PARTICLES = listOf("ParticleTypes.PORTAL", "ParticleTypes.FLAME", "ParticleTypes.SOUL_FIRE_FLAME", "ParticleTypes.SMOKE", "ParticleTypes.END_ROD", "ParticleTypes.WITCH", "ParticleTypes.HAPPY_VILLAGER", "ParticleTypes.ENCHANT", "ParticleTypes.DRIPPING_WATER", "ParticleTypes.CRIT")

/** `dimension` element: a world with its own terrain rules, sky, and optionally a portal and the item that lights it. */
class MDimension(el: ModElement, private val mappings: Mappings, ref: ModElementRef, modId: String, private val own: Set<String>, private val ownBiomes: Set<String>) : ElementData(el, ref, modId), HasProblem {
    val worldGenType: String = s("worldGenType", "Normal world gen")
    val mainFillerBlock = MMappedBlock(s("mainFillerBlock", "Blocks.STONE"), mappings, own)
    val fluidBlock = MMappedBlock(s("fluidBlock", "Blocks.WATER"), mappings, own)
    val biomesInDimension: List<MBiomeRef> = s("biomesInDimension", "plains").split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }.map { MBiomeRef(it, mappings, modId, ownBiomes) }
    val biomesInDimensionCaves: List<MBiomeRef> = s("biomesInDimensionCaves").split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }.map { MBiomeRef(it, mappings, modId, ownBiomes) }
    val seaLevel = i("seaLevel", 63)
    val generateOreVeins = b("generateOreVeins", true)
    val generateAquifers = b("generateAquifers", true)
    val horizontalNoiseSize = i("horizontalNoiseSize", 1)
    val verticalNoiseSize = i("verticalNoiseSize", 2)
    val coordinateScale = d("coordinateScale", 1.0)
    val infiniburnTag: String = s("infiniburnTag", "minecraft:infiniburn_overworld").trim().removePrefix("#")
    val imitateOverworldBehaviour = b("imitateOverworldBehaviour", true)
    val piglinSafe = b("piglinSafe")
    val hasRaids = b("hasRaids", true)
    val doesWaterVaporize = b("doesWaterVaporize")
    val bedWorks = b("bedWorks", true)
    val canRespawnHere = b("canRespawnHere")
    val hasSkyLight = b("hasSkyLight", true)
    private val fixedTime = b("hasFixedTime")
    val fixedTimeValue = i("fixedTimeValue", 6000)
    val minMonsterSpawnLightLimit = i("minMonsterSpawnLightLimit", 0)
    val maxMonsterSpawnLightLimit = i("maxMonsterSpawnLightLimit", 7)
    val monsterSpawnBlockLightLimit = i("monsterSpawnBlockLightLimit", 0)
    val defaultEffects: String = s("defaultEffects", "overworld")
    val skyType: String = s("skyType", "NONE")
    val useCustomEffects = b("useCustomEffects")
    val airColor = hexColorOrNull(s("airColor")) ?: MHexColor(null)
    val sunHeightAffectsFog = b("sunHeightAffectsFog", true)
    val hasFog = b("hasFog")
    val hasClouds = b("hasClouds")
    val cloudHeight = i("cloudHeight", 192)
    val ambientLight = d("ambientLight", 0.0)
    // the textures of the custom sky are not offered, so the sky renderer is never generated
    val enableCustomSkyboxTextures = false
    val enableCustomSunMoonTextures = false
    /** A fixed time of day only needs a generated timeline when the overworld clock drives the sky (the vanilla nether/end rules are fixed already). */
    fun hasFixedTimeAndNeedsCustomTimeline() = fixedTime && (if (useCustomEffects) skyType == "NORMAL" else defaultEffects == "overworld")
    fun needsCustomEffectsTimeline() = !fixedTime && useCustomEffects && skyType == "NORMAL"
    fun hasFixedTime() = fixedTime

    // The portal block is written by this app (PortalJava) instead of the generator's templates, which copy several vanilla classes
    // (PortalShape, PortalForcer, NetherPortalBlock) out of Minecraft's source code, which a phone does not have.
    val portalRequested = b("enablePortal")
    @JvmField val enablePortal = portalRequested
    private val igniterRequested = b("enableIgniter")
    fun hasIgniter() = enablePortal && igniterRequested
    val portalFrame = MMappedBlock(s("portalFrame", "Blocks.OBSIDIAN"), mappings, own)
    val portalTexture = TextureHolder(el.name + "_portal", modId)
    /** The igniter item's texture. */
    val texture = TextureHolder(el.name, modId)
    val portalSound = MSound("", mappings)
    /** Frames in the portal texture strip (a 16 x 16*frames image) and ticks per frame; 1 frame = a still texture. */
    val portalFrames: Int = i("portalFrames", 1).coerceIn(1, 64)
    val portalFrameTime: Int = i("portalFrameTime", 2).coerceIn(1, 100)
    val portalSoundId: String = s("portalSound", "minecraft:block.portal.ambient").trim()
    val portalLuminance = i("portalLuminance", 11).coerceIn(0, 15)
    val portalParticles: String = s("portalParticles", "ParticleTypes.PORTAL").trim()
    val igniterName: String = s("igniterName").ifBlank { el.name }
    val igniterRarity: String = s("igniterRarity", "COMMON").uppercase()
    /** The registry name of the frame block, as the portal compares it (`modid:name`). */
    fun portalFrameId(): String = if (portalFrame.getUnmappedValue().startsWith("CUSTOM:")) "$modId:${portalFrame.getUnmappedValue().removePrefix("CUSTOM:")}" else portalFrame.getMappedValue(1).let { m -> if (m.contains(':')) m else "minecraft:$m" }
    val specialInformation: List<String> = emptyList()
    fun getFixedSpecialInformation(): List<String> = emptyList()
    fun hasSpecialInformation(w: Any?) = false
    fun hasDimensionTriggers() = hasProcedure(onPlayerEntersDimension) || hasProcedure(onPlayerLeavesDimension)
    fun hasEffectsOrDimensionTriggers() = useCustomEffects || hasDimensionTriggers()
    private fun hasProcedure(p: Any?) = (p as? Procedure)?.getName() != null
    val portalMakeCondition = Procedure()
    val portalUseCondition = Procedure()
    val onPortalTickUpdate = Procedure()
    val whenPortaTriggerlUsed = Procedure()
    val onPlayerEntersDimension = procedure("onPlayerEntersDimension", el.name, "x", "y", "z", "world", "entity")
    val onPlayerLeavesDimension = procedure("onPlayerLeavesDimension", el.name, "x", "y", "z", "world", "entity")
    fun portalNote(): String? = null

    /** Blocks the carvers may cut through: the terrain's main block. */
    fun getWorldgenBlocks(): List<String> = listOf(mainFillerBlock).map {
        if (it.getUnmappedValue().startsWith("CUSTOM:")) "$modId:${it.getUnmappedValue().removePrefix("CUSTOM:")}" else it.getMappedValue(1).let { m -> if (m.contains(':')) m else "minecraft:$m" }
    }

    override fun problem(): String? {
        if (worldGenType !in setOf("Normal world gen", "Nether like gen", "End like gen")) return "unknown world generation type '$worldGenType'"
        if (biomesInDimension.isEmpty()) return "the dimension needs at least one biome"
        (biomesInDimension + biomesInDimensionCaves).firstOrNull { !it.known() }?.let { return "unknown biome '${it.getUnmappedValue()}' (use minecraft:plains or the name of one of your biomes)" }
        if (enablePortal) {
            if (runCatching { portalFrame.getMappedValue(1) }.isFailure || portalFrameId().startsWith("#") || portalFrameId().startsWith("TAG:")) return "unknown portal frame block '${portalFrame.getUnmappedValue()}' (pick one block, not a tag)"
            if (portalParticles !in PORTAL_PARTICLES) return "unknown portal particle '$portalParticles'"
            if (portalSoundId.isNotEmpty() && !Regex("^[a-z0-9_.-]+(:[a-z0-9_./-]+)?$").matches(portalSoundId)) return "invalid portal sound '$portalSoundId'"
        }
        listOf(mainFillerBlock, fluidBlock).firstOrNull { runCatching { it.getMappedValue(1) }.isFailure }?.let { return "unknown block '${it.getUnmappedValue()}'" }
        if (defaultEffects !in setOf("overworld", "the_nether", "the_end")) return "unknown default effects '$defaultEffects'"
        if (skyType !in setOf("NONE", "NORMAL", "END")) return "unknown sky type '$skyType'"
        if (!isHexColor(s("airColor"))) return "air colour must look like #RRGGBB"
        if (horizontalNoiseSize !in 1..4 || verticalNoiseSize !in 1..4) return "the noise sizes must be between 1 and 4"
        if (!Regex("[a-z0-9_.-]+:[a-z0-9_./-]+").matches(infiniburnTag)) return "the infiniburn tag '$infiniburnTag' must look like minecraft:infiniburn_overworld"
        return null
    }
}
