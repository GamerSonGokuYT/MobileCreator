package app.mcreatormobile.workspace.structures

import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.util.zip.GZIPInputStream

/** Reads a vanilla structure `.nbt` file (from a structure block, or any tool that saves one) into the palette/layers text of a structure element. */
object StructureImport {
    class Result(val palette: String, val layers: String, val width: Int, val height: Int, val depth: Int, val blockCount: Int, val notes: List<String>, val raw: String = "")

    private class Tag(val id: Int, val value: Any?)

    /** Letters offered to the palette; `.`, `_`, `-`, `[`, `]`, `=` and `,` have a meaning of their own. */
    private const val LETTERS = "SWLBCDEFGHIJKMNOPQRTUVXYZabcdefghijklmnopqrstuvwxyz0123456789#$%&*+/:;<>?@^~!"

    fun import(bytes: ByteArray): Result {
        val root = try { readRoot(bytes) } catch (e: Exception) { throw IllegalArgumentException("this is not a structure .nbt file (${e.message ?: e.javaClass.simpleName})") }
        @Suppress("UNCHECKED_CAST") val map = root.value as? Map<String, Tag> ?: throw IllegalArgumentException("this is not a structure .nbt file")
        val size = (map["size"]?.value as? List<*>)?.map { (it as Tag).value as Int } ?: throw IllegalArgumentException("the file has no size (is it a structure?)")
        require(size.size == 3) { "the size of the structure is not x, y, z" }
        val (w, h, d) = size
        require(w in 1..128 && h in 1..128 && d in 1..128) { "a structure can be at most 128 blocks wide, deep and high (this one is $w x $h x $d)" }
        val palettes = map["palette"]?.value as? List<*> ?: (map["palettes"]?.value as? List<*>)?.firstOrNull()?.let { (it as Tag).value as? List<*> } ?: throw IllegalArgumentException("the file has no palette")
        data class St(val name: String, val props: Map<String, String>)
        val states = palettes.map { t ->
            @Suppress("UNCHECKED_CAST") val m = (t as Tag).value as Map<String, Tag>
            St(m["Name"]?.value as? String ?: "minecraft:air", (m["Properties"]?.value as? Map<*, *>).orEmpty().entries.associate { (k, v) -> k.toString() to ((v as Tag).value.toString()) })
        }
        val grid = Array(h) { Array(d) { CharArray(w) { '.' } } }
        val letterOf = HashMap<Int, Char>(); val used = LinkedHashMap<Char, St>(); val notes = ArrayList<String>()
        var count = 0
        for (b in map["blocks"]?.value as? List<*> ?: emptyList<Any>()) {
            @Suppress("UNCHECKED_CAST") val m = (b as Tag).value as Map<String, Tag>
            val pos = (m["pos"]?.value as? List<*>)?.map { (it as Tag).value as Int } ?: continue
            val st = m["state"]?.value as? Int ?: continue
            val s = states.getOrNull(st) ?: continue
            if (pos[0] !in 0 until w || pos[1] !in 0 until h || pos[2] !in 0 until d) continue
            val c = when (s.name) {
                "minecraft:air", "minecraft:cave_air", "minecraft:void_air" -> '_'
                "minecraft:structure_void" -> '.'
                else -> letterOf.getOrPut(st) {
                    val pref = s.name.substringAfter(':').firstOrNull()?.uppercaseChar()
                    val free = (listOfNotNull(pref) + LETTERS.toList()).firstOrNull { it in LETTERS && it !in used }
                        ?: throw IllegalArgumentException("the structure uses more different blocks than the palette can name (${LETTERS.length})")
                    used[free] = s; free
                }
            }
            if (c != '.') { grid[pos[1]][pos[2]][pos[0]] = c; count++ }
        }
        require(count > 0) { "the structure has no blocks" }
        val hasEntities = (map["entities"]?.value as? List<*>).orEmpty().isNotEmpty()
        val hasBlockEntities = (map["blocks"]?.value as? List<*>).orEmpty().any { ((it as Tag).value as? Map<*, *>)?.containsKey("nbt") == true }
        if (hasEntities || hasBlockEntities) notes += "chests and their contents, signs, spawners, jigsaw blocks and mobs in the file are kept exactly as they are while you do not edit the layout"
        val foreign = used.values.map { it.name.substringBefore(':') }.filter { it != "minecraft" }.toSet()
        if (foreign.isNotEmpty()) notes += "blocks of other mods (${foreign.joinToString()}) are kept in the file but cannot be named in the palette"
        val palette = used.entries.joinToString("\n") { (c, s) -> "$c = ${s.name}" + if (s.props.isEmpty()) "" else " [" + s.props.entries.joinToString(",") { "${it.key}=${it.value}" } + "]" }
        val layers = grid.joinToString("\n---\n") { layer -> layer.joinToString("\n") { String(it) } }
        return Result(palette, layers, w, h, d, count, notes, StructureRaw.encode(bytes, palette, layers))
    }

