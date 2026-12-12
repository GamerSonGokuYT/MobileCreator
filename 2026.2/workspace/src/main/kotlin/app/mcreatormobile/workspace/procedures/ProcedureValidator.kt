package app.mcreatormobile.workspace.procedures

/** A problem found in a block script. [error]s stop generation of the procedure; warnings are only shown. */
data class ProcIssue(val error: Boolean, val where: String, val message: String) {
    override fun toString() = (if (error) "error" else "warning") + " at $where: $message"
}

class ProcInfo(val deps: List<String>, val returnType: String?)

/** What the checker knows about the procedure being checked and its surroundings. */
class ProcContext(
    /** dependencies this procedure receives (`x`, `entity`, ...) */
    val dependencies: Set<String>,
    /** `number`, `logic`, `string`, or null when it returns nothing */
    val returnType: String?,
    /** the other procedure elements, by name */
    val procedures: Map<String, ProcInfo> = emptyMap(),
    val selfName: String = "",
    /** does the selected generator have a template for this library block? */
    val hasTemplate: (String) -> Boolean = { true },
    /** names of the user's own items and blocks (for `CUSTOM:Name`) */
    val ownElements: Set<String>? = null,
    /** the mod's global variables (`variable` elements), by name */
    val globals: Map<String, GlobalVarInfo> = emptyMap(),
)

/** A global variable as a procedure sees it: its type and scope, and the generator's code snippets for reading and writing it. */
class GlobalVarInfo(val type: String, val scope: String, val get: String, val set: String) {
    /** the block type a value of this variable has, or null when blocks cannot handle that type */
    val blockType: String? get() = when (type) { "number" -> "Number"; "logic" -> "Boolean"; "string" -> "String"; "itemstack" -> "MCItem"; else -> null }
}

/** Variable scopes of a block script; shared by the checker and the code writer so both agree on declarations. */
class ProcScope(val parent: ProcScope? = null) {
    val vars = HashMap<String, String>()
    fun find(n: String): String? = vars[n] ?: parent?.find(n)
}

object ProcTypes {
    val JAVA_KEYWORDS = setOf("abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const", "continue", "default", "do", "double", "else", "enum", "extends", "final", "finally", "float", "for", "goto", "if", "implements", "import", "instanceof", "int", "interface", "long", "native", "new", "package", "private", "protected", "public", "return", "short", "static", "strictfp", "super", "switch", "synchronized", "this", "throw", "throws", "transient", "try", "void", "volatile", "while", "true", "false", "null", "var", "record", "yield")
    val VAR_NAME = Regex("[A-Za-z][A-Za-z0-9_]{0,40}")

    fun compatible(out: String, check: String): Boolean {
        if (check == "*" || out == "*") return true
        val allowed = check.split('/')
        return out in allowed || (out == "MCItemBlock" && "MCItem" in allowed)
    }

    fun ofReturn(t: String?) = when (t) { "number" -> "Number"; "logic" -> "Boolean"; "string" -> "String"; else -> null }
    fun javaType(t: String) = when (t) { "Number" -> "double"; "Boolean" -> "boolean"; else -> "String" }
    fun isLiteralTrue(b: ProcBlock) = b.type == "logic_boolean" && b.fields["BOOL"] != "FALSE"
    fun isLiteralFalse(b: ProcBlock) = b.type == "logic_boolean" && b.fields["BOOL"] == "FALSE"

    /** Type of a value block's result (`Number`, `Boolean`, `String`, ...), or null when it cannot be known. */
    fun typeOf(b: ProcBlock, scope: ProcScope, ctx: ProcContext): String? {
        val d = ProcBlockDefs.get(b.type) ?: return null
        return when (b.type) {
            "variables_get" -> scope.find(b.fields["VAR"].orEmpty())
            "global_variable_get" -> ctx.globals[b.fields["VAR"].orEmpty().trim()]?.blockType
            "call_procedure_value" -> ofReturn(ctx.procedures[b.fields["PROC"].orEmpty()]?.returnType)
            else -> d.output
        }
    }

    fun blockPos(path: String, i: Int, b: ProcBlock) = "$path > ${b.type}#${i + 1}"
}

