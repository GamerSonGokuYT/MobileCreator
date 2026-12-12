package app.mcreatormobile.plugins

import app.mcreatormobile.generators.GeneratorDescriptor
import app.mcreatormobile.generators.GeneratorOrigin
import app.mcreatormobile.generators.ModLoader

/** A generator folder inside a plugin (the one containing generator.yaml). */
data class GeneratorDefinition(
    /** Folder name, used as generator id (MCreator names generator folders like "neoforge-1.21.8"). */
    val folder: String,
    /** Top-level `key: value` pairs of generator.yaml, kept raw. Nested structures are not interpreted yet. */
    val topLevel: Map<String, String>,
    /** Facts read from the generator's own workspacebase files; null when the file or value is absent. */
    val base: WorkspaceBaseInfo = WorkspaceBaseInfo(),
)

/** Build facts parsed from `<generator>/workspacebase` (build.gradle and gradle-wrapper.properties). */
data class WorkspaceBaseInfo(
    val javaToolchain: Int? = null,
    val gradleVersion: String? = null,
    val gradlePlugin: String? = null,
    val gradlePluginVersion: String? = null,
) {
    companion object {
        fun parse(buildGradle: String?, wrapperProps: String?): WorkspaceBaseInfo {
            val java = buildGradle?.let { Regex("JavaLanguageVersion\\.of\\((\\d+)\\)").find(it)?.groupValues?.get(1)?.toIntOrNull() }
            val plugin = buildGradle?.let { Regex("id\\s+['\"]([\\w.\\-]+)['\"]\\s+version\\s+['\"]([^'\"]+)['\"]").findAll(it)
                .firstOrNull { m -> !m.groupValues[1].startsWith("java") && m.groupValues[1] != "idea" && m.groupValues[1] != "eclipse" } }
            val gradle = wrapperProps?.let { Regex("gradle-(\\d+(?:\\.\\d+){1,2}(?:-[A-Za-z0-9.]+)?)-(?:bin|all)\\.zip").find(it)?.groupValues?.get(1) }
            return WorkspaceBaseInfo(java, gradle, plugin?.groupValues?.get(1), plugin?.groupValues?.get(2))
        }
    }
}



object GeneratorYaml {
    /** Names listed under the top-level `import:` key (`- name` or `- name:` followed by an `exclude:` block). */
    fun imports(text: String): List<String> {
        val out = ArrayList<String>()
        var inImport = false
        var itemIndent = -1
        for (line in text.lineSequence()) {
            if (line.isBlank() || line.trimStart().startsWith("#")) continue
            if (line[0] != ' ' && line[0] != '\t' && line[0] != '-') { inImport = line.trimEnd() == "import:"; continue }
            if (!inImport) continue
            val t = line.trim()
            // Only entries at the first nesting level: "  - name" / "  - name:" (not "    - procedures" under exclude).
            val indent = line.length - line.trimStart().length
            if (t.startsWith("- ")) {
                if (itemIndent < 0) itemIndent = indent
                if (indent == itemIndent) out += t.removePrefix("- ").trim().trimEnd(':').trim()
            }
        }
        return out
    }

    /** Tolerant top-level scalar reader; it does not understand nested YAML. */
    fun parseTopLevel(text: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (line in text.lineSequence()) {
            if (line.isBlank() || line[0] == ' ' || line[0] == '\t' || line[0] == '#' || line[0] == '-') continue
            val i = line.indexOf(':')
            if (i <= 0) continue
            val key = line.substring(0, i).trim()
            val value = line.substring(i + 1).substringBefore(" #").trim().trim('"', '\'')
            if (value.isNotEmpty()) out[key] = value
        }
        return out
    }
}

object GeneratorMapper {
    private val mcRegex = Regex("(\\d+\\.\\d+(?:\\.\\d+)?)")

    /**
     * Mojang's documented Java requirement per Minecraft version: <=1.16.x Java 8, 1.17 Java 16,
     * 1.18-1.20.4 Java 17, 1.20.5-1.21.x Java 21, 26.1+ Java 25 (matches MCreator 2026.2 bundling Java 25).
     */
    fun javaFor(minecraft: String): Int? {
        val parts = minecraft.split('.').mapNotNull { it.toIntOrNull() }
        if (parts.size < 2) return null
        val (a, b) = parts[0] to parts[1]
        val c = parts.getOrNull(2) ?: 0
        return when {
            a >= 26 -> 25
            a != 1 -> null
            b <= 16 -> 8
            b == 17 -> 16
            b in 18..19 -> 17
            b == 20 -> if (c <= 4) 17 else 21
            b >= 21 -> 21
            else -> null
        }
    }

    fun loaderOf(folder: String): ModLoader? {
        val f = folder.lowercase()
        return when {
            "neoforge" in f -> ModLoader.NEOFORGE
            "fabric" in f -> ModLoader.FABRIC
            "forge" in f -> ModLoader.FORGE
            else -> null
        }
    }

    /** Null when loader or Minecraft version cannot be read from the generator; the reason goes to [issues]. */
    fun toDescriptor(def: GeneratorDefinition, plugin: PluginManifest, issues: MutableList<String>): GeneratorDescriptor? {
        val loader = loaderOf(def.folder)
        val mc = mcRegex.find(def.folder)?.value
        // datapack-*/resourcepack-* folders are imported by loader generators, not buildable targets
        if (loader == null && mc != null) return null
        if (loader == null || mc == null) {
            issues += "Generator \"${def.folder}\": cannot tell mod loader / Minecraft version from its name"
            return null
        }
        return GeneratorDescriptor(
            id = def.folder,
            displayName = (def.topLevel["name"] ?: def.folder)
                .replace("@minecraft", mc)
                .replace("@buildfileversion", def.topLevel["buildfileversion"] ?: "?")
                .replace("(?)", "").trim(),
            minecraftVersion = mc,
            loader = loader,
            loaderVersion = def.topLevel["buildfileversion"],
            javaVersion = def.base.javaToolchain ?: javaFor(mc),
            gradleVersion = def.base.gradleVersion,
            gradlePlugin = def.base.gradlePlugin,
            gradlePluginVersion = def.base.gradlePluginVersion,
            origin = GeneratorOrigin.COMMUNITY_PLUGIN,
            license = "see plugin",
            sourceUrl = "plugin:${plugin.id}",
            notes = "From plugin ${plugin.name} ${plugin.version}. Java/Gradle/plugin versions come from the generator's workspacebase; element support comes from its *.definition.yaml files.",
        )
    }
}
