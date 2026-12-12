package app.mcreatormobile.core

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Thrown when an archive is unsafe or malformed. */
class UnsafeArchiveException(message: String) : IOException(message)

/**
 * Archive helpers used for workspace import/export/backup and (later) plugin ZIP analysis.
 * Extraction rejects path traversal ("zip slip"), absolute paths and oversized archives.
 */
object ZipSafe {

    data class Limits(
        val maxEntries: Int = 50_000,
        val maxEntryBytes: Long = 512L * 1024 * 1024,
        val maxTotalBytes: Long = 2L * 1024 * 1024 * 1024,
    )

    fun extract(input: InputStream, destDir: File, limits: Limits = Limits()) {
        val root = destDir.apply { mkdirs() }.canonicalFile
        var entries = 0
        var total = 0L
        val buffer = ByteArray(64 * 1024)
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entries++
                if (entries > limits.maxEntries) throw UnsafeArchiveException("Too many entries")
                val name = entry.name.replace('\\', '/')
                if (name.isEmpty() || name.startsWith("/") || name.matches(Regex("^[A-Za-z]:.*")) ||
                    name.split('/').any { it == ".." }
                ) {
                    throw UnsafeArchiveException("Unsafe entry path: ${entry.name}")
                }
                val out = File(root, name).canonicalFile
                if (out != root && !out.path.startsWith(root.path + File.separator)) {
                    throw UnsafeArchiveException("Entry escapes target directory: ${entry.name}")
                }
                if (entry.isDirectory) {
                    out.mkdirs()
                    continue
                }
                out.parentFile?.mkdirs()
                var entryBytes = 0L
                out.outputStream().use { os ->
                    while (true) {
                        val n = zip.read(buffer)
                        if (n < 0) break
                        entryBytes += n
                        total += n
                        if (entryBytes > limits.maxEntryBytes) throw UnsafeArchiveException("Entry too large: ${entry.name}")
                        if (total > limits.maxTotalBytes) throw UnsafeArchiveException("Archive too large")
                        os.write(buffer, 0, n)
                    }
                }
            }
        }
    }

    /** Writes [srcDir] (relative paths, '/' separators) to [out]. [skip] excludes files/directories. */
    fun zipDirectory(srcDir: File, out: OutputStream, skip: (File) -> Boolean = { false }) {
        val root = srcDir.canonicalFile
        ZipOutputStream(out).use { zip ->
            fun walk(dir: File) {
                val children = dir.listFiles()?.sortedBy { it.name } ?: return
                for (f in children) {
                    if (skip(f)) continue
                    val rel = f.relativeTo(root).path.replace(File.separatorChar, '/')
                    if (f.isDirectory) {
                        zip.putNextEntry(ZipEntry("$rel/"))
                        zip.closeEntry()
                        walk(f)
                    } else {
                        zip.putNextEntry(ZipEntry(rel))
                        f.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
            }
            walk(root)
        }
    }
}
