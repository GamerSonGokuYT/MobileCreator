package app.mcreatormobile.workspace.codegen.ftl

import app.mcreatormobile.workspace.elements.ModElement
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.zip.GZIPOutputStream

/** Writes the small part of NBT a Minecraft structure file needs (gzip compressed, big-endian, as the game reads it). */
object StructureNbt {
    /** `DataVersion` per Minecraft version; a version not listed here uses the newest one known (the game only upgrades older data). */
    private val DATA_VERSIONS = listOf("1.20.1" to 3465, "1.21.1" to 3955, "26.1" to 4790)
    fun dataVersion(minecraftVersion: String): Int =
        DATA_VERSIONS.firstOrNull { minecraftVersion == it.first || minecraftVersion.startsWith(it.first + ".") }?.second ?: DATA_VERSIONS.last().second

    class Block(val x: Int, val y: Int, val z: Int, val state: Int)
    class State(val name: String, val properties: Map<String, String>)

    fun write(dataVersion: Int, size: Triple<Int, Int, Int>, palette: List<State>, blocks: List<Block>): ByteArray {
        val raw = ByteArrayOutputStream()
        GZIPOutputStream(raw).use { gz ->
            DataOutputStream(gz).use { o ->
                fun name(tag: Int, n: String) { o.writeByte(tag); o.writeUTF(n) }
                fun intList(n: String, v: List<Int>) { name(9, n); o.writeByte(3); o.writeInt(v.size); v.forEach(o::writeInt) }
                name(10, "")
                name(3, "DataVersion"); o.writeInt(dataVersion)
                intList("size", listOf(size.first, size.second, size.third))
                name(9, "palette"); o.writeByte(10); o.writeInt(palette.size)
                for (s in palette) {
                    name(8, "Name"); o.writeUTF(s.name)
                    if (s.properties.isNotEmpty()) {
                        name(10, "Properties")
                        for ((k, v) in s.properties) { name(8, k); o.writeUTF(v) }
                        o.writeByte(0)
                    }
                    o.writeByte(0)
                }
                name(9, "blocks"); o.writeByte(10); o.writeInt(blocks.size)
                for (b in blocks) { intList("pos", listOf(b.x, b.y, b.z)); name(3, "state"); o.writeInt(b.state); o.writeByte(0) }
                name(9, "entities"); o.writeByte(10); o.writeInt(0)
                o.writeByte(0)
            }
        }
        return raw.toByteArray()
    }
}

/** A jigsaw pool part: what the template pool template reads as `part.weight`, `part.structure`, `part.projection`, `part.ignoredBlocks`. */
class MPoolPart(val structure: String, val projection: String, val ignoredBlocks: List<MMappedBlock>) {
    val weight = 1
}

/**
 * `structure` element: a building drawn as a text layout (a palette of blocks and layers of rows), saved as a real
 * structure `.nbt` file and placed by a one-piece jigsaw structure that the generators' own templates describe.
 */
