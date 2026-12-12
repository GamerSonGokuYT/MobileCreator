package app.mcreatormobile.workspace.procedures

import app.mcreatormobile.workspace.codegen.ftl.JavaConventions
import app.mcreatormobile.workspace.codegen.ftl.TemplateEngine

/**
 * Turns a checked block script into the Java body of a procedure. Library blocks are written by the generator's own
 * `procedures/<type>.java.ftl` templates (the same ones MCreator uses); the blocks MCreator builds into its editor
 * (numbers, text, logic, variables, loops, ...) are written here.
 */
class ProcedureComposer(private val engine: TemplateEngine?, private val base: Map<String, Any?>, private val ctx: ProcContext) {
    class Result(val code: String, val issues: List<ProcIssue>) {
        val ok get() = issues.none { it.error }
    }

    private class Fail(val where: String, msg: String) : Exception(msg)

    private var counter = 0

    fun compose(blocks: List<ProcBlock>): Result {
        val issues = ProcedureValidator.validate(blocks, ctx).toMutableList()
        if (issues.any { it.error }) return Result("", issues)
        counter = 0
        val code = try { chain(blocks, ProcScope(), "procedure") } catch (f: Fail) {
            issues += ProcIssue(true, f.where, f.message.orEmpty()); return Result("", issues)
        }
        // code that reaches for a dependency this procedure does not receive would not compile
        val bare = code.replace(Regex("\"([^\"\\\\]|\\\\.)*\""), "\"\"").replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
        for (dep in listOf("world", "entity", "sourceentity", "itemstack", "blockstate", "direction")) {
            if (dep !in ctx.dependencies && Regex("(?<![\\w.$])$dep(?![\\w])").containsMatchIn(bare))
                issues += ProcIssue(true, "procedure", "the generated code uses '$dep', but this procedure does not have the '$dep' dependency; add it to the dependencies")
        }
        return Result(if (issues.any { it.error }) "" else code, issues)
    }

    private fun chain(bs: List<ProcBlock>, scope: ProcScope, path: String): String =
        bs.mapIndexed { i, b -> statement(b, scope, ProcTypes.blockPos(path, i, b)) }.filter { it.isNotBlank() }.joinToString("\n")

    private fun ind(s: String) = s.lineSequence().joinToString("\n") { if (it.isBlank()) it else "\t$it" }
    private fun v(n: String) = "var_$n"
    private fun className(n: String) = n.split('_').joinToString("") { it.replaceFirstChar(Char::uppercaseChar) } + "Procedure"
    private fun num(b: ProcBlock?, d: String = "0") = b?.fields?.get("NUM")?.trim() ?: d

    private fun statement(b: ProcBlock, scope: ProcScope, p: String): String {
        fun e(k: String) = value(b.inputs.getValue(k), scope, "$p.$k")
        fun body(k: String) = ind(chain(b.statements[k].orEmpty(), ProcScope(scope), "$p.$k"))
        return when (b.type) {
            "variables_set" -> {
                val name = b.fields.getValue("VAR").trim(); val expr = e("VAL")
                val t = ProcTypes.typeOf(b.inputs.getValue("VAL"), scope, ctx) ?: throw Fail(p, "the type of the value is unknown")
                if (scope.find(name) == null) { scope.vars[name] = t; "${ProcTypes.javaType(t)} ${v(name)} = $expr;" } else "${v(name)} = $expr;"
            }
            "global_variable_set" -> globalCode(b.fields.getValue("VAR").trim(), true, e("VAL"), p)
            "controls_if" -> buildString {
                for (i in 0..2) {
                    if (i > 0 && !b.inputs.containsKey("IF$i")) continue
                    append(if (i == 0) "if (" else " else if ("); append(e("IF$i")); append(") {\n"); append(body("DO$i")); append("\n}")
                }
                if (b.statements.containsKey("ELSE")) { append(" else {\n"); append(body("ELSE")); append("\n}") }
            }
            "controls_whileUntil" -> "while (${if (b.fields["MODE"] == "UNTIL") "!(${e("BOOL")})" else e("BOOL")}) {\n${body("DO")}\n}"
            "controls_repeat_ext" -> { val n = ++counter; "for (int _repeat$n = 0; _repeat$n < ${toInt(e("TIMES"))}; _repeat$n++) {\n${body("DO")}\n}" }
            "controls_for" -> {
                val name = b.fields.getValue("VAR").trim(); val inner = ProcScope(scope); inner.vars[name] = "Number"
                val by = e("BY"); val to = e("TO")
                val bodyText = ind(chain(b.statements["DO"].orEmpty(), inner, "$p.DO"))
                "if ($by != 0) for (double ${v(name)} = ${e("FROM")}; $by > 0 ? ${v(name)} <= $to : ${v(name)} >= $to; ${v(name)} += $by) {\n$bodyText\n}"
            }
            "controls_flow_statements" -> if (b.fields["FLOW"] == "CONTINUE") "continue;" else "break;"
            "return_value" -> "return ${strip(e("VALUE"))};"
            "print_log" -> render("_print.java.ftl", mapOf("value" to e("VALUE")), p)
            "call_procedure" -> call(b, p) + ";"
            else -> library(b, scope, p)
        }
    }