/** Checks a block script before any code is written: missing inputs, wrong types, variables, loops, unsupported blocks. */
object ProcedureValidator {
    fun validate(blocks: List<ProcBlock>, ctx: ProcContext): List<ProcIssue> {
        val issues = ArrayList<ProcIssue>()
        if (blocks.isEmpty()) { issues += ProcIssue(false, "procedure", "the procedure has no blocks"); return issues }
        if (ProcJson.count(blocks) > ProcJson.MAX_BLOCKS) { issues += ProcIssue(true, "procedure", "more than ${ProcJson.MAX_BLOCKS} blocks"); return issues }
        Walker(ctx, issues).chain(blocks, ProcScope(), "procedure", 0)
        if (ctx.returnType != null) {
            if (ctx.returnType !in setOf("number", "logic", "string")) issues += ProcIssue(true, "procedure", "block procedures can return a number, a logic value or text; '${ctx.returnType}' needs the code mode")
            else if (!alwaysReturns(blocks)) issues += ProcIssue(true, "procedure", "this procedure returns a value but not every path ends with a 'return' block")
        }
        return issues
    }

    /** Procedures (by name) that call each other in a circle; calling yourself forever would crash the game. */
    fun cycles(scripts: Map<String, List<ProcBlock>>): Set<String> {
        fun calls(bs: List<ProcBlock>, out: MutableSet<String>) {
            for (b in bs) {
                if (b.type == "call_procedure" || b.type == "call_procedure_value") b.fields["PROC"]?.let { out += it }
                b.inputs.values.forEach { calls(listOf(it), out) }; b.statements.values.forEach { calls(it, out) }
            }
        }
        val graph = scripts.mapValues { (_, v) -> HashSet<String>().also { calls(v, it) } }
        val bad = LinkedHashSet<String>()
        for (start in graph.keys) {
            val seen = HashSet<String>(); val stack = ArrayDeque(graph[start].orEmpty())
            while (stack.isNotEmpty()) {
                val n = stack.removeLast()
                if (n == start) { bad += start; break }
                if (seen.add(n)) stack.addAll(graph[n].orEmpty())
            }
        }
        return bad
    }

    fun alwaysReturns(chain: List<ProcBlock>): Boolean {
        for (b in chain) {
            if (b.type == "return_value") return true
            if (b.type == "controls_if" && b.statements.containsKey("ELSE")) {
                val branches = listOf("DO0", "DO1", "DO2").filter { b.inputs.containsKey("IF" + it.last()) || it == "DO0" }.map { b.statements[it].orEmpty() } + listOf(b.statements["ELSE"].orEmpty())
                if (branches.all { alwaysReturns(it) }) return true
            }
        }
        return false
    }

    private class Walker(val ctx: ProcContext, val issues: MutableList<ProcIssue>) {
        fun err(w: String, m: String) { issues += ProcIssue(true, w, m) }
        fun warn(w: String, m: String) { issues += ProcIssue(false, w, m) }

        fun chain(bs: List<ProcBlock>, scope: ProcScope, path: String, loopDepth: Int) {
            var ended = false
            bs.forEachIndexed { i, b ->
                val p = ProcTypes.blockPos(path, i, b)
                if (ended) { err(p, "this block can never run, an earlier 'return', 'break' or 'continue' ends the sequence"); ended = false }
                statement(b, scope, p, loopDepth)
                if (b.type == "return_value" || b.type == "controls_flow_statements") ended = true
            }
        }

        fun known(b: ProcBlock, p: String): BlockDef? {
            val d = ProcBlockDefs.get(b.type)
            if (d == null) { err(p, "unknown block '${b.type}'"); return null }
            if (!d.native && !ctx.hasTemplate(b.type)) { err(p, "the selected generator has no code template for '${b.type}', so it cannot be generated"); return null }
            d.needs?.let { if (it !in ctx.dependencies) err(p, "'${b.type}' needs the '$it' dependency, which this procedure does not have") }
            for ((k, opts) in d.options) b.fields[k]?.let { if (it !in opts) err(p, "'$it' is not a choice of '$k' (${opts.joinToString()})") }
            if (!d.native) for (f in d.fields) if (b.fields[f].isNullOrBlank()) err(p, "field '$f' of '${b.type}' is not set")
            for (k in b.fields.keys) if (k !in d.fields) err(p, "'${b.type}' has no field '$k'")
            for (k in b.inputs.keys) if (k !in d.inputs) err(p, "'${b.type}' has no input '$k'")
            for (k in b.statements.keys) if (k !in d.statements) err(p, "'${b.type}' has no statement input '$k'")
            return d
        }

