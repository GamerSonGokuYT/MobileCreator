package app.mcreatormobile.workspace

import app.mcreatormobile.workspace.elements.ModElement
import app.mcreatormobile.workspace.procedures.ProcContext
import app.mcreatormobile.workspace.procedures.ProcInfo
import app.mcreatormobile.workspace.procedures.ProcJson
import app.mcreatormobile.workspace.procedures.ProcedureValidator
import app.mcreatormobile.workspace.textures.TextureSlots

enum class Severity { ERROR, WARNING, INFO }

/** One finding of [ProjectChecker]; [element] is null for problems of the whole mod. */
data class ProjectIssue(val severity: Severity, val element: String?, val message: String) {
    override fun toString() = "${severity.name} ${element ?: "mod"}: $message"
}

/**
 * Looks through a whole workspace before the long build starts, so problems that would be found only after a 30 minute
 * download show up in seconds: elements the chosen generator cannot write, references to elements or procedures that do not exist,
 * block scripts with errors, textures that are still placeholders.
 */
object ProjectChecker {
    private val CUSTOM_REF = Regex("CUSTOM:([A-Za-z][A-Za-z0-9_]*)")

    fun check(
        elements: List<ModElement>,
        /** texture keys that have been drawn or imported; null when textures are not checked */
        drawnTextures: Set<String>? = null,
        /** element type -> why the chosen generator cannot write it */
        unsupported: Map<String, String> = emptyMap(),
        /** texture key -> (width, height) of the drawn or imported PNG; null when sizes are not checked */
        textureSizes: Map<String, Pair<Int, Int>>? = null,
    ): List<ProjectIssue> {
        val out = ArrayList<ProjectIssue>()
        if (elements.isEmpty()) { out += ProjectIssue(Severity.WARNING, null, "the mod has no elements; the build would produce an empty mod"); return out }
        val names = app.mcreatormobile.workspace.elements.ArmorPieces.names(elements)
        val soundNames = elements.filter { it.typeId == "sound" }.map { it.values["soundName"].orEmpty().trim().ifEmpty { it.name } }.toSet()
        val procedures = elements.filter { it.typeId == "procedure" }.associateBy { it.name }

        for (e in elements) {
            unsupported[e.typeId]?.let { out += ProjectIssue(Severity.ERROR, e.name, "'${e.typeId}' is not supported by this generator and will be left out: $it") }
            if (e.typeId != "procedure") {
                // the events group holds procedure names (onRightClicked, onTick, ...)
                val spec = app.mcreatormobile.workspace.elements.ElementTypes.find(e.typeId)
                spec?.fields?.filter { it.group == "events" && it.isVisible(e.values) }?.forEach { f ->
                    val ref = e.values[f.key].orEmpty().trim()
                    if (ref.isNotEmpty() && ref !in procedures) out += ProjectIssue(Severity.ERROR, e.name, "'${f.key}' calls the procedure '$ref', which does not exist")
                }
            }
            if (e.typeId != "code") for ((k, v) in e.values) {
                if (k == "procedureCode" || k == "procedureBlocks" || v.length > 4000) continue
                if (k.endsWith("Sound")) {
                    // CUSTOM:<sound name> points at a sound element (its sound name, which may contain dots), not at an item or block
                    val sound = v.trim().removePrefix("CUSTOM:")
                    if (v.trim().startsWith("CUSTOM:") && sound !in soundNames) out += ProjectIssue(Severity.ERROR, e.name, "'$k' uses the sound '$sound', but no sound element has that name")
                    continue
                }
                for (m in CUSTOM_REF.findAll(v)) if (m.groupValues[1] !in names) out += ProjectIssue(Severity.ERROR, e.name, "'$k' uses the element '${m.groupValues[1]}', which does not exist")
            }
        }

        // block scripts
        val scripts = HashMap<String, List<app.mcreatormobile.workspace.procedures.ProcBlock>>()
        for ((n, p) in procedures) {
            val text = p.values["procedureBlocks"].orEmpty()
            if (text.isBlank()) continue
            try { scripts[n] = ProcJson.parse(text) } catch (ex: IllegalArgumentException) { out += ProjectIssue(Severity.ERROR, n, "the block script is damaged: ${ex.message}") }
        }
        val infos = procedures.mapValues { (_, p) -> ProcInfo(p.values["dependencies"].orEmpty().split(Regex("\\s+")).filter { it.isNotBlank() }, p.values["returnType"]?.takeIf { it != "none" && it.isNotBlank() }) }
        for ((n, blocks) in scripts) {
            val info = infos.getValue(n)
            val ctx = ProcContext(info.deps.toSet(), info.returnType, infos - n + (n to info), n, { true }, names)
            ProcedureValidator.validate(blocks, ctx).forEach { out += ProjectIssue(if (it.error) Severity.ERROR else Severity.WARNING, n, "${it.where.substringAfterLast(" > ")}: ${it.message}") }
        }
        ProcedureValidator.cycles(scripts).forEach { out += ProjectIssue(Severity.ERROR, it, "procedures call each other in a circle") }

        if (drawnTextures != null) {
            val missing = elements.flatMap { TextureSlots.forElement(it) }.count { it.key !in drawnTextures }
            if (missing > 0) out += ProjectIssue(Severity.INFO, null, "$missing texture(s) are not drawn yet and will be flat-colour placeholders")
        }
        if (textureSizes != null) for (e in elements) for (slot in TextureSlots.forElement(e)) {
            val (w, h) = textureSizes[slot.key] ?: continue
            // 16x16 slots also take high resolution packs (any square multiple of 16); the other slots (armor, banner, boat...) are mapped by the game at a fixed layout
            val fine = if (slot.width == 16 && slot.height == 16) w == h && w % 16 == 0 else w * slot.height == h * slot.width && w % slot.width == 0
            if (!fine) out += ProjectIssue(Severity.WARNING, e.name, "texture '${slot.key}' is ${w}x$h but this slot is ${slot.width}x${slot.height}; the game may stretch or garble it")
        }
        return out
    }
}