    private fun call(b: ProcBlock, p: String): String {
        val n = b.fields.getValue("PROC"); val info = ctx.procedures.getValue(n)
        return "${className(n)}.execute(${info.deps.joinToString(", ")})"
    }

    private fun toInt(s: String): String = s.trim().let { t ->
        if (t.startsWith("/*@int*/")) t.removePrefix("/*@int*/") else if (Regex("[\\w.]+").matches(t)) "(int) $t" else "(int) (${strip(t)})"
    }
    private fun strip(s: String): String = s.trim().let { t ->
        if (t.startsWith("(") && t.endsWith(")")) {
            var depth = 0; var closesAtEnd = true
            for ((i, c) in t.withIndex()) { if (c == '(') depth++ else if (c == ')') { depth--; if (depth == 0 && i < t.length - 1) { closesAtEnd = false; break } } }
            if (closesAtEnd) t.substring(1, t.length - 1) else t
        } else t
    }

    private fun value(b: ProcBlock, scope: ProcScope, p: String): String {
        fun e(k: String) = value(b.inputs.getValue(k), scope, "$p.$k")
        fun t(k: String) = ProcTypes.typeOf(b.inputs.getValue(k), scope, ctx)
        return when (b.type) {
            "math_number" -> num(b).toDouble().let { d -> if (d == Math.rint(d) && Math.abs(d) < 2_000_000_000) "/*@int*/${d.toLong()}" else if (d == Math.rint(d)) "${d.toLong()}.0" else d.toString() }
            "text" -> "\"" + JavaConventions.escapeStringForJava(b.fields["TEXT"].orEmpty()) + "\""
            "logic_boolean" -> if (b.fields["BOOL"] == "FALSE") "false" else "true"
            "logic_negate" -> "(!${e("BOOL")})"
            "logic_operation" -> "(${e("A")} ${if (b.fields["OP"] == "OR") "||" else "&&"} ${e("B")})"
            "logic_compare" -> {
                val a = e("A"); val c = e("B"); val op = b.fields["OP"] ?: "EQ"
                if (t("A") == "String") (if (op == "NEQ") "(!java.util.Objects.equals($a, $c))" else "java.util.Objects.equals($a, $c)")
                else "($a ${mapOf("EQ" to "==", "NEQ" to "!=", "LT" to "<", "LTE" to "<=", "GT" to ">", "GTE" to ">=").getValue(op)} $c)"
            }
            "math_arithmetic" -> {
                val a = e("A"); val c = e("B")
                when (b.fields["OP"] ?: "ADD") {
                    "ADD" -> "($a + $c)"; "MINUS" -> "($a - $c)"; "MULTIPLY" -> "($a * $c)"
                    "DIVIDE" -> "((double) ($a) / ($c))"; else -> "Math.pow($a, $c)"
                }
            }
            "math_single" -> {
                val a = e("NUM")
                when (b.fields["OP"] ?: "ABS") {
                    "ROOT" -> "Math.sqrt($a)"; "ABS" -> "Math.abs($a)"; "NEG" -> "(-($a))"; "LN" -> "Math.log($a)"; "LOG10" -> "Math.log10($a)"
                    "EXP" -> "Math.exp($a)"; "POW10" -> "Math.pow(10, $a)"; "ROUND" -> "((double) Math.round($a))"; "FLOOR" -> "Math.floor($a)"; else -> "Math.ceil($a)"
                }
            }
            "math_modulo" -> "((double) (${e("DIVIDEND")}) % (${e("DIVISOR")}))"
            "text_join" -> "(\"\"" + listOf("ADD0", "ADD1", "ADD2", "ADD3").filter { b.inputs.containsKey(it) }.joinToString("") { " + ${e(it)}" } + ")"
            "text_length" -> "((double) (${e("VALUE")}).length())"
            "variables_get" -> v(b.fields.getValue("VAR").trim())
            "global_variable_get" -> globalCode(b.fields.getValue("VAR").trim(), false, "", p)
            "coord_x" -> "x"; "coord_y" -> "y"; "coord_z" -> "z"
            "entity_from_deps" -> "entity"; "sourceentity_from_deps" -> "sourceentity"; "world_from_deps" -> "world"
            "itemstack_from_deps" -> "/*@ItemStack*/itemstack"; "direction_from_deps" -> "direction"
            "mcitem_all", "mcitem_allblocks" -> b.fields.getValue("value").trim()
            "call_procedure_value" -> call(b, p)
            else -> library(b, scope, p)
        }
    }