        fun statement(b: ProcBlock, scope: ProcScope, p: String, loops: Int) {
            val d = known(b, p) ?: return
            if (d.value) { err(p, "'${b.type}' produces a value; put it into an input, not in the sequence"); return }
            fun need(k: String, check: String = d.inputs[k] ?: "*"): String? {
                val c = b.inputs[k] ?: run { if (k !in d.optional) err(p, "input '$k' of '${b.type}' is empty"); return null }
                return value(c, scope, "$p.$k", check)
            }
            when (b.type) {
                "variables_set" -> {
                    val name = b.fields["VAR"].orEmpty().trim()
                    val t = need("VAL")
                    checkVarName(name, p)
                    if (t != null && name.isNotEmpty()) {
                        val old = scope.find(name)
                        if (old != null && old != t) err(p, "variable '$name' holds $old, but gets a $t here")
                        else if (old == null) scope.vars[name] = t
                    }
                }
                "global_variable_set" -> {
                    val name = b.fields["VAR"].orEmpty().trim()
                    val g = globalVar(name, p)
                    val t = need("VAL")
                    if (g != null && t != null && g.blockType != null && !ProcTypes.compatible(t, g.blockType!!)) err(p, "the variable '$name' holds ${g.blockType}, but gets a $t here")
                }
                "controls_if" -> {
                    for (i in 0..2) {
                        if (i > 0 && !b.inputs.containsKey("IF$i")) { if (b.statements.containsKey("DO$i")) err(p, "'DO$i' has no condition 'IF$i'"); continue }
                        need("IF$i"); chain(b.statements["DO$i"].orEmpty(), ProcScope(scope), "$p.DO$i", loops)
                    }
                    b.statements["ELSE"]?.let { chain(it, ProcScope(scope), "$p.ELSE", loops) }
                }
                "controls_whileUntil" -> {
                    need("BOOL")
                    val cond = b.inputs["BOOL"]; val body = b.statements["DO"].orEmpty()
                    val until = b.fields["MODE"] == "UNTIL"
                    if (cond != null && (if (until) ProcTypes.isLiteralFalse(cond) else ProcTypes.isLiteralTrue(cond)) && !hasBreak(body))
                        err(p, "this loop never ends: its condition is always ${if (until) "false" else "true"} and nothing in it uses 'break'")
                    else if (cond != null && !hasBreak(body) && vars(cond).isNotEmpty() && !changesAnyOf(body, vars(cond))) warn(p, "the loop condition uses variables that the loop body never changes, it may never end")
                    chain(body, ProcScope(scope), "$p.DO", loops + 1)
                }
                "controls_repeat_ext" -> {
                    need("TIMES")
                    b.inputs["TIMES"]?.takeIf { it.type == "math_number" }?.fields?.get("NUM")?.toDoubleOrNull()?.let {
                        if (it > 100000) warn(p, "repeating ${it.toLong()} times in one tick will freeze the game")
                        if (it < 0) err(p, "a negative repeat count")
                    }
                    chain(b.statements["DO"].orEmpty(), ProcScope(scope), "$p.DO", loops + 1)
                }
                "controls_for" -> {
                    need("FROM"); need("TO"); need("BY")
                    val name = b.fields["VAR"].orEmpty().trim(); checkVarName(name, p)
                    if (scope.find(name) != null) err(p, "loop variable '$name' is already used")
                    b.inputs["BY"]?.takeIf { it.type == "math_number" }?.fields?.get("NUM")?.toDoubleOrNull()?.let { if (it == 0.0) err(p, "the loop step is 0, so the loop never ends") }
                    val inner = ProcScope(scope); inner.vars[name] = "Number"
                    chain(b.statements["DO"].orEmpty(), inner, "$p.DO", loops + 1)
                }
                "controls_flow_statements" -> if (loops == 0) err(p, "'break' and 'continue' only work inside a loop")
                "return_value" -> {
                    val t = need("VALUE")
                    val want = ProcTypes.ofReturn(ctx.returnType)
                    if (ctx.returnType == null) err(p, "this procedure does not return a value; set its return type first")
                    else if (t != null && want != null && t != want) err(p, "this procedure returns $want but the block gives $t")
                }
                "print_log" -> need("VALUE")
                "call_procedure" -> call(b, p)
                else -> for (k in d.inputs.keys) need(k)
            }
            if (b.type !in setOf("controls_if", "controls_whileUntil", "controls_repeat_ext", "controls_for")) {
                for ((k, c) in b.statements) chain(c, ProcScope(scope), "$p.$k", loops)
            }
        }

        /** The global variable a block names, or null (and an error) when it does not exist or blocks cannot use its type. */
        fun globalVar(name: String, p: String): GlobalVarInfo? {
            val g = ctx.globals[name]
            if (g == null) err(p, "there is no global variable '$name' (create a variable element first)")
            else if (g.blockType == null) err(p, "'$name' is a ${g.type} variable, which blocks cannot read or write yet; use the code mode")
            else if (g.scope.startsWith("PLAYER") && "entity" !in ctx.dependencies) err(p, "the player variable '$name' needs the 'entity' dependency, which this procedure does not have")
            else if (!g.scope.startsWith("PLAYER") && g.scope != "GLOBAL_SESSION" && "world" !in ctx.dependencies) err(p, "the variable '$name' (${g.scope}) needs the 'world' dependency, which this procedure does not have")
            else return g
            return null
        }

