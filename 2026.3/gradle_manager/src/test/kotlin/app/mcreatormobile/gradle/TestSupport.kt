package app.mcreatormobile.gradle

import com.sun.net.httpserver.HttpServer
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Local HTTP server with Range support; stands in for packages.termux.dev / services.gradle.org. */
class TestServer : AutoCloseable {
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    val routes = ConcurrentHashMap<String, ByteArray>()
    val requests = ConcurrentHashMap<String, MutableList<String?>>() // path -> Range headers
    /** When set, the first response for the path is cut after this many bytes. */
    val truncateOnce = ConcurrentHashMap<String, Int>()
    val base: String get() = "http://127.0.0.1:${server.address.port}/"

    init {
        server.createContext("/") { ex ->
            val path = ex.requestURI.path.removePrefix("/")
            val data = routes[path]
            val range = ex.requestHeaders.getFirst("Range")
            requests.getOrPut(path) { mutableListOf() }.add(range)
            if (data == null) { ex.sendResponseHeaders(404, -1); ex.close(); return@createContext }
            var start = 0
            if (range != null) start = range.removePrefix("bytes=").removeSuffix("-").toInt()
            if (start >= data.size) { ex.sendResponseHeaders(416, -1); ex.close(); return@createContext }
            val body = data.copyOfRange(start, data.size)
            ex.responseHeaders.add("Content-Type", "application/octet-stream")
            if (range != null) {
                ex.responseHeaders.add("Content-Range", "bytes $start-${data.size - 1}/${data.size}")
                ex.sendResponseHeaders(206, body.size.toLong())
            } else ex.sendResponseHeaders(200, body.size.toLong())
            val cut = truncateOnce.remove(path)
            ex.responseBody.use { it.write(body, 0, if (cut != null) minOf(cut, body.size) else body.size) }
        }
        server.start()
    }

    override fun close() = server.stop(0)
}

fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

class TarEntry(val name: String, val type: Char = '0', val data: ByteArray = ByteArray(0), val link: String = "", val mode: Int = 0b110_100_100)

/** Builds a minimal ustar archive (GNU long names when > 100 chars). */
fun buildTar(entries: List<TarEntry>): ByteArray {
    val out = ByteArrayOutputStream()
    fun header(name: String, e: TarEntry, size: Int, type: Char): ByteArray {
        val h = ByteArray(512)
        name.toByteArray().copyInto(h, 0, 0, minOf(100, name.toByteArray().size))
        "%07o".format(e.mode).toByteArray().copyInto(h, 100)
        "%011o".format(size).toByteArray().copyInto(h, 124)
        h[156] = type.code.toByte()
        e.link.toByteArray().copyInto(h, 157, 0, minOf(100, e.link.toByteArray().size))
        "ustar".toByteArray().copyInto(h, 257)
        return h
    }
    fun pad(n: Int) = out.write(ByteArray((512 - n % 512) % 512))
    for (e in entries) {
        if (e.name.length > 100) {
            val ln = (e.name + "\u0000").toByteArray()
            out.write(header("././@LongLink", e, ln.size, 'L')); out.write(ln); pad(ln.size)
        }
        out.write(header(e.name, e, e.data.size, e.type)); out.write(e.data); pad(e.data.size)
    }
    out.write(ByteArray(1024))
    return out.toByteArray()
}

fun gzip(b: ByteArray): ByteArray = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(b) } }.toByteArray()

/** Builds a Debian archive (ar) with a data.tar.gz member. */
fun buildDeb(entries: List<TarEntry>): ByteArray {
    val out = ByteArrayOutputStream()
    out.write("!<arch>\n".toByteArray())
    fun member(name: String, data: ByteArray) {
        out.write(name.padEnd(16).toByteArray()); out.write("0".padEnd(12).toByteArray())
        out.write("0".padEnd(6).toByteArray()); out.write("0".padEnd(6).toByteArray())
        out.write("100644".padEnd(8).toByteArray()); out.write(data.size.toString().padEnd(10).toByteArray())
        out.write("`\n".toByteArray()); out.write(data)
        if (data.size % 2 == 1) out.write('\n'.code)
    }
    member("debian-binary", "2.0\n".toByteArray())
    member("control.tar.gz", gzip(buildTar(emptyList())))
    member("data.tar.gz", gzip(buildTar(entries)))
    return out.toByteArray()
}

const val TP = "./data/data/com.termux/files/usr"

/** A shell script posing as `bin/java` that prints a version banner. Real execution happens in tests. */
fun fakeJavaScript(major: Int): ByteArray =
    ("#!/bin/sh\necho 'openjdk version \"$major.0.1\" 2025-01-01' >&2\nexit 0\n").toByteArray()

fun zipOf(vararg files: Pair<String, ByteArray>): ByteArray {
    val bos = ByteArrayOutputStream()
    ZipOutputStream(bos).use { z -> for ((n, d) in files) { z.putNextEntry(ZipEntry(n)); z.write(d); z.closeEntry() } }
    return bos.toByteArray()
}

fun packagesStanza(name: String, version: String, deps: String, filename: String, deb: ByteArray) =
    "Package: $name\nVersion: $version\n" + (if (deps.isNotEmpty()) "Depends: $deps\n" else "") +
        "Filename: $filename\nSize: ${deb.size}\nSHA256: ${sha256(deb)}\nDescription: test\n"

fun tempDir(prefix: String): File = java.nio.file.Files.createTempDirectory(prefix).toFile()
