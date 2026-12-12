package app.mcreatormobile.workspace.procedures

import app.mcreatormobile.workspace.codegen.GenContext
import app.mcreatormobile.workspace.codegen.ftl.ClassIndex
import app.mcreatormobile.workspace.codegen.ftl.GeneratorPack
import app.mcreatormobile.workspace.codegen.ftl.TemplateGenerator
import app.mcreatormobile.workspace.elements.ElementCatalog
import app.mcreatormobile.workspace.elements.ModElement
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertTrue

/** Every library block, filled with the simplest blocks that fit its inputs, is written by the real generators; reports which ones are not. */
class ProcedureCoverageTest {
    private fun roots(): List<File>? = System.getenv("MCREATOR_SAMPLE_PLUGINS")?.let(::File)?.takeIf { it.isDirectory }?.listFiles { f -> f.isDirectory }?.sortedBy { it.name }

    private fun filler(check: String, depth: Int = 0): ProcBlock? {
        val t = check.split('/').first()
        return when (t) {
            "Number" -> ProcBlock("math_number", mapOf("NUM" to "1"))
            "Boolean" -> ProcBlock("logic_boolean", mapOf("BOOL" to "TRUE"))
            "String" -> ProcBlock("text", mapOf("TEXT" to "t"))
            "Entity" -> ProcBlock("entity_from_deps")
            "MCItem" -> ProcBlock("mcitem_all", mapOf("value" to "Items.DIAMOND"))
            "MCItemBlock" -> ProcBlock("mcitem_allblocks", mapOf("value" to "Blocks.STONE"))
            "Direction" -> ProcBlock("direction_from_deps")
            "*" -> ProcBlock("math_number", mapOf("NUM" to "1"))
            else -> if (depth > 2) null else ProcBlockDefs.library.values.filter { it.value && it.output.split('/').contains(t) }.sortedBy { it.inputs.size }.firstNotNullOfOrNull { d -> build(d, depth + 1) }
        }
    }

    private fun build(d: BlockDef, depth: Int = 0): ProcBlock? {
        val inputs = HashMap<String, ProcBlock>()
        for ((k, c) in d.inputs) inputs[k] = filler(c, depth) ?: return null
        return ProcBlock(d.type, d.fields.associateWith { "TRUE" }, inputs, d.statements.associateWith { emptyList() })
    }

    @Test fun libraryBlocksRender() {
        val rs = roots() ?: return
        val gen = "neoforge-1.21.1"; val own = rs.filter { File(File(it, gen), "generator.yaml").isFile }
        if (own.isEmpty()) return
        val blocks = ProcBlockDefs.library.values.filter { !it.value }.mapNotNull { d -> build(d)?.let { d.type to it } }
        val t = ElementCatalog.all.first { it.id == "procedure" }
        val deps = "x y z world entity sourceentity itemstack blockstate direction"
        val ok = ArrayList<String>(); val bad = LinkedHashMap<String, String>()
        for ((type, blk) in blocks) {
            val el = ModElement("p", "procedure", t.fields.associate { it.key to it.default } + mapOf("dependencies" to deps, "procedureBlocks" to ProcJson.write(listOf(blk))))
            val out = Files.createTempDirectory("cov").toFile()
            val r = TemplateGenerator(GeneratorPack(own + rs.filter { it !in own }, gen), GenContext("m", "M", "com.m", "a", "d", "1", "MIT", "1.21.1", "21.1.172"), ClassIndex()).generate(listOf(el), out)
            if (r.files.any { it.endsWith("PProcedure.java") }) ok += type else bad[type] = r.skipped["p"].orEmpty().take(160)
            out.deleteRecursively()
        }
        println("COVERAGE statement blocks rendered: ${ok.size}/${blocks.size}; value blocks: ${ProcBlockDefs.library.values.count { it.value }}")
        bad.entries.take(60).forEach { println("  FAIL ${it.key}: ${it.value}") }
        File(System.getenv("MCREATOR_PROC_REPORT") ?: "/dev/null").writeText("rendered ${ok.size}/${blocks.size}\n" + bad.entries.joinToString("\n") { "${it.key}: ${it.value}" })
        assertTrue(ok.size * 10 >= blocks.size * 7, "at least 70% of statement blocks render")
    }
}
