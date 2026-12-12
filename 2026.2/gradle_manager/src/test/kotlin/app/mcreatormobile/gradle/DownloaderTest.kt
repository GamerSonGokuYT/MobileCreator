package app.mcreatormobile.gradle

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DownloaderTest {
    private val dl = HttpDownloader(minFreeBytesMargin = 0)

    @Test fun downloadsAndVerifies() = TestServer().use { s ->
        val data = ByteArray(300_000) { (it % 251).toByte() }
        s.routes["f.bin"] = data
        val dest = tempDir("dl").resolve("f.bin")
        val seen = ArrayList<Long>()
        dl.download(s.base + "f.bin", dest, sha256(data), ByteProgress { d, t -> seen += d; assertEquals(data.size.toLong(), t) })
        assertEquals(sha256(data), Hashing.sha256(dest))
        assertEquals(data.size.toLong(), seen.last())
        assertFalse(dest.resolveSibling("f.bin.part").exists())
    }

    @Test fun resumesInterruptedDownload() = TestServer().use { s ->
        val data = ByteArray(200_000) { (it * 7).toByte() }
        s.routes["f.bin"] = data
        s.truncateOnce["f.bin"] = 50_000
        val dest = tempDir("dl").resolve("f.bin")
        val e = assertFailsWith<DownloadException> { dl.download(s.base + "f.bin", dest, sha256(data)) }
        assertTrue(e.kind == DownloadException.Kind.IO || e.kind == DownloadException.Kind.NO_NETWORK, e.kind.toString())
        assertTrue(dest.resolveSibling("f.bin.part").length() in 1..60_000)
        dl.download(s.base + "f.bin", dest, sha256(data))
        assertEquals(sha256(data), Hashing.sha256(dest))
        assertTrue(s.requests["f.bin"]!!.last()!!.startsWith("bytes="))   // second request used Range
    }

    @Test fun checksumMismatchIsRejectedAndNotKept() = TestServer().use { s ->
        s.routes["f.bin"] = "hello".toByteArray()
        val dest = tempDir("dl").resolve("f.bin")
        val e = assertFailsWith<DownloadException> { dl.download(s.base + "f.bin", dest, "0".repeat(64)) }
        assertEquals(DownloadException.Kind.CHECKSUM, e.kind)
        assertFalse(dest.exists()); assertFalse(dest.resolveSibling("f.bin.part").exists())
    }

    @Test fun http404() = TestServer().use { s ->
        val e = assertFailsWith<DownloadException> { dl.download(s.base + "nope", tempDir("dl").resolve("x")) }
        assertEquals(DownloadException.Kind.HTTP, e.kind)
    }

    @Test fun noNetwork() {
        val e = assertFailsWith<DownloadException> { dl.download("http://127.0.0.1:1/x", tempDir("dl").resolve("x")) }
        assertEquals(DownloadException.Kind.NO_NETWORK, e.kind)
    }

    @Test fun cancelStops() = TestServer().use { s ->
        s.routes["f.bin"] = ByteArray(500_000)
        val e = assertFailsWith<DownloadException> { dl.download(s.base + "f.bin", tempDir("dl").resolve("x"), null, ByteProgress { _, _ -> }, { true }) }
        assertEquals(DownloadException.Kind.CANCELLED, e.kind)
    }

    @Test fun alreadyVerifiedFileIsReusedWithoutRequest() = TestServer().use { s ->
        val data = "abc".toByteArray()
        val dest = tempDir("dl").resolve("f"); dest.writeBytes(data)
        dl.download(s.base + "f", dest, sha256(data))
        assertTrue(s.requests.isEmpty())
    }
}
