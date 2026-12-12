package app.mcreatormobile.workspace.codegen.ftl


/** Every item and block of Minecraft the generator knows (`minecraft:` registry names, sorted), for the recipe item picker. */
object VanillaItems {
    fun names(m: Mappings): List<String> =
        m.keys("blocksitems").mapNotNull { key ->
            val forms = runCatching { m.map(key, "blocksitems", 1) }.getOrNull().orEmpty()
            val id = when {
                forms.startsWith("#") -> null
                forms.isNotBlank() -> forms.substringAfter(':')
                else -> key.substringAfter('.').lowercase()
            }
            id?.takeIf { it.isNotBlank() && it.all { c -> c.isLetterOrDigit() || c == '_' || c == '/' || c == '.' } }
        }.distinct().sorted()

    fun of(pack: GeneratorPack): List<String> = runCatching { names(Mappings.load(pack.mappingDirs)) }.getOrDefault(emptyList())
}
