package app.mcreatormobile.gradle

import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.util.zip.GZIPInputStream

class DebFormatException(message: String) : IOException(message)

/**
 * Extracts Termux `.deb` packages into a private prefix directory.
 *
 * Termux files live under `data/data/com.termux/files/usr/`; that part of every path is replaced by
 * [prefixRoot]. Anything outside that tree is ignored. Paths and symlinks are checked so a malicious
 * archive cannot write outside [prefixRoot].
 */
object DebExtractor {
    const val TERMUX_PREFIX = "data/data/com.termux/files/usr"

    /**
     * Refuses an entry whose parent directories include a symlink that leads outside [root]. Done by reading the
     * links themselves, so it does not depend on how a particular file system canonicalizes paths.
     */
    private fun rejectEscapingSymlinkAncestors(root: File, rel: String, name: String) {
        val rootPath = root.toPath().normalize()
        var current = root.toPath()
        val parts = rel.split('/').filter { it.isNotEmpty() }.dropLast(1)
        for (part in parts) {
            current = current.resolve(part)
            if (!Files.isSymbolicLink(current)) continue
            val dest = current.parent.resolve(Files.readSymbolicLink(current)).normalize()
            if (!dest.startsWith(rootPath)) throw DebFormatException("Entry escapes prefix through a symlink: $name")
        }
    }

    /** @return paths (relative to [prefixRoot]) of everything created. */
    fun extract(deb: File, prefixRoot: File, cancelled: () -> Boolean = { false }): List<String> {
        val root = prefixRoot.apply { mkdirs() }.canonicalFile
        FileInputStream(deb).use { raw ->
            val magic = ByteArray(8)
            readFully(raw, magic, 8)
            if (String(magic, Charsets.US_ASCII) != "!<arch>\n") throw DebFormatException("Not a .deb (ar) file: ${deb.name}")
            while (true) {
                val header = ByteArray(60)
                val got = raw.read(header, 0, 1)
                if (got < 0) break
                readFully(raw, header, 60, 1)
                val name = String(header, 0, 16, Charsets.US_ASCII).trim().trimEnd('/')
                val size = String(header, 48, 10, Charsets.US_ASCII).trim().toLongOrNull()
                    ?: throw DebFormatException("Bad ar header in ${deb.name}")
                if (name.startsWith("data.tar")) {
                    val member = LimitedInputStream(raw, size)
                    val stream: InputStream = when {
                        name.endsWith(".xz") -> XzSupport.open(member)
                        name.endsWith(".gz") -> GZIPInputStream(member)
                        name == "data.tar" -> member
                        else -> throw DebFormatException("Unsupported data compression: $name")
                    }
                    return untar(stream, root, cancelled)
                }
                skipFully(raw, size + (size and 1L))
            }
        }
        throw DebFormatException("No data.tar member in ${deb.name}")
    }

    private fun untar(input: InputStream, root: File, cancelled: () -> Boolean): List<String> {
        val created = ArrayList<String>()
        var longName: String? = null
        var longLink: String? = null
        val rootPath = root.path
        val header = ByteArray(512)
        while (true) {
            if (cancelled()) throw DownloadException(DownloadException.Kind.CANCELLED, "Cancelled")
            if (!tryReadBlock(input, header)) break
            if (header.all { it == 0.toByte() }) break
            var name = cString(header, 0, 100)
            val magic = String(header, 257, 5, Charsets.US_ASCII)
            if (magic == "ustar") {
                val prefix = cString(header, 345, 155)
                if (prefix.isNotEmpty()) name = "$prefix/$name"
            }
            val size = octal(header, 124, 12)
            val type = header[156].toInt().toChar()
            var link = cString(header, 157, 100)
            val mode = octal(header, 100, 8).toInt()
            val padded = (size + 511) / 512 * 512

            when (type) {
                'L' -> { longName = String(readExactly(input, size.toInt()), Charsets.UTF_8).trimEnd('\u0000'); skipFully(input, padded - size); continue }
                'K' -> { longLink = String(readExactly(input, size.toInt()), Charsets.UTF_8).trimEnd('\u0000'); skipFully(input, padded - size); continue }
                'x' -> {
                    val pax = parsePax(readExactly(input, size.toInt()))
                    skipFully(input, padded - size)
                    pax["path"]?.let { longName = it }
                    pax["linkpath"]?.let { longLink = it }
                    continue
                }
                'g' -> { skipFully(input, padded); continue }
            }
            longName?.let { name = it }
            longLink?.let { link = it }
            longName = null; longLink = null

            val rel = relativeInPrefix(name)
            if (rel == null) { skipFully(input, padded); continue }
            if (rel.isEmpty()) { skipFully(input, padded); continue }
            val target = File(root, rel)
            rejectEscapingSymlinkAncestors(root, rel, name)
            val canonicalParent = (target.parentFile ?: root).apply { mkdirs() }.canonicalFile
            if (canonicalParent.path != rootPath && !canonicalParent.path.startsWith(rootPath + File.separator)) {
                throw DebFormatException("Entry escapes prefix: $name")
            }
            // A parent that is a dangling symlink (or a file) cannot hold the entry; report it as a bad package
            // instead of letting a FileNotFoundException escape from the write below.
            if (!canonicalParent.isDirectory) throw DebFormatException("Cannot create parent directory for $name")
            val safeTarget = File(canonicalParent, target.name)
            when (type) {
                '5' -> { safeTarget.mkdirs(); skipFully(input, padded) }
                '0', '\u0000', '7' -> {
                    if (safeTarget.exists() || Files.isSymbolicLink(safeTarget.toPath())) safeTarget.delete()
                    safeTarget.outputStream().use { out ->
                        var left = size
                        val buf = ByteArray(64 * 1024)
                        while (left > 0) {
                            val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                            if (n < 0) throw DebFormatException("Truncated tar entry $name")
                            out.write(buf, 0, n)
                            left -= n
                        }
                    }
                    skipFully(input, padded - size)
                    if (mode and 0b001_001_001 != 0) safeTarget.setExecutable(true, false)
                    created += rel
                }
                '2' -> {
                    val fixed = if (link.startsWith("/$TERMUX_PREFIX")) root.path + link.removePrefix("/$TERMUX_PREFIX") else link
                    if (safeTarget.exists() || Files.isSymbolicLink(safeTarget.toPath())) safeTarget.delete()
                    Files.createSymbolicLink(safeTarget.toPath(), java.nio.file.Paths.get(fixed))
                    skipFully(input, padded)
                    created += rel
                }
                '1' -> {
                    val src = relativeInPrefix(link)?.let { File(root, it) }
                    if (src != null && src.isFile) {
                        safeTarget.delete()
                        src.copyTo(safeTarget, overwrite = true)
                        if (src.canExecute()) safeTarget.setExecutable(true, false)
                        created += rel
                    }
                    skipFully(input, padded)
                }
                else -> skipFully(input, padded)
            }
        }
        return created
    }

