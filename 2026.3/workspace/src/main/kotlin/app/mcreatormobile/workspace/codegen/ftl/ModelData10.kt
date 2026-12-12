package app.mcreatormobile.workspace.codegen.ftl

import app.mcreatormobile.workspace.elements.ModElement

/** `armortrim` element: a trim pattern with its smithing template item. */
class MArmorTrim(el: ModElement, mappings: Mappings, ref: ModElementRef, modId: String, own: Set<String>) : ElementData(el, ref, modId), HasProblem {
    /** The display name of the trim pattern (`mapto: name`). */
    override fun getName(): String = s("name").ifBlank { el.name }
    /** The smithing template item (`Items.X`, `minecraft:x` or `CUSTOM:element`). */
    val item = MRecipeItem(s("item"), mappings, own)
    override fun problem(): String? = if (item.isEmpty()) "armor trim: the smithing template item is missing" else null
}

/** `bannerpattern` element. */
class MBannerPattern(el: ModElement, ref: ModElementRef, modId: String) : ElementData(el, ref, modId) {
    override fun getName(): String = s("name").ifBlank { el.name }
    /** True when the loom needs a pattern item (the template tags the pattern as "no item required" otherwise). */
    val requireItem = b("requireItem", false)
}

/** `attribute` element: a new ranged attribute. */
class MAttribute(el: ModElement, mappings: Mappings, ref: ModElementRef, modId: String, own: Set<String>) : ElementData(el, ref, modId), HasProblem {
    override fun getName(): String = s("name").ifBlank { el.name }
    val defaultValue = d("defaultValue", 1.0)
    val minValue = d("minValue", 0.0)
    val maxValue = d("maxValue", 1024.0)
    val sentiment: String = s("sentiment", "POSITIVE").uppercase()
    val addToAllEntities = b("addToAllEntities", false)
    val addToPlayers = b("addToPlayers", true)
    val entities: List<MEntityRef> = s("entities").lines().map { it.trim() }.filter { it.isNotEmpty() }.map { MEntityRef(it, mappings, modId, own) }
    override fun problem(): String? = when {
        minValue > maxValue -> "attribute: the minimum is above the maximum"
        defaultValue < minValue || defaultValue > maxValue -> "attribute: the default value is outside the minimum and maximum"
        sentiment !in setOf("POSITIVE", "NEUTRAL", "NEGATIVE") -> "attribute: sentiment must be POSITIVE, NEUTRAL or NEGATIVE"
        entities.any { !it.known() } -> "attribute: unknown entity '${entities.first { !it.known() }.getUnmappedValue()}'"
        else -> null
    }
}

/** One attribute modifier of a mob effect: `attribute | amount | operation`. Prints as the Java attribute holder. */
class MEffectModifier(private val line: String, private val modId: String) {
    private val f = line.split('|').map { it.trim() }
    private val rawAttribute = f.getOrElse(0) { "" }.removePrefix("minecraft:")
    val amount: Double = f.getOrNull(1)?.toDoubleOrNull() ?: 0.0
    val operation: String = f.getOrElse(2) { "ADD_VALUE" }.uppercase()
    val attribute: String get() = when {
        rawAttribute.startsWith("CUSTOM:") -> "${javaModName(modId)}Attributes.${rawAttribute.removePrefix("CUSTOM:").uppercase()}"
        else -> "Attributes.${rawAttribute.uppercase()}"
    }
    fun problem(): String? = when {
        f.size != 3 || f[1].toDoubleOrNull() == null -> "effect modifier '$line': use  attribute | amount | operation"
        !(rawAttribute.startsWith("CUSTOM:") || rawAttribute in VANILLA_ATTRIBUTES) -> "effect modifier '$line': unknown attribute '$rawAttribute'"
        operation !in setOf("ADD_VALUE", "ADD_MULTIPLIED_BASE", "ADD_MULTIPLIED_TOTAL") -> "effect modifier '$line': the operation must be ADD_VALUE, ADD_MULTIPLIED_BASE or ADD_MULTIPLIED_TOTAL"
        else -> null
    }
    companion object {
        val VANILLA_ATTRIBUTES = setOf("max_health", "follow_range", "knockback_resistance", "movement_speed", "flying_speed", "attack_damage", "attack_knockback",
            "attack_speed", "armor", "armor_toughness", "luck", "max_absorption", "step_height", "scale", "gravity", "safe_fall_distance", "fall_damage_multiplier",
            "jump_strength", "burning_time", "explosion_knockback_resistance", "movement_efficiency", "oxygen_bonus", "water_movement_efficiency",
            "block_interaction_range", "entity_interaction_range", "sneaking_speed", "submerged_mining_speed", "sweeping_damage_ratio", "mining_efficiency", "spawn_reinforcements")
    }
}

