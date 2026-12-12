package app.mcreatormobile.workspace.procedures

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** One block of a visual procedure: its field values, value inputs (one block each) and statement inputs (a chain each). */
data class ProcBlock(
    val type: String,
    val fields: Map<String, String> = emptyMap(),
    val inputs: Map<String, ProcBlock> = emptyMap(),
    val statements: Map<String, List<ProcBlock>> = emptyMap(),
)

/** The stored form of a block script: `[{"type":..,"fields":{..},"inputs":{..},"statements":{"DO":[..]}}, ..]`. */
object ProcJson {
    const val MAX_BLOCKS = 3000
    const val MAX_DEPTH = 40

    fun parse(text: String): List<ProcBlock> {
        val root = try { Json.parseToJsonElement(text) } catch (e: Exception) { throw IllegalArgumentException("not valid JSON: ${e.message?.take(120)}") }
        val arr = when (root) {
            is JsonArray -> root
            is JsonObject -> root["blocks"] as? JsonArray ?: throw IllegalArgumentException("expected a list of blocks")
            else -> throw IllegalArgumentException("expected a list of blocks")
        }
        var count = 0
        fun block(e: JsonElement, depth: Int): ProcBlock {
            if (depth > MAX_DEPTH) throw IllegalArgumentException("blocks are nested deeper than $MAX_DEPTH levels")
            if (++count > MAX_BLOCKS) throw IllegalArgumentException("more than $MAX_BLOCKS blocks")
            val o = e as? JsonObject ?: throw IllegalArgumentException("a block must be an object")
            val type = (o["type"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() } ?: throw IllegalArgumentException("a block has no type")
            val fields = (o["fields"] as? JsonObject).orEmpty().mapValues { (_, v) -> (v as? JsonPrimitive)?.content ?: "" }
            val inputs = (o["inputs"] as? JsonObject).orEmpty().mapValues { (_, v) -> block(v, depth + 1) }
            val statements = (o["statements"] as? JsonObject).orEmpty().mapValues { (_, v) -> (v as? JsonArray).orEmpty().map { block(it, depth + 1) } }
            return ProcBlock(type, fields, inputs, statements)
        }
        return arr.map { block(it, 1) }
    }

    fun write(blocks: List<ProcBlock>): String {
        fun block(b: ProcBlock): JsonElement = buildJsonObject {
            put("type", b.type)
            if (b.fields.isNotEmpty()) put("fields", buildJsonObject { b.fields.forEach { (k, v) -> put(k, v) } })
            if (b.inputs.isNotEmpty()) put("inputs", buildJsonObject { b.inputs.forEach { (k, v) -> put(k, block(v)) } })
            if (b.statements.isNotEmpty()) put("statements", buildJsonObject { b.statements.forEach { (k, v) -> put(k, buildJsonArray { v.forEach { add(block(it)) } }) } })
        }
        return buildJsonArray { blocks.forEach { add(block(it)) } }.toString()
    }

    fun count(blocks: List<ProcBlock>): Int = blocks.sumOf { 1 + count(it.inputs.values.toList()) + it.statements.values.sumOf { s -> count(s) } }
}

/**
 * What a block looks like to the editor and the checker.
 * [inputs] maps a value input to the type it accepts (`*` = anything, `A/B` = either); [output] is the type a value block produces.
 */
data class BlockDef(
    val type: String, val value: Boolean, val output: String,
    val inputs: Map<String, String>, val statements: List<String>, val fields: List<String>, val category: String,
    val native: Boolean = false, val optional: Set<String> = emptySet(),
    /** the procedure dependency this block reads (`entity`, `world`, `x`..), if any */
    val needs: String? = null,
    /** fixed choices of a dropdown field */
    val options: Map<String, List<String>> = emptyMap(),
)

/** Blocks the editor offers: the ones MCreator's core defines (from the bundled index) plus those it builds into its editor. */
object ProcBlockDefs {
    val natives: Map<String, BlockDef> by lazy {
        val l = mutableListOf<BlockDef>()
        fun v(t: String, out: String, cat: String, inputs: Map<String, String> = emptyMap(), fields: List<String> = emptyList(), needs: String? = null, optional: Set<String> = emptySet(), options: Map<String, List<String>> = emptyMap()) =
            l.add(BlockDef(t, true, out, inputs, emptyList(), fields, cat, true, optional, needs, options))
        fun s(t: String, cat: String, inputs: Map<String, String> = emptyMap(), statements: List<String> = emptyList(), fields: List<String> = emptyList(), optional: Set<String> = emptySet(), options: Map<String, List<String>> = emptyMap()) =
            l.add(BlockDef(t, false, "-", inputs, statements, fields, cat, true, optional, null, options))
        v("math_number", "Number", "math", fields = listOf("NUM"))
        v("math_arithmetic", "Number", "math", mapOf("A" to "Number", "B" to "Number"), listOf("OP"), options = mapOf("OP" to listOf("ADD", "MINUS", "MULTIPLY", "DIVIDE", "POWER")))
        v("math_single", "Number", "math", mapOf("NUM" to "Number"), listOf("OP"), options = mapOf("OP" to listOf("ROOT", "ABS", "NEG", "LN", "LOG10", "EXP", "POW10", "ROUND", "FLOOR", "CEIL")))
        v("math_modulo", "Number", "math", mapOf("DIVIDEND" to "Number", "DIVISOR" to "Number"))
        v("logic_boolean", "Boolean", "logic", fields = listOf("BOOL"), options = mapOf("BOOL" to listOf("TRUE", "FALSE")))
        v("logic_negate", "Boolean", "logic", mapOf("BOOL" to "Boolean"))
        v("logic_operation", "Boolean", "logic", mapOf("A" to "Boolean", "B" to "Boolean"), listOf("OP"), options = mapOf("OP" to listOf("AND", "OR")))
        v("logic_compare", "Boolean", "logic", mapOf("A" to "Number/String/Boolean", "B" to "Number/String/Boolean"), listOf("OP"), options = mapOf("OP" to listOf("EQ", "NEQ", "LT", "LTE", "GT", "GTE")))
        v("text", "String", "text", fields = listOf("TEXT"))
        v("text_join", "String", "text", mapOf("ADD0" to "*", "ADD1" to "*", "ADD2" to "*", "ADD3" to "*"), optional = setOf("ADD2", "ADD3"))
        v("text_length", "Number", "text", mapOf("VALUE" to "String"))
        v("variables_get", "*", "variables", fields = listOf("VAR"))
        s("variables_set", "variables", mapOf("VAL" to "Number/String/Boolean"), fields = listOf("VAR"))
        v("global_variable_get", "*", "variables", fields = listOf("VAR"))
        s("global_variable_set", "variables", mapOf("VAL" to "*"), fields = listOf("VAR"))
        s("controls_if", "controls", mapOf("IF0" to "Boolean", "IF1" to "Boolean", "IF2" to "Boolean"), listOf("DO0", "DO1", "DO2", "ELSE"), optional = setOf("IF1", "IF2"))
        s("controls_whileUntil", "controls", mapOf("BOOL" to "Boolean"), listOf("DO"), listOf("MODE"), options = mapOf("MODE" to listOf("WHILE", "UNTIL")))
        s("controls_repeat_ext", "controls", mapOf("TIMES" to "Number"), listOf("DO"))
        s("controls_for", "controls", mapOf("FROM" to "Number", "TO" to "Number", "BY" to "Number"), listOf("DO"), listOf("VAR"))
        s("controls_flow_statements", "controls", fields = listOf("FLOW"), options = mapOf("FLOW" to listOf("BREAK", "CONTINUE")))
        s("return_value", "controls", mapOf("VALUE" to "Number/String/Boolean"))
        s("print_log", "controls", mapOf("VALUE" to "Number/String/Boolean"))
        v("coord_x", "Number", "dependencies", needs = "x"); v("coord_y", "Number", "dependencies", needs = "y"); v("coord_z", "Number", "dependencies", needs = "z")
        v("entity_from_deps", "Entity", "dependencies", needs = "entity"); v("sourceentity_from_deps", "Entity", "dependencies", needs = "sourceentity")
        v("world_from_deps", "World", "dependencies", needs = "world"); v("itemstack_from_deps", "MCItem", "dependencies", needs = "itemstack")
        v("direction_from_deps", "Direction", "dependencies", needs = "direction")
        v("mcitem_all", "MCItem", "items", fields = listOf("value")); v("mcitem_allblocks", "MCItemBlock", "items", fields = listOf("value"))
        s("call_procedure", "procedures", fields = listOf("PROC")); v("call_procedure_value", "*", "procedures", fields = listOf("PROC"))
        l.associateBy { it.type }
    }

