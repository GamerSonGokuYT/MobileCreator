package app.mcreatormobile.workspace.elements

/**
 * Some element options exist only in some generators' templates (checked by searching the bundled generator files for the
 * property name). When the workspace uses a built-in generator that does not read an option, the editor says so instead of
 * letting the setting silently do nothing. Generators that are not listed here (plugins added by the user) are never flagged.
 */
object FieldSupport {
    private val KNOWN = setOf("neoforge-26.3", "neoforge-1.21.1")
    private val USED_BY: Map<String, Set<String>> = mapOf(
        "hideTitle" to setOf("neoforge-26.3", "neoforge-1.21.1"),
        "forceRedstoneConductor" to setOf("neoforge-26.3", "neoforge-1.21.1"),
        "translucentLayers" to setOf("neoforge-26.3", "neoforge-1.21.1"),
        "lootTableToModify" to setOf("neoforge-26.3", "neoforge-1.21.1"),
        "multipartModel" to setOf("neoforge-26.3", "neoforge-1.21.1"),
        "dryFoliageColor" to setOf("neoforge-26.3"),
        "blockShape" to setOf("neoforge-26.3", "neoforge-1.21.1"),
        "blockStateShapes" to setOf("neoforge-26.3", "neoforge-1.21.1"),
        "spawnEggBaseColor" to setOf("neoforge-1.21.1"),
        "spawnEggDotColor" to setOf("neoforge-1.21.1"),
    )

    /** True when [generatorId] is a built-in generator whose templates never read [fieldKey]. */
    fun isUnused(generatorId: String?, fieldKey: String): Boolean {
        val used = USED_BY[fieldKey] ?: return false
        return generatorId != null && generatorId in KNOWN && generatorId !in used
    }
}