    /** `./data/data/com.termux/files/usr/lib/x` -> `lib/x`; null when outside the prefix or unsafe. */
    internal fun relativeInPrefix(raw: String): String? {
        var n = raw.replace('\\', '/').trimStart('.', '/').trimEnd('/')
        if (n == TERMUX_PREFIX) return ""
        if (!n.startsWith("$TERMUX_PREFIX/")) return null
        n = n.removePrefix("$TERMUX_PREFIX/")
        if (n.split('/').any { it == ".." }) throw DebFormatException("Unsafe path: $raw")
        return n
    }

    private fun parsePax(data: ByteArray): Map<String, String> {
        val out = HashMap<String, String>()
        val text = String(data, Charsets.UTF_8)
        for (line in text.split('\n')) {
            val sp = line.indexOf(' ')
            if (sp < 0) continue
            val kv = line.substring(sp + 1)
            val eq = kv.indexOf('=')
            if (eq > 0) out[kv.substring(0, eq)] = kv.substring(eq + 1)
        }
        return out
    }

    private fun cString(b: ByteArray, off: Int, len: Int): String {
        var end = off
        while (end < off + len && b[end] != 0.toByte()) end++
        return String(b, off, end - off, Charsets.UTF_8)
    }

    private fun octal(b: ByteArray, off: Int, len: Int): Long {
        if (b[off].toInt() and 0x80 != 0) { // GNU base-256 encoding
            var v = (b[off].toInt() and 0x7f).toLong()
            for (i in 1 until len) v = (v shl 8) or (b[off + i].toLong() and 0xff)
            return v
        }
        val s = cString(b, off, len).trim()
        return if (s.isEmpty()) 0 else s.toLong(8)
    }

    private fun tryReadBlock(input: InputStream, buf: ByteArray): Boolean {
        var off = 0
        while (off < buf.size) {
            val n = input.read(buf, off, buf.size - off)
            if (n < 0) return if (off == 0) false else throw DebFormatException("Truncated tar header")
            off += n
        }
        return true
    }

    private fun readExactly(input: InputStream, n: Int): ByteArray {
        val b = ByteArray(n)
        readFully(input, b, n)
        return b
    }

    private fun readFully(input: InputStream, buf: ByteArray, n: Int, start: Int = 0) {
        var off = start
        while (off < n) {
            val r = input.read(buf, off, n - off)
            if (r < 0) throw DebFormatException("Unexpected end of file")
            off += r
        }
    }

    private fun skipFully(input: InputStream, count: Long) {
        var left = count
        val sink = ByteArray(8192)
        while (left > 0) {
            val n = input.read(sink, 0, minOf(sink.size.toLong(), left).toInt())
            if (n < 0) throw DebFormatException("Unexpected end of file")
            left -= n
        }
    }

    /** Exposes at most [limit] bytes of [source] and never closes it. */
    private class LimitedInputStream(private val source: InputStream, private var left: Long) : InputStream() {
        override fun read(): Int {
            if (left <= 0) return -1
            val b = source.read()
            if (b >= 0) left--
            return b
        }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left <= 0) return -1
            val n = source.read(b, off, minOf(len.toLong(), left).toInt())
            if (n > 0) left -= n
            return n
        }
        override fun close() {}
    }
}