    private fun readRoot(bytes: ByteArray): Tag {
        val stream = if (bytes.size > 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) GZIPInputStream(ByteArrayInputStream(bytes)) else ByteArrayInputStream(bytes)
        DataInputStream(stream).use { i ->
            val id = i.readUnsignedByte()
            require(id == 10) { "the file does not start with a compound" }
            i.readUTF()
            return Tag(10, readCompound(i, 0))
        }
    }

    private fun readCompound(i: DataInputStream, depth: Int): Map<String, Tag> {
        require(depth < 64) { "nesting too deep" }
        val out = LinkedHashMap<String, Tag>()
        while (true) {
            val id = i.readUnsignedByte()
            if (id == 0) return out
            val name = i.readUTF()
            out[name] = Tag(id, readValue(i, id, depth + 1))
        }
    }

    private fun readValue(i: DataInputStream, id: Int, depth: Int): Any? = when (id) {
        1 -> i.readByte().toInt()
        2 -> i.readShort().toInt()
        3 -> i.readInt()
        4 -> i.readLong()
        5 -> i.readFloat()
        6 -> i.readDouble()
        7 -> { val n = i.readInt(); require(n in 0..(1 shl 24)); i.readFully(ByteArray(n)); null }
        8 -> i.readUTF()
        9 -> { val t = i.readUnsignedByte(); val n = i.readInt(); require(n in 0..(1 shl 24)); List(n) { Tag(t, readValue(i, t, depth + 1)) } }
        10 -> readCompound(i, depth)
        11 -> { val n = i.readInt(); require(n in 0..(1 shl 24)); repeat(n) { i.readInt() }; null }
        12 -> { val n = i.readInt(); require(n in 0..(1 shl 24)); repeat(n) { i.readLong() }; null }
        else -> throw IllegalArgumentException("unknown tag type $id")
    }
}

/**
 * The original structure file travels with an imported structure element, so block entities, entities and jigsaw blocks survive.
 * It is only used while the palette and layers are the ones that were imported (a checksum tells); once the layout is edited the text wins.
 */
object StructureRaw {
    private fun sum(palette: String, layers: String): String =
        java.util.zip.CRC32().also { it.update((palette.trim() + "\u0000" + layers.trim()).toByteArray(Charsets.UTF_8)) }.value.toString(16)

    fun encode(bytes: ByteArray, palette: String, layers: String): String {
        val gz = if (bytes.size > 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) bytes else java.io.ByteArrayOutputStream().also { o -> java.util.zip.GZIPOutputStream(o).use { it.write(bytes) } }.toByteArray()
        return sum(palette, layers) + ":" + java.util.Base64.getEncoder().encodeToString(gz)
    }

    /** The imported file when it still belongs to this palette and layout, otherwise null. */
    fun decode(raw: String, palette: String, layers: String): ByteArray? {
        val t = raw.trim()
        if (t.isEmpty() || ':' !in t) return null
        if (t.substringBefore(':') != sum(palette, layers)) return null
        return try { java.util.Base64.getDecoder().decode(t.substringAfter(':')) } catch (e: IllegalArgumentException) { null }
    }
}
