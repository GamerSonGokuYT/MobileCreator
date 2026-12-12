package app.mcreatormobile.workspace.codegen

import app.mcreatormobile.workspace.codegen.ftl.ClassIndex
import app.mcreatormobile.workspace.codegen.ftl.GeneratorPack
import app.mcreatormobile.workspace.codegen.ftl.TemplateEngine
import app.mcreatormobile.workspace.codegen.ftl.TemplateGenerator
import app.mcreatormobile.workspace.elements.ElementCatalog
import app.mcreatormobile.workspace.elements.ModElement
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GenSyncTest {
    @Test fun syncWritesOnlyWhatChanged() {
        val stage = Files.createTempDirectory("stage").toFile(); val project = Files.createTempDirectory("proj").toFile()
        File(stage, "src/main/java/A.java").apply { parentFile.mkdirs(); writeText("class A {}") }
        File(stage, "src/main/java/B.java").writeText("class B {}")
        assertEquals(SyncStats(2, 0, 0), GenSync.apply(stage, project))
        val a = File(project, "src/main/java/A.java"); a.setLastModified(1_000_000L)
        File(project, "build.gradle").writeText("keep me")
        File(project, "src/main/java/Old.java").writeText("stale")
        File(stage, "src/main/java/B.java").writeText("class B { int x; }")
        val s = GenSync.apply(stage, project)
        assertEquals(SyncStats(1, 1, 1), s)
        assertEquals(1_000_000L, a.lastModified(), "an unchanged file keeps its time")
        assertEquals("class B { int x; }", File(project, "src/main/java/B.java").readText())
        assertFalse(File(project, "src/main/java/Old.java").exists())
        assertEquals("keep me", File(project, "build.gradle").readText())
    }

    @Test fun enginesAreSharedPerTemplateFolders() {
        val d = Files.createTempDirectory("tpl").toFile()
        assertTrue(TemplateEngine.shared(listOf(d)) === TemplateEngine.shared(listOf(File(d.path))))
    }

    @Test fun secondGenerationChangesNothing() {
        val rs = System.getenv("MCREATOR_SAMPLE_PLUGINS")?.let(::File)?.takeIf { it.isDirectory }?.listFiles { f -> f.isDirectory }?.sortedBy { it.name } ?: return
        val gen = "neoforge-1.21.1"; val own = rs.filter { File(File(it, gen), "generator.yaml").isFile }
        if (own.isEmpty()) return
        fun el(name: String, type: String, vararg v: Pair<String, String>): ModElement { val t = ElementCatalog.all.first { it.id == type }; return ModElement(name, type, t.fields.associate { it.key to it.default } + v) }
        val ctx = GenContext("ruby_mod", "Ruby Mod", "com.example.ruby", "Me", "Rubies", "1.0.0", "MIT", "1.21.1", "21.1.172")
        val pack = GeneratorPack(own + rs.filter { it !in own }, gen)
        val els = listOf(el("ruby", "item"), el("ruby_block", "block"))
        val out = Files.createTempDirectory("gen").toFile()
        val first = TemplateGenerator(pack, ctx, ClassIndex()).generate(els, out).sync!!
        assertTrue(first.written > 5 && first.unchanged == 0, first.toString())
        val file = out.walkTopDown().first { it.name == "RubyItem.java" || it.name.endsWith("Items.java") }
        file.setLastModified(5_000_000L)
        val second = TemplateGenerator(pack, ctx, ClassIndex()).generate(els, out).sync!!
        assertEquals(0, second.written, second.toString()); assertEquals(first.written, second.unchanged); assertEquals(0, second.deleted)
        assertEquals(5_000_000L, file.lastModified())
        val third = TemplateGenerator(pack, ctx, ClassIndex()).generate(els + el("gem", "item"), out).sync!!
        assertTrue(third.written in 1..first.written && third.unchanged > 0, third.toString())
        assertFalse(File(out, ".mcm-stage").exists())
    }
}
