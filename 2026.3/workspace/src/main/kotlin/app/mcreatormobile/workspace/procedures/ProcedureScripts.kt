package app.mcreatormobile.workspace.procedures

import app.mcreatormobile.workspace.codegen.ftl.MProcedure
import app.mcreatormobile.workspace.codegen.ftl.TemplateEngine

/** Connects the block scripts stored in procedure elements to the generator. */
object ProcedureScripts {
    /** The mod's global variables; set by the generator before the scripts are checked. */
    var globals: Map<String, GlobalVarInfo> = emptyMap()

    private fun contextFor(name: String, m: MProcedure, all: Map<String, MProcedure>, own: Set<String>, hasTemplate: (String) -> Boolean) =
        ProcContext(
            dependencies = m.dependencyNames.toSet(), returnType = m.returnType?.raw(),
            procedures = all.filterKeys { it != name }.mapValues { (_, p) -> ProcInfo(p.dependencyNames, p.returnType?.raw()) } + (name to ProcInfo(m.dependencyNames, m.returnType?.raw())),
            selfName = name, hasTemplate = hasTemplate, ownElements = own, globals = globals,
        )

    private fun summary(issues: List<ProcIssue>): String =
        issues.filter { it.error }.take(3).joinToString("; ") { "${it.where}: ${it.message}" } + (issues.count { it.error }.let { if (it > 3) " (+${it - 3} more)" else "" })

    /** Reads and checks every script; procedures whose script is broken get a [MProcedure.blockProblem]. */
    fun prepare(all: Map<String, MProcedure>, own: Set<String>, hasTemplate: (String) -> Boolean): Map<String, List<ProcBlock>> {
        val scripts = LinkedHashMap<String, List<ProcBlock>>()
        for ((n, m) in all) {
            if (!m.usesBlocks) continue
            try { scripts[n] = ProcJson.parse(m.blocksJson) } catch (e: IllegalArgumentException) { m.blockProblem = "the block script is damaged: ${e.message}" }
        }
        for (n in ProcedureValidator.cycles(scripts)) all[n]?.blockProblem = "procedures call each other in a circle (it would run forever)"
        for ((n, blocks) in scripts) {
            val m = all.getValue(n)
            if (m.blockProblem != null) continue
            val issues = ProcedureValidator.validate(blocks, contextFor(n, m, all, own, hasTemplate))
            if (issues.any { it.error }) m.blockProblem = summary(issues)
        }
        return scripts.filterKeys { all.getValue(it).blockProblem == null }
    }

    /** Writes the Java of every valid script; the code is kept on the procedure, problems and warnings are reported. */
    fun compose(
        all: Map<String, MProcedure>, scripts: Map<String, List<ProcBlock>>, base: Map<String, Any?>, engine: TemplateEngine,
        own: Set<String>, hasTemplate: (String) -> Boolean, skipped: MutableMap<String, String>, notes: MutableMap<String, String>,
    ) {
        for ((n, blocks) in scripts) {
            val m = all.getValue(n)
            val r = ProcedureComposer(engine, base, contextFor(n, m, all, own, hasTemplate)).compose(blocks)
            if (!r.ok) { m.blockProblem = summary(r.issues); skipped[n] = m.blockProblem!!; continue }
            m.generatedCode = r.code
            val warn = r.issues.filter { !it.error }
            if (warn.isNotEmpty()) notes[n] = warn.joinToString("; ") { "${it.where}: ${it.message}" }
        }
    }
}