class MStructure(
    el: ModElement, private val mappings: Mappings, ref: ModElementRef, modId: String, private val own: Set<String>, ownBiomes: Set<String>,
    private val minecraftVersion: String,
) : ElementData(el, ref, modId), HasProblem {
    override fun getName(): String = s("displayName").ifBlank { el.name }
    val generationStep = MStep(s("generationStep", "SURFACE_STRUCTURES").ifBlank { "SURFACE_STRUCTURES" })
    val restrictionBiomes: List<String> = biomeIds(s("restrictionBiomes", "minecraft:plains"), modId, ownBiomes)
    val spacing = i("spacing", 20)
    val separation = i("separation", 8)
    val size = i("size", 1)
    val maxDistanceFromCenter = i("maxDistanceFromCenter", 80)
    val terrainAdaptation: String = s("terrainAdaptation", "beard_thin").ifBlank { "none" }
    @JvmField val useStartHeight = b("useStartHeight")
    val startHeightProviderType: String = s("startHeightProviderType", "UNIFORM")
    val startHeightMin = i("startHeightMin", 0)
    val startHeightMax = i("startHeightMax", 0)
    val surfaceDetectionType: String = s("surfaceDetectionType", "WORLD_SURFACE_WG")
    val projection: String = s("projection", "rigid")
    private val ignored: List<MMappedBlock> = s("ignoredBlocks", "Blocks.STRUCTURE_VOID").split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }.map { MMappedBlock(it, mappings, own) }
    val jigsawPools: List<Any> = emptyList()
    fun getPoolParts(): List<MPoolPart> = listOf(MPoolPart(el.name, projection, ignored))

    private class Parsed(val size: Triple<Int, Int, Int>, val palette: List<StructureNbt.State>, val blocks: List<StructureNbt.Block>)
    private val parsed: Result<Parsed> = runCatching { parse() }
    /** The imported structure file, while the layout still is the imported one (keeps chests, signs, mobs and jigsaw blocks). */
    private val rawNbt: ByteArray? = app.mcreatormobile.workspace.structures.StructureRaw.decode(s("structureNbt"), s("palette"), s("layers"))

    private fun registryName(raw: String): String {
        val item = MRecipeItem(raw.trim().let { if (it.startsWith("minecraft:")) "Blocks." + it.removePrefix("minecraft:").uppercase() else it }, mappings, own)
        val u = item.getUnmappedValue()
        require(u.isNotEmpty() && !u.startsWith("TAG:") && !u.startsWith("Items.")) { "'$raw' is not a block" }
        if (u.startsWith("CUSTOM:")) return "$modId:${u.removePrefix("CUSTOM:").substringBefore('.')}"
        val mapped = runCatching { item.getMappedValue(1) }.getOrElse { throw IllegalArgumentException("unknown block '$raw' (use Blocks.NAME, minecraft:name or one of your block names)") }
        // some keys (Blocks.STONE) name the block and also list a tag as their second form: the block itself is the first form
        if (mapped.startsWith("#")) {
            val own = runCatching { item.getMappedValue(0) }.getOrDefault("")
            require(Regex("Blocks\\.[A-Z0-9_]+").matches(own)) { "'$raw' is a block group, not one block" }
            return "minecraft:" + own.removePrefix("Blocks.").lowercase()
        }
        // a modern name such as Blocks.STONE_BRICKS is its own code form: its registry name is the lower-case constant
        return if (mapped.startsWith("Blocks.")) "minecraft:" + mapped.removePrefix("Blocks.").lowercase() else if (':' in mapped) mapped else "minecraft:$mapped"
    }

    private fun parse(): Parsed {
        val palette = LinkedHashMap<Char, StructureNbt.State>()
        for (line in s("palette", "S = Blocks.STONE_BRICKS").lines().map { it.trim() }.filter { it.isNotEmpty() }) {
            val m = Regex("^(\\S)\\s*=\\s*([^\\[\\s]+)\\s*(?:\\[(.*)])?$").matchEntire(line)
                ?: throw IllegalArgumentException("palette line '$line' should look like  S = Blocks.STONE_BRICKS  or  L = Blocks.OAK_LOG [axis=y]")
            val c = m.groupValues[1][0]
            require(c != '.' && c != '_') { "'$c' is reserved ('.' = leave the terrain, '_' = air); pick another letter" }
            require(c !in palette) { "palette letter '$c' is defined twice" }
            val props = LinkedHashMap<String, String>()
            m.groups[3]?.value?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.forEach { p ->
                val kv = p.split('=').map { it.trim() }
                require(kv.size == 2 && kv.all { it.isNotEmpty() }) { "block property '$p' should look like axis=y" }
                props[kv[0]] = kv[1]
            }
            palette[c] = StructureNbt.State(registryName(m.groupValues[2]), props)
        }
        require(palette.isNotEmpty()) { "the palette is empty" }
        val rawLayers = ArrayList<MutableList<String>>().apply { add(ArrayList()) }
        for (line in s("layers", "SSS\nSSS\nSSS\n---\nS.S\n...\nS.S").lines().map { it.trim() }) {
            if (line == "---") rawLayers.add(ArrayList()) else if (line.isNotEmpty()) rawLayers.last().add(line)
        }
        val layers = rawLayers.filter { it.isNotEmpty() }
        require(layers.isNotEmpty()) { "the layout has no layers" }
        val depth = layers.first().size; val width = layers.first().first().length
        require(layers.all { it.size == depth && it.all { r -> r.length == width } }) { "every layer must have the same number of rows and every row the same length (layer rows are $depth x $width)" }
        require(width <= 128 && depth <= 128 && layers.size <= 128) { "a structure can be at most 128 blocks wide, deep and high" }
        val states = ArrayList<StructureNbt.State>(); val index = HashMap<Char, Int>()
        val blocks = ArrayList<StructureNbt.Block>()
        for ((y, layer) in layers.withIndex()) for ((z, row) in layer.withIndex()) for ((x, c) in row.withIndex()) {
            if (c == '.') continue
            val st = if (c == '_') StructureNbt.State("minecraft:air", emptyMap()) else palette[c] ?: throw IllegalArgumentException("layer ${y + 1}, row ${z + 1}: '$c' is not in the palette")
            val idx = index.getOrPut(c) { states += st; states.size - 1 }
            blocks += StructureNbt.Block(x, y, z, idx)
        }
        require(blocks.isNotEmpty()) { "the layout places no blocks (every character is '.')" }
        return Parsed(Triple(width, layers.size, depth), states, blocks)
    }

    override fun problem(): String? {
        if (rawNbt == null) parsed.exceptionOrNull()?.let { return it.message ?: it.toString() }
        if (spacing <= separation) return "spacing ($spacing) must be larger than separation ($separation)"
        if (useStartHeight && startHeightMin > startHeightMax) return "the lowest start height ($startHeightMin) is above the highest ($startHeightMax)"
        return null
    }

    /** The gzip-compressed `.nbt` file for this structure. */
    fun nbt(): ByteArray = rawNbt ?: parsed.getOrThrow().let { StructureNbt.write(StructureNbt.dataVersion(minecraftVersion), it.size, it.palette, it.blocks) }
}
