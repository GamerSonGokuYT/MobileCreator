package app.mcreatormobile.gradle

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TermuxAndDebTest {
    private val index = TermuxIndex.parse(
        """
        Package: openjdk-21
        Version: 21.0.5
        Depends: libandroid-shmem (>= 0.7), zlib | zlib-ng, libc++
        Filename: pool/main/o/openjdk-21/openjdk-21_21.0.5_aarch64.deb
        Size: 100
        SHA256: aa

        Package: libandroid-shmem
        Version: 0.7
        Depends: libc++
        Filename: pool/main/liba/a.deb
        Size: 10
        SHA256: bb

        Package: zlib
        Version: 1.3
        Filename: pool/main/z/zlib.deb
        Size: 20
        SHA256: cc

        Package: libc++
        Version: 27
        Filename: pool/main/libc/libc++.deb
        Size: 30
        SHA256: dd
        """.trimIndent(),
    )

    @Test fun resolvesDependenciesFirstFirstAlternativeAndSkipsInstalled() {
        assertEquals(listOf("libc++", "libandroid-shmem", "zlib", "openjdk-21"), index.resolve(listOf("openjdk-21")).map { it.name })
        assertEquals(listOf("zlib", "openjdk-21"), index.resolve(listOf("openjdk-21"), setOf("libc++", "libandroid-shmem")).map { it.name })
    }

    @Test fun missingPackageIsReported() {
        assertEquals("openjdk-8", assertFailsWith<PackageNotFoundException> { index.resolve(listOf("openjdk-8")) }.packageName)
        assertNull(index.find("openjdk-8"))
    }

    @Test fun extractsIntoPrefixWithSymlinksAndExecBit() {
        val deb = tempDir("deb").resolve("p.deb")
        deb.writeBytes(buildDeb(listOf(
            TarEntry("$TP/lib/jvm/java-21-openjdk/", '5'),
            TarEntry("$TP/lib/jvm/java-21-openjdk/bin/java", data = fakeJavaScript(21), mode = 0b111_101_101),
            TarEntry("$TP/lib/libz.so", '2', link = "libz.so.1"),
            TarEntry("$TP/lib/abs.so", '2', link = "/data/data/com.termux/files/usr/lib/libz.so.1"),
            TarEntry("$TP/lib/libz.so.1", data = "z".toByteArray()),
            TarEntry("./data/data/com.termux/other/ignored.txt", data = "x".toByteArray()),
            TarEntry("$TP/share/" + "d".repeat(120) + "/long.txt", data = "long".toByteArray()),
        )))
        val root = tempDir("usr")
        val created = DebExtractor.extract(deb, root)
        assertTrue("lib/jvm/java-21-openjdk/bin/java" in created)
        assertTrue(root.resolve("lib/jvm/java-21-openjdk/bin/java").canExecute())
        assertTrue(Files.isSymbolicLink(root.resolve("lib/libz.so").toPath()))
        assertEquals("z", root.resolve("lib/libz.so").readText())
        assertEquals(root.path + "/lib/libz.so.1", Files.readSymbolicLink(root.resolve("lib/abs.so").toPath()).toString())
        assertEquals("long", root.resolve("share/" + "d".repeat(120) + "/long.txt").readText())
        assertTrue(root.walkTopDown().none { it.name == "ignored.txt" })
    }

    @Test fun rejectsPathTraversal() {
        val deb = tempDir("deb").resolve("p.deb")
        deb.writeBytes(buildDeb(listOf(TarEntry("$TP/../../evil.txt", data = "x".toByteArray()))))
        assertFailsWith<DebFormatException> { DebExtractor.extract(deb, tempDir("usr")) }
    }

    @Test fun rejectsWritingThroughEscapingSymlink() {
        // Android shared storage (and some FUSE mounts) cannot create symlinks at all; nothing to verify there.
        val probe = tempDir("symprobe")
        // Some mounts accept the symlink call but cannot follow the link; writing through it is the real check.
        val usable = runCatching {
            val link = java.nio.file.Files.createSymbolicLink(probe.resolve("l").toPath(), probe.toPath()).toFile()
            java.io.File(link, "t.txt").writeText("x"); java.io.File(probe, "t.txt").isFile
        }.getOrDefault(false)
        if (!usable) return
        val outside = tempDir("outside")
        val deb = tempDir("deb").resolve("p.deb")
        deb.writeBytes(buildDeb(listOf(
            TarEntry("$TP/lib/escape", '2', link = outside.path),
            TarEntry("$TP/lib/escape/pwn.txt", data = "x".toByteArray()),
        )))
        assertFailsWith<DebFormatException> { DebExtractor.extract(deb, tempDir("usr")) }
        assertTrue(outside.listFiles()!!.isEmpty())
    }

    @Test fun rejectsGarbage() {
        val f = tempDir("deb").resolve("p.deb"); f.writeText("not a deb at all")
        assertFailsWith<DebFormatException> { DebExtractor.extract(f, tempDir("usr")) }
    }
}