/** A sound as a resource location (`minecraft:block.anvil.land` or `mymod:my_sound`). */
class MSoundId(private val raw: String) {
    fun getMappedValue() = raw
    fun getUnmappedValue() = raw
    override fun toString() = raw
}

/** `potioneffect` element: a new mob effect. */
class MMobEffect(el: ModElement, ref: ModElementRef, modId: String) : ElementData(el, ref, modId), HasProblem {
    /** `mapto: effectName` */
    val effectName: String = s("effectName").ifBlank { el.name }
    override fun getName(): String = el.name
    val color = MColor(s("color", "#7F7F7F").removePrefix("#").toIntOrNull(16) ?: 0x7F7F7F)
    val mobEffectCategory: String = s("mobEffectCategory", "NEUTRAL").uppercase()
    val isInstant = b("isInstant", false)
    val isCuredbyHoney = b("isCuredbyHoney", false)
    val renderStatusInHUD = b("renderStatusInHUD", true)
    val renderStatusInInventory = b("renderStatusInInventory", true)
    fun hasCustomRenderer() = !renderStatusInInventory || !renderStatusInHUD
    private val particleName = s("particle", "none")
    val particle: String get() = "ParticleTypes.${particleName.uppercase()}"
    fun hasCustomParticle() = particleName.isNotBlank() && particleName != "none"
    val onAddedSound = MSoundId(s("onAddedSound").trim())
    val modifiers: List<MEffectModifier> = s("modifiers").lines().map { it.trim() }.filter { it.isNotEmpty() }.map { MEffectModifier(it, modId) }
    private val deps = arrayOf("x", "y", "z", "world", "entity", "amplifier")
    val onStarted = procedure("onStarted", el.name, *deps)
    val onActiveTick = procedure("onActiveTick", el.name, *deps)
    val activeTickCondition = procedureReturning("activeTickCondition", el.name, "logic", "duration", "amplifier")
    val onMobHurt = procedure("onMobHurt", el.name, *deps, "damagesource", "amount")
    val onMobRemoved = procedure("onMobRemoved", el.name, *deps)
    val onExpired = procedure("onExpired", el.name, *deps)
    override fun problem(): String? = modifiers.firstNotNullOfOrNull { it.problem() }
        ?: if (mobEffectCategory !in setOf("BENEFICIAL", "NEUTRAL", "HARMFUL")) "effect: category must be BENEFICIAL, NEUTRAL or HARMFUL" else null
}

/** `specialentity` element: a boat, chest boat, raft or chest raft with its own item. */
class MSpecialEntity(el: ModElement, ref: ModElementRef, modId: String) : ElementData(el, ref, modId), HasProblem {
    override fun getName(): String = s("name").ifBlank { el.name }
    val entityType: String = s("entityType", "Boat")
    fun isAnyRaft() = entityType.contains("Raft")
    fun isBoatChestVariant() = entityType.startsWith("Chest")
    val rarity: String = s("rarity", "COMMON").uppercase()
    val itemTexture = TextureHolder(el.name, modId)
    val onTickUpdate = procedure("onTickUpdate", el.name, "x", "y", "z", "world", "entity")
    val onPlayerCollidesWith = procedure("onPlayerCollidesWith", el.name, "x", "y", "z", "world", "entity", "sourceentity")
    override fun problem(): String? = if (entityType !in setOf("Boat", "ChestBoat", "Raft", "ChestRaft")) "boat: type must be Boat, ChestBoat, Raft or ChestRaft" else null
}
