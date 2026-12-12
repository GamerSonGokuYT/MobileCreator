package app.mcreatormobile.gradle

import java.io.File
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JarFinderTest {
    @Test fun ignoresEmptyAndInvalidJars() {
        val dir = tempDir("jar-finder")
        try {
            File(dir, "empty.jar").writeBytes(byteArrayOf())
            File(dir, "broken.jar").writeText("not a zip")
            assertNull(JarFinder.find(dir))
            assertFalse(JarFinder.isValidJar(File(dir, "empty.jar")))
        } finally { dir.deleteRecursively() }
    }

    @Test fun returnsNewestValidModJarAndSkipsSources() {
        val dir = tempDir("jar-finder-valid")
        try {
            fun make(name: String, entryName: String) {
                JarOutputStream(File(dir, name).outputStream()).use { jar ->
                    jar.putNextEntry(JarEntry(entryName)); jar.write(byteArrayOf(1)); jar.closeEntry()
                }
            }
            make("mod.jar", "META-INF/MANIFEST.MF")
            make("mod-sources.jar", "Source.java")
            val found = JarFinder.find(dir)
            assertNotNull(found)
            assertEquals("mod.jar", found.name)
            assertTrue(JarFinder.isValidJar(found))
        } finally { dir.deleteRecursively() }
    }
}
