package app.mcreatormobile.workspace.codegen

/**
 * Checks that generated Java belongs to one mod loader. A Fabric project must not import Forge or NeoForge classes
 * (and the reverse); that mix compiles on no version and usually means a template from another loader was copied.
 */
object LoaderPurity {
    enum class Loader { FABRIC, FORGE, NEOFORGE }

    fun loaderOf(generatorId: String): Loader? {
        val g = generatorId.lowercase()
        return when {
            "neoforge" in g -> Loader.NEOFORGE
            "fabric" in g -> Loader.FABRIC
            "forge" in g -> Loader.FORGE
            else -> null
        }
    }

    private val importRe = Regex("(?m)^\\s*import\\s+(?:static\\s+)?(net\\.(?:minecraftforge|neoforged|fabricmc)\\.[\\w.]*)")
    private val qualifiedRe = Regex("\\b(net\\.(?:minecraftforge|neoforged|fabricmc)\\.[\\w.]+)")

    private fun foreign(loader: Loader, name: String): Boolean = when (loader) {
        Loader.FABRIC -> name.startsWith("net.minecraftforge.") || name.startsWith("net.neoforged.")
        Loader.NEOFORGE -> name.startsWith("net.fabricmc.")
        // legacy Forge projects (1.20.1) use MDG's legacyforge, which provides net.minecraftforge only
        Loader.FORGE -> name.startsWith("net.fabricmc.") || name.startsWith("net.neoforged.")
    }

    /** File -> the foreign loader classes it names. Empty when the code is clean. */
    fun violations(loader: Loader, javaFiles: Map<String, String>): Map<String, List<String>> {
        val out = LinkedHashMap<String, List<String>>()
        for ((file, text) in javaFiles) {
            val code = text.lineSequence().filterNot { it.trimStart().startsWith("//") || it.trimStart().startsWith("*") }.joinToString("\n")
            val names = (importRe.findAll(code).map { it.groupValues[1] } + qualifiedRe.findAll(code).map { it.groupValues[1] }).filter { foreign(loader, it) }.distinct().toList()
            if (names.isNotEmpty()) out[file] = names.take(5)
        }
        return out
    }
}
