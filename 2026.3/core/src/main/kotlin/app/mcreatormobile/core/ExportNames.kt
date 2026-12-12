package app.mcreatormobile.core

/** Folder name for one mod inside the export folder (`Download/MobileCreator/<mod>/`). Safe on every file system. */
object ExportNames {
    fun modFolder(modName: String, modId: String): String {
        val cleaned = modName.trim().replace(Regex("[^\\p{L}\\p{N} ._-]"), "_").replace(Regex("\\s+"), " ").trim('.', ' ', '_').take(64)
        return cleaned.ifEmpty { modId.ifEmpty { "mod" } }
    }
}