    /** A block the generator has a template for. */
    private fun library(b: ProcBlock, scope: ProcScope, p: String): String {
        val d = ProcBlockDefs.get(b.type)!!
        val m = HashMap<String, Any?>()
        for (f in d.fields) m["field$$f"] = b.fields[f].orEmpty()
        for ((k, c) in b.inputs) { m["input$$k"] = value(c, scope, "$p.$k"); m["input_id$$k"] = c.type }
        for (k in d.statements) m["statement$$k"] = chain(b.statements[k].orEmpty(), ProcScope(scope), "$p.$k")
        return render("${b.type}.java.ftl", m, p)
    }

    /**
     * The generator's own code for reading or writing a global variable (`variables/<type>.yaml`). A snippet may wrap the statement
     * in `<@head>..</@head>` / `<@tail>..</@tail>` (the sync of the new value); those are put before and after.
     */
    private fun globalCode(name: String, write: Boolean, value: String, p: String): String {
        val g = ctx.globals[name] ?: throw Fail(p, "there is no global variable '$name'")
        val src = if (write) g.set else g.get
        val eng = engine ?: throw Fail(p, "no code generator is loaded, the variable '$name' cannot be written")
        val dotAll = RegexOption.DOT_MATCHES_ALL
        val head = Regex("<@head>(.*?)</@head>", dotAll).findAll(src).joinToString("\n") { it.groupValues[1] }
        val tail = Regex("<@tail>(.*?)</@tail>", dotAll).findAll(src).joinToString("\n") { it.groupValues[1] }
        val mid = src.replace(Regex("<@head>.*?</@head>", dotAll), "").replace(Regex("<@tail>.*?</@tail>", dotAll), "")
        val m = HashMap<String, Any?>(base); m["name"] = name; m["value"] = value; m["entity"] = "entity"; m["cbi"] = ++counter
        fun r(t: String) = if (t.isBlank()) "" else try { eng.renderSource("_variable.java.ftl", t, m).trim() } catch (e: Exception) {
            val why = generateSequence<Throwable>(e) { it.cause }.last().message.orEmpty().lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().take(200)
            throw Fail(p, "the generator's code for the variable '$name' failed: $why")
        }
        return listOf(r(head), r(mid), r(tail)).filter { it.isNotEmpty() }.joinToString("\n")
    }

    private fun render(template: String, vars: Map<String, Any?>, p: String): String {
        val eng = engine ?: throw Fail(p, "no code generator is loaded, '$template' cannot be written")
        val m = HashMap<String, Any?>(base); m.putAll(vars); m["cbi"] = ++counter
        return try { eng.render(template, m).trim() } catch (e: Exception) {
            val why = generateSequence<Throwable>(e) { it.cause }.last().message.orEmpty().lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().take(200)
            throw Fail(p, "the generator's template '$template' failed: $why")
        }
    }
}
