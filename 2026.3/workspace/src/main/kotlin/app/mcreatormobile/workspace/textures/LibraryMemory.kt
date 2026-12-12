package app.mcreatormobile.workspace.textures

import java.io.File

/** Favourite and recently used library pictures, remembered in a small text file (`F<TAB>path` / `R<TAB>path`). */
class LibraryMemory(private val file: File, private val maxRecent: Int = 40) {
    private val favs = LinkedHashSet<String>()
    private val recents = ArrayList<String>()

    init {
        try {
            file.takeIf { it.isFile }?.readLines()?.forEach { l ->
                val tab = l.indexOf('\t'); if (tab != 1) return@forEach
                val p = l.substring(2).takeIf { it.isNotBlank() } ?: return@forEach
                when (l[0]) { 'F' -> favs.add(p); 'R' -> if (p !in recents && recents.size < maxRecent) recents.add(p) }
            }
        } catch (_: Exception) { /* a damaged file just means an empty memory */ }
    }

    fun favorites(): List<String> = favs.toList()
    fun isFavorite(path: String) = path in favs
    fun recent(): List<String> = recents.toList()

    /** Adds or removes a favourite; returns true when it is now a favourite. */
    fun toggleFavorite(path: String): Boolean {
        val now = if (path in favs) { favs.remove(path); false } else { favs.add(path); true }
        save(); return now
    }

    fun markUsed(path: String) {
        recents.remove(path); recents.add(0, path)
        while (recents.size > maxRecent) recents.removeAt(recents.size - 1)
        save()
    }

    /** Forgets a picture that no longer exists. */
    fun forget(path: String) { favs.remove(path); recents.remove(path); save() }

    private fun save() {
        try {
            file.parentFile?.mkdirs()
            val tmp = File(file.path + ".tmp")
            tmp.writeText((favs.map { "F\t$it" } + recents.map { "R\t$it" }).joinToString("\n"))
            if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        } catch (_: Exception) { }
    }
}

/** The user's own pictures added to the library, as PNG files in one folder. */
class UserTextures(private val dir: File) {
    fun names(): List<String> = dir.listFiles { f -> f.isFile && f.extension == "png" }.orEmpty().sortedByDescending { it.lastModified() }.map { it.nameWithoutExtension }

    fun bytes(name: String): ByteArray? = File(dir, "${clean(name)}.png").takeIf { it.isFile }?.readBytes()

    /** Saves [raster] under a free name derived from [wanted]; returns the name used. */
    fun add(wanted: String, raster: Raster): String {
        dir.mkdirs()
        val base = clean(wanted).ifEmpty { "texture" }
        var name = base; var n = 1
        while (File(dir, "$name.png").exists()) { n++; name = "${base}_$n" }
        File(dir, "$name.png").writeBytes(PngCodec.encode(raster))
        return name
    }

    fun delete(name: String): Boolean = File(dir, "${clean(name)}.png").delete()

    private fun clean(s: String) = s.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9_\\- ]"), "_").trim().take(48)
}
