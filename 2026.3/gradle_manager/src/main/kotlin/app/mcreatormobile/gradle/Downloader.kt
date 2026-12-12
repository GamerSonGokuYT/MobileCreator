package app.mcreatormobile.gradle

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class DownloadException(val kind: Kind, message: String, cause: Throwable? = null) : IOException(message, cause) {
    enum class Kind { NO_NETWORK, HTTP, STORAGE, CHECKSUM, CANCELLED, IO }
}

fun interface ByteProgress {
    fun update(done: Long, total: Long)
}

interface Downloader {
    /**
     * Downloads [url] to [dest] (resuming a partial `.part` file when possible) and verifies [sha256]
     * when given. Throws [DownloadException]. On success [dest] exists and is complete.
     */
    fun download(
        url: String,
        dest: File,
        sha256: String? = null,
        progress: ByteProgress = ByteProgress { _, _ -> },
        cancelled: () -> Boolean = { false },
    )
}

class HttpDownloader(
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 30_000,
    private val minFreeBytesMargin: Long = 64L * 1024 * 1024,
) : Downloader {

    override fun download(url: String, dest: File, sha256: String?, progress: ByteProgress, cancelled: () -> Boolean) {
        dest.absoluteFile.parentFile?.mkdirs()
        // A previously completed and verified file is reused (this is what makes setup resumable).
        if (dest.isFile && sha256 != null && Hashing.sha256(dest).equals(sha256, ignoreCase = true)) {
            progress.update(dest.length(), dest.length())
            return
        }
        val part = File(dest.path + ".part")
        try {
            transfer(url, part, progress, cancelled)
        } catch (e: UnknownHostException) {
            throw DownloadException(DownloadException.Kind.NO_NETWORK, "No network: ${e.message}", e)
        } catch (e: ConnectException) {
            throw DownloadException(DownloadException.Kind.NO_NETWORK, "Cannot connect: ${e.message}", e)
        } catch (e: SocketTimeoutException) {
            throw DownloadException(DownloadException.Kind.NO_NETWORK, "Timed out: ${e.message}", e)
        }
        if (sha256 != null) {
            val actual = Hashing.sha256(part)
            if (!actual.equals(sha256, ignoreCase = true)) {
                part.delete()
                throw DownloadException(DownloadException.Kind.CHECKSUM, "SHA-256 mismatch for $url (expected $sha256, got $actual)")
            }
        }
        dest.delete()
        if (!part.renameTo(dest)) throw DownloadException(DownloadException.Kind.IO, "Cannot finalize ${dest.name}")
    }

    private fun transfer(url: String, part: File, progress: ByteProgress, cancelled: () -> Boolean) {
        var existing = if (part.isFile) part.length() else 0L
        val conn = java.net.URI(url).toURL().openConnection() as HttpURLConnection
        conn.connectTimeout = connectTimeoutMs
        conn.readTimeout = readTimeoutMs
        conn.instanceFollowRedirects = true
        if (existing > 0) conn.setRequestProperty("Range", "bytes=$existing-")
        try {
            val code = conn.responseCode
            when {
                code == 416 -> { // our partial file is not satisfiable: start over
                    part.delete()
                    conn.disconnect()
                    return transfer(url, part, progress, cancelled)
                }
                code == 206 -> Unit
                code == 200 -> existing = 0L // server ignored Range: restart from scratch
                else -> throw DownloadException(DownloadException.Kind.HTTP, "HTTP $code for $url")
            }
            val len = conn.contentLengthLong
            val total = if (len >= 0) len + existing else -1L
            if (total > 0) {
                val free = part.absoluteFile.parentFile.usableSpace
                if (free < (total - existing) + minFreeBytesMargin) {
                    throw DownloadException(DownloadException.Kind.STORAGE, "Not enough free space: need ${total - existing}, have $free")
                }
            }
            RandomAccessFile(part, "rw").use { raf ->
                raf.setLength(existing)
                raf.seek(existing)
                var done = existing
                val buf = ByteArray(64 * 1024)
                conn.inputStream.use { input ->
                    while (true) {
                        if (cancelled()) throw DownloadException(DownloadException.Kind.CANCELLED, "Cancelled")
                        val n = input.read(buf)
                        if (n < 0) break
                        try {
                            raf.write(buf, 0, n)
                        } catch (e: IOException) {
                            throw DownloadException(DownloadException.Kind.STORAGE, "Write failed: ${e.message}", e)
                        }
                        done += n
                        progress.update(done, total)
                    }
                }
                if (total > 0 && done != total) {
                    throw DownloadException(DownloadException.Kind.IO, "Truncated download ($done of $total bytes); it will resume next time")
                }
            }
        } finally {
            conn.disconnect()
        }
    }
}
