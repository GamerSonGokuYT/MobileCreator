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
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ProcedureBlocksTest {
    private fun b(type: String, fields: Map<String, String> = emptyMap(), inputs: Map<String, ProcBlock> = emptyMap(), statements: Map<String, List<ProcBlock>> = emptyMap()) = ProcBlock(type, fields, inputs, statements)
    private fun num(n: Number) = b("math_number", mapOf("NUM" to n.toString()))
    private fun txt(s: String) = b("text", mapOf("TEXT" to s))
    private fun get(n: String) = b("variables_get", mapOf("VAR" to n))
    private fun set(n: String, v: ProcBlock) = b("variables_set", mapOf("VAR" to n), mapOf("VAL" to v))
    private val deps = setOf("x", "y", "z", "world", "entity")
    private fun ctx(ret: String? = null, d: Set<String> = deps, procs: Map<String, ProcInfo> = emptyMap(), self: String = "me") =
        ProcContext(d, ret, procs, self, hasTemplate = { ProcBlockDefs.library.containsKey(it) })
    private fun errors(bs: List<ProcBlock>, c: ProcContext = ctx()) = ProcedureValidator.validate(bs, c).filter { it.error }.map { it.message }

    @Test fun libraryIndexIsLoaded() {
        assertTrue(ProcBlockDefs.library.size >= 490, "library blocks: ${ProcBlockDefs.library.size}")
        val h = ProcBlockDefs.library.getValue("entity_set_health")
        assertEquals(mapOf("health" to "Number", "entity" to "Entity"), h.inputs)
        assertTrue(!h.value)
    }

    @Test fun editorHelpersOfferFittingBlocks() {
        assertEquals("ADD", ProcBlockDefs.blank("math_arithmetic").fields["OP"])
        assertEquals(listOf("DO"), ProcBlockDefs.blank("controls_repeat_ext").statements.keys.toList())
        assertTrue(ProcBlockDefs.valueBlocksFor("Number").any { it.type == "math_number" } && ProcBlockDefs.valueBlocksFor("Number").none { it.type == "text" })
        assertTrue(ProcBlockDefs.statementBlocks().any { it.type == "entity_set_health" } && ProcBlockDefs.statementBlocks().none { it.value })
    }

    @Test fun jsonRoundTrips() {
        val s = listOf(set("a", num(1)), b("controls_if", inputs = mapOf("IF0" to b("logic_boolean", mapOf("BOOL" to "TRUE"))), statements = mapOf("DO0" to listOf(b("print_log", inputs = mapOf("VALUE" to txt("hi")))))))
        assertEquals(s, ProcJson.parse(ProcJson.write(s)))
        assertTrue(runCatching { ProcJson.parse("{oops") }.isFailure)
        assertTrue(runCatching { ProcJson.parse("[{\"fields\":{}}]") }.isFailure)
    }

    @Test fun missingInputsAndWrongTypesAreErrors() {
        assertTrue(errors(listOf(b("entity_set_health", inputs = mapOf("health" to num(5))))).any { "entity" in it && "empty" in it })
        assertTrue(errors(listOf(b("entity_set_health", inputs = mapOf("health" to txt("x"), "entity" to b("entity_from_deps"))))).any { "Number" in it && "String" in it })
        assertTrue(errors(listOf(b("math_number", mapOf("NUM" to "1")))).any { "value" in it })
        assertTrue(errors(listOf(b("nonexistent_block"))).any { "unknown block" in it })
        assertTrue(errors(listOf(b("entity_set_health", inputs = mapOf("health" to num(5), "entity" to b("entity_from_deps")))), ctx(d = setOf("x"))).any { "entity" in it && "dependency" in it })
    }

    @Test fun variablesAreScoped() {
        assertTrue(errors(listOf(b("print_log", inputs = mapOf("VALUE" to get("nope"))))).any { "before it is set" in it })
        assertTrue(errors(listOf(set("a", num(1)), set("a", txt("t")))).any { "holds Number" in it })
        assertTrue(errors(listOf(set("class", num(1)))).any { "keyword" in it })
        val ifBlock = b("controls_if", inputs = mapOf("IF0" to b("logic_boolean", mapOf("BOOL" to "TRUE"))), statements = mapOf("DO0" to listOf(set("inner", num(1)))))
        assertTrue(errors(listOf(ifBlock, b("print_log", inputs = mapOf("VALUE" to get("inner"))))).any { "inner" in it })
        assertEquals(emptyList(), errors(listOf(set("a", num(1)), set("a", b("math_arithmetic", mapOf("OP" to "ADD"), mapOf("A" to get("a"), "B" to num(2)))))))
    }

    @Test fun loopsAreChecked() {
        val forever = b("controls_whileUntil", mapOf("MODE" to "WHILE"), mapOf("BOOL" to b("logic_boolean", mapOf("BOOL" to "TRUE"))), mapOf("DO" to listOf(b("print_log", inputs = mapOf("VALUE" to txt("x"))))))
        assertTrue(errors(listOf(forever)).any { "never ends" in it })
        val withBreak = forever.copy(statements = mapOf("DO" to listOf(b("controls_flow_statements", mapOf("FLOW" to "BREAK")))))
        assertEquals(emptyList(), errors(listOf(withBreak)))
        assertTrue(errors(listOf(b("controls_flow_statements", mapOf("FLOW" to "BREAK")))).any { "inside a loop" in it })
        val zeroStep = b("controls_for", mapOf("VAR" to "i"), mapOf("FROM" to num(0), "TO" to num(5), "BY" to num(0)))
        assertTrue(errors(listOf(zeroStep)).any { "step is 0" in it })
        assertTrue(errors(listOf(b("controls_repeat_ext", inputs = mapOf("TIMES" to num(-1))))).any { "negative" in it })
        assertTrue(ProcedureValidator.validate(listOf(b("controls_repeat_ext", inputs = mapOf("TIMES" to num(500000)))), ctx()).any { !it.error && "freeze" in it.message })
    }

    @Test fun returnsAndCallsAreChecked() {
        assertTrue(errors(listOf(b("print_log", inputs = mapOf("VALUE" to num(1)))), ctx("number")).any { "not every path" in it })
        assertEquals(emptyList(), errors(listOf(b("return_value", inputs = mapOf("VALUE" to num(1)))), ctx("number")))
        assertTrue(errors(listOf(b("return_value", inputs = mapOf("VALUE" to txt("a")))), ctx("number")).any { "returns Number" in it })
        assertTrue(errors(listOf(b("return_value", inputs = mapOf("VALUE" to num(1)))), ctx(null)).any { "does not return" in it })
        assertTrue(errors(listOf(b("return_value", inputs = mapOf("VALUE" to num(1))), b("print_log", inputs = mapOf("VALUE" to num(1)))), ctx("number")).any { "never run" in it })
        val procs = mapOf("other" to ProcInfo(listOf("world"), null))
        assertTrue(errors(listOf(b("call_procedure", mapOf("PROC" to "nothing"))), ctx(procs = procs)).any { "no procedure named" in it })
        assertEquals(emptyList(), errors(listOf(b("call_procedure", mapOf("PROC" to "other"))), ctx(procs = procs)))
        assertTrue(errors(listOf(b("call_procedure", mapOf("PROC" to "other"))), ctx(d = setOf("x"), procs = procs)).any { "needs world" in it })
        assertTrue(errors(listOf(b("call_procedure", mapOf("PROC" to "me"))), ctx(procs = procs + ("me" to ProcInfo(emptyList(), null)))).any { "itself" in it })
        assertEquals(setOf("a", "b"), ProcedureValidator.cycles(mapOf("a" to listOf(b("call_procedure", mapOf("PROC" to "b"))), "b" to listOf(b("call_procedure", mapOf("PROC" to "a"))), "c" to emptyList())))
    }

    @Test fun itemReferencesAreChecked() {
        val bad = b("entity_add_item", inputs = mapOf("item" to b("mcitem_all", mapOf("value" to "diamond sword")), "amount" to num(1), "entity" to b("entity_from_deps")))
        assertTrue(errors(listOf(bad)).any { "Items.NAME" in it })
        val ok = bad.copy(inputs = bad.inputs + ("item" to b("mcitem_all", mapOf("value" to "Items.DIAMOND"))))
        assertEquals(emptyList(), errors(listOf(ok)))
    }

    private fun roots(): List<File>? = System.getenv("MCREATOR_SAMPLE_PLUGINS")?.let(::File)?.takeIf { it.isDirectory }?.listFiles { f -> f.isDirectory }?.sortedBy { it.name }
    private val gctx = GenContext("ruby_mod", "Ruby Mod", "com.example.ruby", "Me", "Rubies", "1.0.0", "MIT", "1.21.1", "21.1.172")
    private fun el(name: String, type: String, vararg v: Pair<String, String>): ModElement {
        val t = ElementCatalog.all.first { it.id == type }
        return ModElement(name, type, t.fields.associate { it.key to it.default } + v)
    }

    @Test fun blocksBecomeJavaWithTheGeneratorsTemplates() {
        val rs = roots() ?: return
        val script = listOf(
            set("amount", b("math_arithmetic", mapOf("OP" to "MULTIPLY"), mapOf("A" to num(2), "B" to num(3.5)))),
            b("controls_if", inputs = mapOf("IF0" to b("logic_compare", mapOf("OP" to "GT"), mapOf("A" to get("amount"), "B" to num(5)))),
                statements = mapOf("DO0" to listOf(b("entity_set_health", inputs = mapOf("health" to get("amount"), "entity" to b("entity_from_deps")))))),
            b("controls_repeat_ext", inputs = mapOf("TIMES" to num(3)), statements = mapOf("DO" to listOf(b("print_log", inputs = mapOf("VALUE" to txt("tick \"q\"")))))),
            b("block_add", inputs = mapOf("block" to b("mcitem_allblocks", mapOf("value" to "Blocks.STONE")), "x" to b("coord_x"), "y" to b("coord_y"), "z" to b("coord_z"))),
        )
        val elements = listOf(
            el("heal", "procedure", "dependencies" to "x y z world entity", "procedureBlocks" to ProcJson.write(script)),
            el("calc", "procedure", "returnType" to "number", "dependencies" to "x", "procedureBlocks" to ProcJson.write(listOf(b("return_value", inputs = mapOf("VALUE" to b("math_arithmetic", mapOf("OP" to "DIVIDE"), mapOf("A" to b("coord_x"), "B" to num(2)))))))),
            el("broken", "procedure", "dependencies" to "x", "procedureBlocks" to ProcJson.write(listOf(b("entity_set_health", inputs = mapOf("health" to num(1)))))),
        )
        for ((gen, mc) in listOf("neoforge-1.21.1" to "1.21.1", "forge-1.20.1" to "1.20.1", "neoforge-26.1.2" to "26.1.2", "neoforge-26.3" to "26.3", "fabric-26.1.2" to "26.1.2")) {
            val own = rs.filter { File(File(it, gen), "generator.yaml").isFile }
            if (own.isEmpty()) continue
            val out = Files.createTempDirectory("proc").toFile()
            val r = TemplateGenerator(GeneratorPack(own + rs.filter { it !in own }, gen), gctx.copy(minecraftVersion = mc), ClassIndex()).generate(elements, out)
            val heal = File(out, r.files.first { it.endsWith("HealProcedure.java") }).readText()
            assertTrue("double var_amount = (/*@int*/2 * 3.5);" in heal, "$gen: $heal")
            assertTrue("if ((var_amount > /*@int*/5))" in heal && "setHealth" in heal, "$gen: $heal")
            assertTrue("for (int _repeat" in heal && "tick \\\"q\\\"" in heal, "$gen: $heal")
            assertTrue("setBlock" in heal && "BlockPos.containing(x,y,z)" in heal.replace("/*@int*/", ""), "$gen: $heal")
            val calc = File(out, r.files.first { it.endsWith("CalcProcedure.java") }).readText()
            assertTrue("return" in calc && "(double) (x) / (" in calc, "$gen: $calc")
            assertTrue("broken" in r.skipped && "entity" in r.skipped.getValue("broken"), "$gen: ${r.skipped}")
            assertTrue(r.files.none { it.endsWith("BrokenProcedure.java") }, "$gen: broken procedure must not be generated")
        }
    }

    private fun gset(n: String, v: ProcBlock) = b("global_variable_set", mapOf("VAR" to n), mapOf("VAL" to v))
    private fun gget(n: String) = b("global_variable_get", mapOf("VAR" to n))

    @Test fun globalVariablesCanBeReadAndWrittenWithBlocks() {
        val rs = roots() ?: return
        val elements = listOf(
            el("coins", "variable", "variableType" to "number", "variableScope" to "PLAYER_PERSISTENT"),
            el("night", "variable", "variableType" to "logic", "variableScope" to "GLOBAL_WORLD"),
            el("calls", "variable", "variableType" to "number", "variableScope" to "GLOBAL_SESSION"),
            el("held", "variable", "variableType" to "itemstack", "variableScope" to "GLOBAL_SESSION"),
            el("where", "variable", "variableType" to "vector", "variableScope" to "GLOBAL_SESSION"),
            el("pay", "procedure", "dependencies" to "x y z world entity", "procedureBlocks" to ProcJson.write(listOf(
                gset("coins", b("math_arithmetic", mapOf("OP" to "ADD"), mapOf("A" to gget("coins"), "B" to num(1)))),
                gset("night", b("logic_boolean", mapOf("BOOL" to "TRUE"))),
                gset("calls", num(4)),
                gset("held", b("mcitem_all", mapOf("value" to "Items.APPLE"))),
            ))),
            el("noentity", "procedure", "dependencies" to "x", "procedureBlocks" to ProcJson.write(listOf(gset("coins", num(1))))),
            el("novector", "procedure", "dependencies" to "x y z world entity", "procedureBlocks" to ProcJson.write(listOf(gset("where", num(1))))),
            el("ghost", "procedure", "dependencies" to "x y z world entity", "procedureBlocks" to ProcJson.write(listOf(gset("nothing", num(1))))),
        )
        var checked = 0
        for ((gen, mc) in listOf("neoforge-1.21.1" to "1.21.1", "neoforge-26.3" to "26.3")) {
            val own = rs.filter { File(File(it, gen), "generator.yaml").isFile }
            if (own.isEmpty()) continue
            val out = Files.createTempDirectory("procv").toFile()
            val r = TemplateGenerator(GeneratorPack(own + rs.filter { it !in own }, gen), gctx.copy(minecraftVersion = mc), ClassIndex()).generate(elements, out)
            val pay = File(out, r.files.first { it.endsWith("PayProcedure.java") }).readText()
            assertTrue("PlayerVariables" in pay && "coins" in pay && "markSyncDirty" in pay, "$gen: $pay")
            assertTrue("WorldVariables.get(world).night = true" in pay.replace("/*@boolean*/", ""), "$gen: $pay")
            assertTrue("calls = " in pay && "ItemStack" in pay || "Items.APPLE" in pay, "$gen: $pay")
            assertTrue("noentity" in r.skipped && "entity" in r.skipped.getValue("noentity"), "$gen: ${r.skipped}")
            assertTrue("novector" in r.skipped && "vector" in r.skipped.getValue("novector"), "$gen: ${r.skipped}")
            assertTrue("ghost" in r.skipped && "nothing" in r.skipped.getValue("ghost"), "$gen: ${r.skipped}")
            val vars = File(out, r.files.first { it.endsWith("Variables.java") }).readText()
            assertTrue("public static ItemStack held" in vars && "public static Vec3 where" in vars, "$gen: $vars")
            checked++
        }
        assertTrue(checked > 0)
    }
}