    /** Blocks of MCreator's core library that a generator turns into code with a `procedures/<type>.java.ftl` template. */
    val library: Map<String, BlockDef> by lazy {
        val text = ProcBlockDefs::class.java.getResourceAsStream("/procedures/blocks.tsv")?.bufferedReader()?.readText().orEmpty()
        text.lineSequence().filter { it.isNotBlank() }.mapNotNull { line ->
            val p = line.split('\t')
            if (p.size < 7) return@mapNotNull null
            val ins = p[3].split(',').filter { it.isNotEmpty() }.associate { it.substringBefore(':') to it.substringAfter(':') }
            BlockDef(p[0], p[1] == "value", p[2], ins, p[4].split(',').filter { it.isNotEmpty() }, p[5].split(',').filter { it.isNotEmpty() }, p[6])
        }.associateBy { it.type }
    }

    val all: Map<String, BlockDef> by lazy { library + natives }
    fun get(type: String): BlockDef? = natives[type] ?: library[type]

    val categories: List<String> by lazy { all.values.map { it.category }.distinct().sorted() }

    /** A fresh block of [type] with sensible field values (the first choice of a dropdown, 0 for numbers) and nothing plugged in. */
    fun blank(type: String): ProcBlock {
        val d = get(type) ?: return ProcBlock(type)
        val fields = d.fields.associateWith { f ->
            d.options[f]?.firstOrNull() ?: when (f) { "NUM" -> "0"; "VAR" -> "i"; "value" -> if (type == "mcitem_allblocks") "Blocks.STONE" else "Items.DIAMOND"; else -> "" }
        }
        return ProcBlock(type, fields, emptyMap(), d.statements.associateWith { emptyList() })
    }

    /** Blocks that can be plugged into an input accepting [check]. */
    fun valueBlocksFor(check: String): List<BlockDef> = all.values.filter { it.value && ProcTypes.compatible(it.output, check) }.sortedWith(compareBy({ it.category }, { it.type }))
    fun statementBlocks(): List<BlockDef> = all.values.filter { !it.value }.sortedWith(compareBy({ it.category }, { it.type }))

    /** `Items.X`, `Blocks.X` or `CUSTOM:Name` */
    val ITEM_REF = Regex("(Items|Blocks)\\.[A-Z][A-Z0-9_]*|CUSTOM:[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)?")
}
