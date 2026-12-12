package app.mcreatormobile.core

import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Crash-safe text file storage.
 *
 * Writes go to a temporary file first, then replace the target in one step. The previous good
 * version is kept as `<name>.bak`, so a truncated or corrupt file never loses the whole project.
 */
object AtomicFiles {

    /**
     * @param keepBackupIf decides whether the existing file content is healthy enough to become the
     * new `.bak`. A corrupt current file must never overwrite a good backup.
     */
    fun writeText(target: File, text: String, keepBackupIf: (String) -> Boolean = { true }) {
        val parent = target.absoluteFile.parentFile ?: error("No parent directory for $target")
        parent.mkdirs()
        val tmp = File(parent, target.name + ".tmp")
        FileOutputStream(tmp).use { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
            out.flush()
            out.fd.sync()
        }
        if (target.exists()) {
            val current = runCatching { target.readText() }.getOrNull()
            if (current != null && keepBackupIf(current)) {
                target.copyTo(File(parent, target.name + ".bak"), overwrite = true)
            }
        }
        try {
            Files.move(
                tmp.toPath(), target.toPath(),
                StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    /** Reads and parses [target]; on failure falls back to `.bak` and restores it as the main file. */
    fun <T> readWithRecovery(target: File, parse: (String) -> T): T {
        try {
            return parse(target.readText())
        } catch (primary: Exception) {
            val bak = File(target.absoluteFile.parentFile, target.name + ".bak")
            if (!bak.exists()) throw primary
            val value = try {
                parse(bak.readText())
            } catch (secondary: Exception) {
                primary.addSuppressed(secondary)
                throw primary
            }
            bak.copyTo(target, overwrite = true)
            return value
        }
    }
}
