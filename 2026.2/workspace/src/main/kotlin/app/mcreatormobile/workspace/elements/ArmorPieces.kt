package app.mcreatormobile.workspace.elements

/** The separate items an `armor` element registers (`<name>_helmet` ...), so recipes and tags can name them. */
object ArmorPieces {
    private val PIECES = listOf("enableHelmet" to "helmet", "enableBody" to "chestplate", "enableLeggings" to "leggings", "enableBoots" to "boots")

    fun of(e: ModElement): List<String> =
        if (e.typeId != "armor") emptyList() else PIECES.filter { (flag, _) -> (e.values[flag] ?: "true") != "false" }.map { (_, p) -> "${e.name}_$p" }

    /** Every name an element of the mod can be referred to by with `CUSTOM:`. */
    fun names(elements: List<ModElement>): Set<String> = elements.flatMap { listOf(it.name) + of(it) }.toSet()
}
