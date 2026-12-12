package app.mcreatormobile.workspace.codegen.ftl

import app.mcreatormobile.workspace.codegen.CodeGenException
import app.mcreatormobile.workspace.elements.ModElement

/** Implemented by element models that can tell, before any template runs, that they cannot be generated. */
interface HasProblem { fun problem(): String? }

/** `code` element: the generator's mod-class skeleton, plus the members the user typed. */
class MCode(el: ModElement, ref: ModElementRef, modId: String) : ElementData(el, ref, modId) {
    val extraCode: String = s("extraCode")
    /** Inserts [extraCode] as members, right before the closing brace of the generated class. */
    fun applyTo(source: String): String {
        if (extraCode.isBlank()) return source
        val end = source.lastIndexOf('}')
        if (end < 0) throw CodeGenException("generated class has no closing brace")
        return source.substring(0, end).trimEnd() + "\n\n" + extraCode.trim().lines().joinToString("\n") { if (it.isBlank()) it else "\t$it" } + "\n" + source.substring(end)
    }
}

/** A number the particle template reads with `getFixedValue()`; there are no procedure-driven values here. */
class MNumber(private val value: Double) {
    fun getFixedValue(): Double = value
    fun getName(): String = ""
    override fun toString() = value.toString()
}

/** `particle` element. Frames of an animated particle are separate textures `<name>_1.png` .. `<name>_N.png`. */
class MParticle(el: ModElement, ref: ModElementRef, modId: String) : ElementData(el, ref, modId) {
    val width = d("width", 0.2)
    val height = d("height", 0.2)
    val scale = MNumber(d("scale", 1.0))
    val fixedScale = b("fixedScale")
    val maxAge = i("maxAge", 7)
    val maxAgeDiff = i("maxAgeDiff", 0)
    val gravity = d("gravity", 0.0)
    val speedFactor = d("speedFactor", 1.0)
    val canCollide = b("canCollide")
    val renderType: String = s("renderType", "OPAQUE")
    val emissiveRendering = b("emissiveRendering")
    val alwaysShow = b("alwaysShow")
    val animate = b("animate")
    val frameDuration = i("frameDuration", 2).coerceAtLeast(1)
    val angularVelocity = d("angularVelocity", 0.0)
    val angularAcceleration = d("angularAcceleration", 0.0)
    private val frames = i("frameCount", 2).coerceIn(2, 64)
    // procedure slots of MCreator's particle editor are not offered; an empty procedure makes the templates skip them
    val rotationProvider = Procedure()
    val additionalExpiryCondition = Procedure()
    fun hasAngularVelocityOrAcceleration() = angularVelocity != 0.0 || angularAcceleration != 0.0
    fun getTextureTileCount(): Int = if (animate) frames else 1
    val texture = TextureHolder(el.name, modId)
}

private val VANILLA_PROFESSIONS = setOf("armorer", "butcher", "cartographer", "cleric", "farmer", "fisherman", "fletcher",
    "leatherworker", "librarian", "mason", "shepherd", "toolsmith", "weaponsmith")

/** A block reference whose text is the Java expression for it, which is what MCreator's block templates expect. */
class MMappedBlock(raw: String, private val mappings: Mappings, own: Set<String>) {
    private val item = MRecipeItem(raw.trim().let { if (it.startsWith("minecraft:")) "Blocks." + it.removePrefix("minecraft:").uppercase() else it }, mappings, own)
    fun isEmpty() = item.isEmpty()
    // JSON templates ask the block object for its forms, Java templates print it as an expression
    fun getUnmappedValue(): String = item.getUnmappedValue()
    fun getMappedValue(index: Int): String = item.getMappedValue(index)
    fun asTagEntry(): String = item.asTagEntry()
    override fun toString(): String = if (item.getUnmappedValue().startsWith("CUSTOM:")) item.getUnmappedValue() else item.getMappedValue(0)
}

/** `villagerprofession` element. */
class MVillagerProfession(el: ModElement, mappings: Mappings, ref: ModElementRef, modId: String, own: Set<String>) : ElementData(el, ref, modId), HasProblem {
    val displayName: String = s("displayName").ifBlank { el.name }
    val hat: String = s("hat", "NONE")
    val pointOfInterest = MMappedBlock(s("pointOfInterest"), mappings, own)
    val actionSound: String = s("actionSound", "minecraft:entity.villager.work_armorer").trim()
    fun isHatEnabled() = hat != "NONE"
    override fun problem(): String? = when {
        pointOfInterest.isEmpty() -> "a villager profession needs a job block"
        !Regex("^[a-z0-9_.-]+:[a-z0-9_./-]+$").matches(actionSound) -> "action sound '$actionSound' is not a sound id like minecraft:entity.villager.work_armorer"
        else -> null
    }
}