        fun call(b: ProcBlock, p: String) {
            val n = b.fields["PROC"].orEmpty()
            val info = ctx.procedures[n]
            if (n.isBlank()) err(p, "choose the procedure to call")
            else if (info == null) err(p, "there is no procedure named '$n'")
            else {
                if (n == ctx.selfName) err(p, "a procedure that calls itself would never stop")
                val missing = info.deps.filter { it !in ctx.dependencies }
                if (missing.isNotEmpty()) err(p, "'$n' needs ${missing.joinToString()}, which this procedure does not have")
                if (b.type == "call_procedure_value" && info.returnType == null) err(p, "'$n' does not return a value")
                if (b.type == "call_procedure_value" && info.returnType !in setOf("number", "logic", "string")) err(p, "block scripts can only use number, logic and text results")
            }
        }

        /** Checks a value block against what its slot accepts; returns its type. */
        fun value(b: ProcBlock, scope: ProcScope, p: String, check: String): String? {
            val d = known(b, p) ?: return null
            if (!d.value) { err(p, "'${b.type}' is a statement; it cannot be used as a value"); return null }
            val inScope = ProcScope(scope)
            val types = HashMap<String, String?>()
            for ((k, want) in d.inputs) {
                val c = b.inputs[k]
                if (c == null) { if (k !in d.optional) err("$p.$k", "input '$k' of '${b.type}' is empty"); continue }
                types[k] = value(c, inScope, "$p.$k", want)
            }
            when (b.type) {
                "math_number" -> if (b.fields["NUM"]?.trim()?.toDoubleOrNull()?.let { it.isFinite() } != true) err(p, "'${b.fields["NUM"]}' is not a number")
                "logic_compare" -> {
                    val a = types["A"]; val c = types["B"]; val op = b.fields["OP"] ?: "EQ"
                    if (a != null && c != null && a != c) err(p, "cannot compare $a with $c")
                    else if (a != null && a != "Number" && op !in setOf("EQ", "NEQ")) err(p, "only numbers can be compared with <, >, <= or >=")
                }
                "math_arithmetic" -> if (b.fields["OP"] == "DIVIDE" && b.inputs["B"]?.let { it.type == "math_number" && it.fields["NUM"]?.toDoubleOrNull() == 0.0 } == true) warn(p, "dividing by 0")
                "variables_get" -> {
                    val n = b.fields["VAR"].orEmpty().trim()
                    if (scope.find(n) == null) err(p, "variable '$n' is read before it is set (or outside the block where it was set)")
                }
                "mcitem_all", "mcitem_allblocks" -> {
                    val v = b.fields["value"].orEmpty().trim()
                    if (!ProcBlockDefs.ITEM_REF.matches(v)) err(p, "'$v' is not Items.NAME, Blocks.NAME or CUSTOM:YourElement")
                    else if (v.startsWith("CUSTOM:") && ctx.ownElements != null && v.removePrefix("CUSTOM:").substringBefore('.') !in ctx.ownElements) err(p, "there is no element named '${v.removePrefix("CUSTOM:").substringBefore('.')}'")
                }
                "global_variable_get" -> globalVar(b.fields["VAR"].orEmpty().trim(), p)
                "call_procedure_value" -> call(b, p)
            }
            val out = ProcTypes.typeOf(b, scope, ctx)
            if (out != null && !ProcTypes.compatible(out, check)) err(p, "this slot wants ${check.replace("/", " or ")}, but '${b.type}' gives $out")
            return out
        }

        fun checkVarName(name: String, p: String) {
            if (!ProcTypes.VAR_NAME.matches(name)) err(p, "'$name' is not a valid variable name (letters, digits and _, starting with a letter)")
            else if (name in ProcTypes.JAVA_KEYWORDS) err(p, "'$name' is a Java keyword and cannot be a variable name")
        }

        fun hasBreak(bs: List<ProcBlock>): Boolean = bs.any { b ->
            (b.type == "controls_flow_statements" && b.fields["FLOW"] == "BREAK") || b.type == "return_value" ||
                (b.type == "controls_if" && b.statements.values.any { hasBreak(it) })
        }

        fun vars(b: ProcBlock): Set<String> = buildSet {
            if (b.type == "variables_get") b.fields["VAR"]?.let { add(it) }
            b.inputs.values.forEach { addAll(vars(it)) }
        }

        fun changesAnyOf(bs: List<ProcBlock>, names: Set<String>): Boolean = bs.any { b ->
            (b.type == "variables_set" && b.fields["VAR"] in names) || b.statements.values.any { changesAnyOf(it, names) }
        }
    }
}
