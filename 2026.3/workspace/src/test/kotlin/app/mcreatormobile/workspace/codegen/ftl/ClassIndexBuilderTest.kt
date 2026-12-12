package app.mcreatormobile.workspace.codegen.ftl

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream

class ClassIndexBuilderTest {
    @Test fun `indexes only bounded matching jars`() {
        val root = createTempDir(prefix = "class-index-")
        try {
            val relevant = File(root, "cache/net.minecraft/client.jar")
            relevant.parentFile.mkdirs()
            JarOutputStream(relevant.outputStream()).use { jar ->
                jar.putNextEntry(JarEntry("net/minecraft/client/Minecraft.class"))
                jar.write(byteArrayOf(1, 2, 3))
                jar.closeEntry()
            }
            val irrelevant = File(root, "cache/com/example/Unrelated.class.jar")
            irrelevant.parentFile.mkdirs()
            JarOutputStream(irrelevant.outputStream()).use { jar ->
                jar.putNextEntry(JarEntry("com/example/Unrelated.class"))
                jar.write(byteArrayOf(1))
                jar.closeEntry()
            }

            val index = ClassIndexBuilder.build(emptySequence(), listOf(File(root, "cache")), maxJars = 4)
            assertTrue(index.hasPackagePrefix("net.minecraft"))
            assertFalse(index.hasPackagePrefix("com.example"))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun `jar entry scan respects cap`() {
        val root = createTempDir(prefix = "class-index-cap-")
        try {
            val jarFile = File(root, "many.jar")
            JarOutputStream(jarFile.outputStream()).use { jar ->
                repeat(10) { n ->
                    jar.putNextEntry(JarEntry("sample/Type$n.class"))
                    jar.write(byteArrayOf(1))
                    jar.closeEntry()
                }
            }
            val index = ClassIndex()
            assertTrue(index.addJar(jarFile, maxEntries = 3) <= 3)
            assertTrue(index.size <= 3)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun `finds the Minecraft jar in the Fabric Loom cache and the Fabric API`() {
        val root = java.nio.file.Files.createTempDirectory("class-index-loom").toFile()
        try {
            fun jar(path: String, vararg classes: String) {
                val f = File(root, path); f.parentFile.mkdirs()
                JarOutputStream(f.outputStream()).use { j -> classes.forEach { j.putNextEntry(JarEntry(it)); j.write(1); j.closeEntry() } }
            }
            jar("home/caches/fabric-loom/1.21/minecraftMaven/net/minecraft/minecraft-merged/26.1/m.jar",
                "net/minecraft/world/entity/player/Player.class", "net/minecraft/core/BlockPos.class")
            jar("home/caches/modules-2/files-2.1/net.fabricmc.fabric-api/fabric-api-base/1.0/fabric-api-base.jar",
                "net/fabricmc/fabric/api/event/Event.class", "net/fabricmc/fabric/api/event/EventFactory.class")
            val index = ClassIndexBuilder.build(emptySequence(), listOf(File(root, "home/caches/fabric-loom"), File(root, "home/caches/modules-2/files-2.1")))
            assertTrue(index.packagesOf("Player").contains("net.minecraft.world.entity.player"))
            assertTrue(index.packagesOf("BlockPos").contains("net.minecraft.core"))
            assertTrue(index.packagesOf("Event").contains("net.fabricmc.fabric.api.event"))
            assertTrue(index.packagesOf("EventFactory").isNotEmpty())
        } finally { root.deleteRecursively() }
    }

    @Test fun `names without any import are reported as unresolved`() {
        val idx = ClassIndex(); idx.add("net.minecraft.core", "BlockPos")
        val f = ImportFormatter(idx, emptyMap(), emptyList())
        f.currentFile = "A.java"
        val out = f.format("package a;\nclass A { BlockPos p; MysteryThing m; }\n")
        assertTrue(out.contains("import net.minecraft.core.BlockPos;"))
        assertTrue(f.unresolved.keys == setOf("MysteryThing"))
    }
}