/** One line of a `villagertrade` element: `level | price [n] | price2 [n] or - | offer [n] | maxTrades xp multiplier`. */
class MTrade(line: String, private val mappings: Mappings, private val own: Set<String>) {
    private val parts = line.split('|').map { it.trim() }
    private fun stack(text: String?): Pair<MRecipeItem, Int> {
        val t = text.orEmpty().trim()
        if (t == "-" || t.isEmpty()) return MRecipeItem("", mappings, own) to 1
        val bits = t.split(Regex("\\s+"))
        return MRecipeItem(vanilla(bits[0]), mappings, own) to (bits.getOrNull(1)?.toIntOrNull() ?: 1)
    }
    /** `minecraft:emerald` becomes `Items.EMERALD` (or `Blocks.X`), the form every generator's item mappings know. */
    private fun vanilla(id: String): String {
        if (!id.startsWith("minecraft:")) return id
        val up = id.removePrefix("minecraft:").uppercase()
        return listOf("Items.$up", "Blocks.$up").firstOrNull { mappings.contains(it, "blocksitems") } ?: id
    }
    val level: Int = parts[0].toIntOrNull() ?: 1
    private val p1 = stack(parts.getOrNull(1)); private val p2 = stack(parts.getOrNull(2)); private val o = stack(parts.getOrNull(3))
    val price1 = p1.first; val countPrice1 = p1.second
    val price2 = p2.first; val countPrice2 = p2.second
    val offer = o.first; val countOffer = o.second
    private val extra = parts.getOrNull(4)?.split(Regex("\\s+"))?.filter { it.isNotEmpty() }.orEmpty()
    val maxTrades: Int = extra.getOrNull(0)?.toIntOrNull() ?: 12
    val xp: Int = extra.getOrNull(1)?.toIntOrNull() ?: 5
    val priceMultiplier: Double = extra.getOrNull(2)?.toDoubleOrNull() ?: 0.05
    /** The first item that is neither one of this mod's elements, a tag, nor a vanilla item the generator knows. */
    fun unknownItem(): String? = listOf(price1, price2, offer).filter { !it.isEmpty() }.map { it.getUnmappedValue() }.firstOrNull {
        !(it.startsWith("CUSTOM:") || it.startsWith("TAG:") || ((it.startsWith("Items.") || it.startsWith("Blocks.")) && mappings.contains(it, "blocksitems")))
    }
}

/** `villagertrade` element: trades added to a vanilla profession, the wandering trader or a profession of this mod. */
class MVillagerTrade(el: ModElement, private val mappings: Mappings, ref: ModElementRef, modId: String, own: Set<String>, private val ownProfessions: Set<String>) : ElementData(el, ref, modId), HasProblem {
    private val raw = s("villagerProfession", "farmer").trim().removePrefix("CUSTOM:").removePrefix("minecraft:")
    val trades: List<MTrade> = s("trades").lines().filter { it.isNotBlank() }.map { MTrade(it, mappings, own) }
    fun isWanderingTrader() = raw == "wandering_trader"
    private fun isOwn() = raw in ownProfessions
    fun getProfessionFolder(): String = raw
    /**
     * The profession as the generator wants it: a Java expression where the generator maps professions
     * (`VillagerProfession.FARMER`, or the mod's own registry entry), otherwise the namespaced id used in trade-set tags.
     */
    fun getVillagerProfession(): String {
        if (!mappings.has("villagerprofessions")) return (if (isOwn()) modId else "minecraft") + ":" + raw
        if (isOwn()) return mappings.map("_mcreator_map_template", "villagerprofessions")
            .replace("@JavaModName", javaModName(modId)).replace("@REGISTRYNAME", raw.uppercase()).replace("@registryname", raw).replace("@modid", modId)
        mappings.require(raw.uppercase(), "villagerprofessions")
        return mappings.map(raw.uppercase(), "villagerprofessions")
    }
    private fun entries(level: Int) = trades.withIndex().filter { it.value.level == level }.map { "$modId:$raw/$level/${el.name}_${it.index}" }
    fun level1Trades() = entries(1); fun level2Trades() = entries(2); fun level3Trades() = entries(3)
    fun level4Trades() = entries(4); fun level5Trades() = entries(5)
    override fun problem(): String? {
        if (trades.isEmpty()) return "a villager trade element needs at least one trade line"
        if (!isOwn() && raw != "wandering_trader" && raw !in VANILLA_PROFESSIONS)
            return "unknown villager profession '$raw' (use a vanilla profession such as farmer, wandering_trader, or the name of one of your villager professions)"
        val maxLevel = if (isWanderingTrader()) 3 else 5
        trades.firstOrNull { it.level !in 1..maxLevel }?.let { return "trade level ${it.level} is not allowed here (levels 1-$maxLevel)" }
        trades.firstOrNull { it.price1.isEmpty() || it.offer.isEmpty() }?.let { return "every trade needs a price and an offered item" }
        trades.firstNotNullOfOrNull { it.unknownItem() }?.let { return "unknown item '$it' in the trades (use minecraft:emerald, Items.EMERALD, TAG:..., or the name of one of your items)" }
        return null
    }
}
