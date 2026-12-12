package app.mcreatormobile.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ZipSafeTest {
    private fun zip(vararg entries: Pair<String, String>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            for ((n, c) in entries) { z.putNextEntry(ZipEntry(n)); z.write(c.toByteArray()); z.closeEntry() }
        }
        return bos.toByteArray()
    }

    @Test fun extractsNormalArchive() {
        val dir = Files.createTempDirectory("zs").toFile()
        ZipSafe.extract(ByteArrayInputStream(zip("a/b.txt" to "hi")), dir)
        assertEquals("hi", dir.resolve("a/b.txt").readText())
    }

    @Test fun rejectsPathTraversal() {
        val dir = Files.createTempDirectory("zs").toFile()
        assertFailsWith<UnsafeArchiveException> {
            ZipSafe.extract(ByteArrayInputStream(zip("../evil.txt" to "x")), dir)
        }
        assertFailsWith<UnsafeArchiveException> {
            ZipSafe.extract(ByteArrayInputStream(zip("/abs.txt" to "x")), dir)
        }
    }

    @Test fun enforcesSizeLimit() {
        val dir = Files.createTempDirectory("zs").toFile()
        assertFailsWith<UnsafeArchiveException> {
            ZipSafe.extract(ByteArrayInputStream(zip("big.txt" to "x".repeat(100))), dir, ZipSafe.Limits(maxEntryBytes = 10))
        }
    }

    @Test fun zipRoundTrip() {
        val src = Files.createTempDirectory("src").toFile()
        src.resolve("d/e").mkdirs(); src.resolve("d/f.txt").writeText("data"); src.resolve("empty").mkdirs()
        val bos = ByteArrayOutputStream()
        ZipSafe.zipDirectory(src, bos)
        val dst = Files.createTempDirectory("dst").toFile()
        ZipSafe.extract(ByteArrayInputStream(bos.toByteArray()), dst)
        assertEquals("data", dst.resolve("d/f.txt").readText())
        assertTrue(dst.resolve("empty").isDirectory)
    }
}
