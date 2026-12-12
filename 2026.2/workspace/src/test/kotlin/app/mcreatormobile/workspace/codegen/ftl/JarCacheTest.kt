package app.mcreatormobile.workspace.codegen.ftl

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class JarCacheTest {
    private fun jar(f: File, vararg classes: String) = ZipOutputStream(f.outputStream()).use { z -> classes.forEach { z.putNextEntry(ZipEntry("$it.class")); z.closeEntry() } }

    @Test fun secondIndexUsesCacheAndChangedJarIsReread() {
        ClassIndex.clearJarCache()
        val d = java.nio.file.Files.createTempDirectory("jc").toFile(); val f = File(d, "a.jar")
        jar(f, "p/q/Foo", "p/q/Bar")
        val a = ClassIndex(); assertEquals(2, a.addJar(f)); assertEquals(1, ClassIndex.cachedJars())
        val b = ClassIndex(); assertEquals(2, b.addJar(f)); assertEquals(setOf("p.q"), b.packagesOf("Foo")); assertEquals(1, ClassIndex.cachedJars())
        jar(f, "p/q/Foo", "p/q/Bar", "p/r/Baz"); f.setLastModified(f.lastModified() + 5000)
        val c = ClassIndex(); assertEquals(3, c.addJar(f)); assertTrue(c.packagesOf("Baz").isNotEmpty())
        ClassIndex.clearJarCache(); d.deleteRecursively()
    }

    @Test fun classpathJarsAreIndexedWithoutDiscoveryRules() {
        ClassIndex.clearJarCache()
        val d = java.nio.file.Files.createTempDirectory("cp").toFile(); val f = File(d, "weird/place/neoforge-x.jar"); f.parentFile.mkdirs()
        jar(f, "net/neoforged/bus/api/IEventBus", "net/neoforged/neoforge/common/NeoForge")
        val idx = ClassIndexBuilder.build(emptySequence(), emptyList(), classpathJars = listOf(f))
        assertEquals(setOf("net.neoforged.bus.api"), idx.packagesOf("IEventBus"))
        assertTrue(idx.hasPackagePrefix("net.neoforged"))
        ClassIndex.clearJarCache(); d.deleteRecursively()
    }
}
