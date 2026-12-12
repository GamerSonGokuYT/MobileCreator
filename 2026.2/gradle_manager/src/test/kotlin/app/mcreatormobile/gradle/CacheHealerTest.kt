package app.mcreatormobile.gradle

import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CacheHealerTest {
    private fun jar(f: File, vararg entries: String) { f.parentFile.mkdirs(); ZipOutputStream(f.outputStream()).use { z -> entries.forEach { z.putNextEntry(ZipEntry(it)); z.write(1); z.closeEntry() } } }

    @Test fun removesOnlyTheDamagedCacheEntry() {
        val home = Files.createTempDirectory("guh").toFile()
        val bad = File(home, "caches/transforms-4/abc123/metadata.bin").apply { parentFile.mkdirs(); writeText("x") }
        val good = File(home, "caches/transforms-4/def456/metadata.bin").apply { parentFile.mkdirs(); writeText("x") }
        val removed = CacheHealer.heal("> Could not read workspace metadata from ${bad.path}\n", home)
        assertEquals(1, removed.size); assertTrue(!bad.parentFile.exists()); assertTrue(good.exists())
    }

    @Test fun removesTruncatedJarsButKeepsGoodOnes() {
        val home = Files.createTempDirectory("guh").toFile()
        val good = File(home, "caches/modules-2/files-2.1/a/b/1/h/good.jar"); jar(good, "x.class")
        val cut = File(home, "caches/modules-2/files-2.1/a/c/1/h/cut.jar").apply { parentFile.mkdirs(); writeBytes(ByteArray(10)) }
        val removed = CacheHealer.heal("java.util.zip.ZipException: zip END header not found\n", home)
        assertEquals(listOf(cut.path), removed); assertTrue(good.exists())
    }

    @Test fun leavesAlonePlainCompileErrors() {
        val home = Files.createTempDirectory("guh").toFile(); File(home, "caches").mkdirs()
        assertEquals(emptyList(), CacheHealer.heal("error: cannot find symbol\n  symbol: class Foo", home))
        assertEquals(emptyList(), CacheHealer.heal("zip END header not found", File(home, "missing")))
    }

    @Test fun modJarMustHaveClassesAndDescription() {
        val d = Files.createTempDirectory("j").toFile()
        val ok = File(d, "ok.jar"); jar(ok, "a/B.class", "META-INF/neoforge.mods.toml"); assertNull(JarFinder.modProblem(ok))
        val fabric = File(d, "f.jar"); jar(fabric, "a/B.class", "fabric.mod.json"); assertNull(JarFinder.modProblem(fabric))
        val empty = File(d, "e.jar"); jar(empty, "META-INF/MANIFEST.MF"); assertTrue(JarFinder.modProblem(empty)!!.contains("no compiled classes"))
        val noMeta = File(d, "n.jar"); jar(noMeta, "a/B.class"); assertTrue(JarFinder.modProblem(noMeta)!!.contains("mod description"))
    }
}
