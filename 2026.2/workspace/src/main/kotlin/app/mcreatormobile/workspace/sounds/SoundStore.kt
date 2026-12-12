package app.mcreatormobile.workspace.sounds

import java.io.File

/** The sound files the user imported, as `.ogg` files in `resources/sounds` of the workspace. Minecraft only plays Ogg Vorbis. */
class SoundStore(private val dir: File) {
    private fun file(key: String): File {
        require(Regex("^[a-z][a-z0-9_]{0,95}$").matches(key)) { "Invalid sound file name" }
        return File(dir, "$key.ogg")
    }

    fun has(key: String) = file(key).isFile
    /** The stored Ogg file (for playing it), or null when it was not imported. */
    fun fileOf(key: String): File? = file(key).takeIf { it.isFile }
    fun bytes(key: String): ByteArray? = file(key).takeIf { it.isFile }?.readBytes()
    fun keys(): List<String> = dir.listFiles { f -> f.extension == "ogg" }.orEmpty().map { it.nameWithoutExtension }.sorted()
    fun delete(key: String) { file(key).delete() }

    /** Saves [bytes] under [key]; refuses anything that is not an Ogg file (a renamed .mp3 would make the game log errors). */
    fun save(key: String, bytes: ByteArray) {
        require(isOgg(bytes)) { "Not an Ogg file" }
        dir.mkdirs()
        val tmp = File(dir, "$key.ogg.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(file(key))) { file(key).delete(); check(tmp.renameTo(file(key))) { "Could not save sound" } }
    }

    companion object {
        fun isOgg(b: ByteArray) = b.size > 4 && b[0] == 'O'.code.toByte() && b[1] == 'g'.code.toByte() && b[2] == 'g'.code.toByte() && b[3] == 'S'.code.toByte()
        /** `My Hit Sound.OGG` -> `my_hit_sound`: a file name the game accepts. */
        fun keyFor(displayName: String): String {
            val base = displayName.substringBeforeLast('.').lowercase().replace(Regex("[^a-z0-9_]+"), "_").trim('_').take(90)
            return if (base.isEmpty() || !base[0].isLetter()) "s_$base".trimEnd('_').ifEmpty { "sound" } else base
        }
    }
}
