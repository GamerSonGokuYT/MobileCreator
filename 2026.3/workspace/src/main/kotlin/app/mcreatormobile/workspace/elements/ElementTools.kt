package app.mcreatormobile.workspace.elements

/** Workspace tools that work on the whole list of elements: find where an element is used, and rename one together with everything that points at it. */
object ElementTools {
    private fun token(name: String) = Regex("(?<![a-z0-9_])" + Regex.escape(name) + "(?![a-z0-9_])")

    /** One place that mentions an element: the element and the field. */
    data class Use(val element: String, val field: String)

    /** Every field of every other element whose value mentions [name] as a whole word (`CUSTOM:name`, a procedure name, a tag value ...). */
    fun findUses(elements: List<ModElement>, name: String): List<Use> {
        val re = token(name)
        return elements.filter { it.name != name }.flatMap { e -> e.values.filter { (_, v) -> re.containsMatchIn(v) }.keys.sorted().map { Use(e.name, it) } }
    }

    class RenamePlan(val renamed: ModElement, val updated: List<ModElement>, val textureMoves: Map<String, String>)

    /** Returns the plan to rename [old] to [new], or the reason it cannot be done. Nothing is written here. */
    fun planRename(elements: List<ModElement>, old: String, new: String, textureKeys: (ModElement) -> List<String>): Pair<RenamePlan?, String?> {
        if (!ElementStore.isValidName(new)) return null to "invalid name"
        val target = elements.firstOrNull { it.name == old } ?: return null to "no such element"
        if (old == new) return null to "same name"
        if (elements.any { it.name == new }) return null to "an element named '$new' exists"
        val re = token(old)
        val updated = elements.filter { it.name != old }.mapNotNull { e ->
            val nv = e.values.mapValues { (_, v) -> re.replace(v, new) }
            if (nv != e.values) e.copy(values = nv) else null
        }
        val moves = textureKeys(target).filter { it == old || it.startsWith(old + "_") }.associateWith { new + it.removePrefix(old) }
        return RenamePlan(target.copy(name = new), updated, moves) to null
    }

    /** A copy of [source] under [newName] (textures are not copied; the copy starts without its own). */
    fun duplicate(elements: List<ModElement>, source: String, newName: String): Pair<ModElement?, String?> {
        if (!ElementStore.isValidName(newName)) return null to "invalid name"
        if (elements.any { it.name == newName }) return null to "an element named '$newName' exists"
        val s = elements.firstOrNull { it.name == source } ?: return null to "no such element"
        return s.copy(name = newName) to null
    }
}
