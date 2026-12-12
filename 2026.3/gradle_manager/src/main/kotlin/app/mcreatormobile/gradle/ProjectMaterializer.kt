package app.mcreatormobile.gradle

import java.io.File

class UnresolvedPlaceholderException(val file: String, val placeholders: List<String>) :
    Exception("Unresolved generator placeholders in $file: ${placeholders.joinToString()}")

/**
 * Copies a generator's `workspacebase` folder into a build project directory and fills the few
 * `${...}` placeholders those files really use (checked against the Forge, Fabric and NeoForge sample
 * generators: `modid`, `generator.getGeneratorMinecraftVersion()`, `generator.getGeneratorBuildFileVersion()`).
 *
 * Gradle wrapper scripts/jars are not copied: builds run on the app's own verified Gradle distribution.
 * `${...}` expressions that are not generator/settings placeholders are left alone (they are Groovy).
 */
object ProjectMaterializer {
    private val substituted = setOf("gradle", "properties", "json", "toml", "mcmeta")
    private val skipped = setOf("gradlew", "gradlew.bat", "gradle/wrapper/gradle-wrapper.jar", "gradle/wrapper/gradle-wrapper.properties")
    private val placeholder = Regex("\\$\\{([^\\}]+)\\}")

    fun materialize(baseDir: File, projectDir: File, vars: Map<String, String>) {
        require(baseDir.isDirectory) { "workspacebase not found: $baseDir" }
        projectDir.mkdirs()
        val base = baseDir.canonicalFile
        base.walkTopDown().filter { it.isFile }.forEach { f ->
            val rel = f.relativeTo(base).invariantSeparatorsPath
            if (rel in skipped) return@forEach
            val canon = f.canonicalFile
            require(canon.path.startsWith(base.path + File.separator)) { "Path escapes workspacebase: $rel" }
            val out = File(projectDir, rel)
            out.parentFile.mkdirs()
            if (f.extension in substituted) out.writeText(substitute(rel, f.readText(), vars)) else f.copyTo(out, overwrite = true)
        }
    }

    fun substitute(file: String, text: String, vars: Map<String, String>): String {
        val missing = LinkedHashSet<String>()
        val result = placeholder.replace(text) { m ->
            val name = m.groupValues[1].trim()
            val v = vars[name]
            when {
                v != null -> v
                name.startsWith("generator.") || name.startsWith("settings.") -> { missing += name; m.value }
                else -> m.value
            }
        }
        if (missing.isNotEmpty()) throw UnresolvedPlaceholderException(file, missing.toList())
        return result
    }

    fun variables(modId: String, minecraftVersion: String, buildFileVersion: String?) = buildMap {
        put("modid", modId)
        put("generator.getGeneratorMinecraftVersion()", minecraftVersion)
        if (buildFileVersion != null) put("generator.getGeneratorBuildFileVersion()", buildFileVersion)
    }
}
