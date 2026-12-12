package app.mcreatormobile.workspace.textures

import java.io.Closeable
import java.io.File
import java.util.zip.ZipFile

/** One picture in a [TexturePack]: [category] is the top-level folder, [name] the file name without ".png". */
data class PackEntry(val category: String, val name: String, val path: String)

/**
 * A read-only library of ready-made textures stored as a zip (`<Category>/<name>.png`).
 * Picture entries (png/jpg) are listed; the pictures are read one at a time, so a large pack stays cheap.
 */
class TexturePack(file: File) : Closeable {
    private val zip = ZipFile(file)

    val entries: List<PackEntry> = zip.entries().asSequence()
        .filter { !it.isDirectory && IMAGE_EXT.any { e -> it.name.endsWith(e, ignoreCase = true) } && it.name.count { c -> c == '/' } == 1 && !it.name.contains("..") }
        .map { PackEntry(it.name.substringBefore('/'), it.name.substringAfter('/').substringBeforeLast('.'), it.name) }
        .sortedWith(compareBy({ it.category }, { naturalKey(it.name) }))
        .toList()

    val categories: List<String> = entries.map { it.category }.distinct()

    fun inCategory(category: String, query: String = ""): List<PackEntry> {
        val q = query.trim()
        return entries.filter { it.category == category && (q.isEmpty() || it.name.contains(q, ignoreCase = true)) }
    }

    /** The PNG bytes of [entry]. */
    fun bytes(entry: PackEntry): ByteArray {
        val e = zip.getEntry(entry.path) ?: throw IllegalArgumentException("missing ${entry.path}")
        return zip.getInputStream(e).use { it.readBytes() }
    }

    /** Pixel size of a PNG [entry] read from its header, without decoding it; null for other formats. */
    fun size(entry: PackEntry): Pair<Int, Int>? {
        val e = zip.getEntry(entry.path) ?: return null
        val h = zip.getInputStream(e).use { s -> ByteArray(24).also { b -> var n = 0; while (n < 24) { val r = s.read(b, n, 24 - n); if (r < 0) return null; n += r } } }
        if (h[0] != 0x89.toByte() || h[1] != 'P'.code.toByte()) return null
        fun int(o: Int) = (h[o].toInt() and 0xff shl 24) or (h[o + 1].toInt() and 0xff shl 16) or (h[o + 2].toInt() and 0xff shl 8) or (h[o + 3].toInt() and 0xff)
        return int(16) to int(20)
    }

    override fun close() = zip.close()

    private companion object { val IMAGE_EXT = listOf(".png", ".jpg", ".jpeg") }

    private fun naturalKey(s: String): String = s.lowercase().replace(Regex("\\d+")) { it.value.padStart(6, '0') }
}
