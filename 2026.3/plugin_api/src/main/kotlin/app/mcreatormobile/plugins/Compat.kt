package app.mcreatormobile.plugins

import freemarker.template.Configuration
import freemarker.template.Template
import java.io.File
import java.io.StringReader

enum class Severity { INFO, WARNING, BLOCKER }

/**
 * One concrete observation about a plugin. [code] is stable (tests and the UI key off it); [message] is a technical
 * English sentence that names the file, generator or plugin involved.
 */
data class Finding(val severity: Severity, val code: String, val message: String)

data class CompatReport(val pluginId: String, val findings: List<Finding>) {
    val blockers: List<Finding> get() = findings.filter { it.severity == Severity.BLOCKER }
    /** True when nothing stops the plugin's generators from being used. Warnings and notes do not count. */
    val usable: Boolean get() = blockers.isEmpty()
}

/** Facts about MCreator plugins that the checks below rely on. */
object PluginRules {
    /** Plugins that ship inside MCreator itself (desktop UI, localisation). Nothing for the generator pipeline to load. */
    val MCREATOR_BUILTIN_IDS = setOf("core", "mcreator-link", "mcreator-localization")

    /** Top-level plugin folders that are only meaningful to MCreator's desktop editor or are metadata. */
    val IGNORED_FOLDERS = setOf("META-INF", "help", "LICENSE")

    /**
     * FreeMarker features that reach arbitrary Java classes. The template engine of this app refuses them at run
     * time; the scan reports them up front so the user learns about it before a build fails.
     */
    private val unsafeTemplateApi = listOf(
        Regex("\\?new\\b") to "?new",
        Regex("\\?api\\b") to "?api",
        Regex("\\bstatics\\b\\s*[\\[.]") to "statics",
        Regex("\\benums\\b\\s*[\\[.]") to "enums",
        Regex("freemarker\\.template\\.utility") to "freemarker.template.utility",
    )

    /**
     * Compiled Java inside a plugin. The Gradle wrapper jar that generators ship in `workspacebase` is the standard
     * Gradle bootstrap, which this app replaces with its own Gradle, so it is not plugin code.
     */
    fun isJavaCode(path: String): Boolean =
        (path.endsWith(".jar") || path.endsWith(".class")) && !path.endsWith("gradle/wrapper/gradle-wrapper.jar")

    /** Plain output text (Java source) lies outside `${...}`, `#{...}`, `<#...>` and `<@...>`; there `cond ? new Foo() : x` is only a ternary. */
    private val expressionParts = Regex("\\$\\{.*?\\}|#\\{.*?\\}|<[#@][^>]*>", RegexOption.DOT_MATCHES_ALL)

    /** Names of unsupported FreeMarker APIs that [templateText] uses inside FreeMarker expressions. */
    fun unsafeApiUsed(templateText: String): List<String> {
        val parts = expressionParts.findAll(templateText).map { it.value }.toList()
        return unsafeTemplateApi.filter { (re, _) -> parts.any { re.containsMatchIn(it) } }.map { it.second }
    }

    fun missingDependencies(m: PluginManifest, activeIds: Set<String>): List<String> =
        m.dependencies.filter { it !in activeIds && it !in MCREATOR_BUILTIN_IDS }

    /** Findings that follow from plugin.json alone (plus which plugins are currently active). */
    fun manifestFindings(m: PluginManifest, activeIds: Set<String>): List<Finding> = buildList {
        when (MCreatorVersion.check(m)) {
            Compatibility.INCOMPATIBLE -> add(Finding(Severity.BLOCKER, "VERSION_INCOMPATIBLE",
                "plugin.json says it supports " + (if (m.supportedVersions.isNotEmpty()) m.supportedVersions.joinToString() else "MCreator ${m.minVersion}+") +
                    ", this app follows MCreator ${MCreatorVersion.TARGET}"))
            Compatibility.NOT_DECLARED -> add(Finding(Severity.INFO, "VERSION_UNDECLARED",
                (if (m.supportedVersions.isEmpty()) "plugin.json declares no supported MCreator version" else "plugin.json declares ${m.supportedVersions.joinToString()} but not ${MCreatorVersion.TARGET}") +
                    "; it is used, but nothing guarantees it matches ${MCreatorVersion.TARGET}"))
            Compatibility.DECLARED_COMPATIBLE -> {}
        }
        val missing = missingDependencies(m, activeIds)
        if (missing.isNotEmpty()) add(Finding(Severity.BLOCKER, "DEPENDENCY_MISSING",
            "Requires ${missing.joinToString()} which ${if (missing.size == 1) "is" else "are"} not installed or not active; this plugin stays inactive until then"))
        m.dependencies.filter { it in MCREATOR_BUILTIN_IDS }.takeIf { it.isNotEmpty() }?.let {
            add(Finding(Severity.INFO, "DEPENDENCY_BUILTIN", "Depends on ${it.joinToString()}, which is built into MCreator's desktop application and not needed here"))
        }
        m.javaPlugin?.let { add(Finding(Severity.WARNING, "JAVA_PLUGIN",
            "Declares the desktop Java plugin class $it. It is never loaded (Android cannot run MCreator's Java plugin API); features implemented by it are unavailable, its data files are still read")) }
    }
}

/**
 * Checks an installed plugin against what this app can actually do with it, without running any plugin code:
 * plugin.json, dependencies, generator folders and their imports, and a parse-only pass over every FreeMarker template.
 *
 * [generatableDefinitions] are the element definition names the code generator can fill (e.g. `item`, `block`).
 */
class PluginDoctor(private val manager: PluginManager, private val generatableDefinitions: Set<String> = emptySet()) {

    fun inspect(id: String): CompatReport {
        val plugin = manager.list().firstOrNull { it.id == id }
            ?: return CompatReport(id, listOf(Finding(Severity.BLOCKER, "NOT_INSTALLED", "Plugin $id is not installed")))
        val m = plugin.manifest ?: return CompatReport(id, listOf(Finding(Severity.BLOCKER, "UNREADABLE", plugin.error ?: "plugin.json cannot be read")))
        val active = manager.activeIds()
        val out = ArrayList<Finding>()
        out += PluginRules.manifestFindings(m, active - m.id)
        if (!plugin.enabled) out += Finding(Severity.INFO, "DISABLED", "The plugin is switched off")

        val dir = manager.pluginDir(id)
        val jars = dir.walkTopDown().map { it.relativeTo(dir).path.replace('\\', '/') }.filter { PluginRules.isJavaCode(it) }.take(5).toList()
        if (jars.isNotEmpty()) out += Finding(Severity.WARNING, "JAVA_CODE", "Contains compiled Java (${jars.joinToString()}); it is stored but never loaded or run")

        val unused = dir.listFiles { f -> f.isDirectory && f.name !in PluginRules.IGNORED_FOLDERS && plugin.generators.none { g -> g.folder == f.name } }
            .orEmpty().map { it.name }.sorted()
        if (unused.isNotEmpty()) out += Finding(Severity.INFO, "FOLDERS_UNUSED",
            "Folders for MCreator's desktop editor (Blockly blocks, UI, translations, ...) are kept but not used by Mobile Creator: ${unused.joinToString()}")

        if (plugin.generators.isEmpty()) out += Finding(Severity.INFO, "NO_GENERATOR", "No generator folder (generator.yaml); nothing to build with")
        val searchDirs = manager.generatorSearchDirs(id)
        for (g in plugin.generators) out += inspectGenerator(g, searchDirs)
        return CompatReport(id, out)
    }

    private fun inspectGenerator(g: GeneratorDefinition, searchDirs: List<File>): List<Finding> = buildList {
        val tag = "Generator ${g.folder}"
        val issues = ArrayList<String>()
        val manifest = PluginManifest(id = "x", name = "x", description = "", author = "", version = "", minVersion = null,
            supportedVersions = emptyList(), weight = 0, declaresJava = false)
        val desc = GeneratorMapper.toDescriptor(g, manifest, issues)
        issues.forEach { add(Finding(Severity.WARNING, "GENERATOR_TARGET", it)) }
        if (desc != null) add(Finding(Severity.INFO, "GENERATOR_TARGET_OK",
            "$tag targets ${desc.loader} on Minecraft ${desc.minecraftVersion}; Java ${desc.javaVersion ?: "?"}, Gradle ${desc.gradleVersion ?: "from wrapper"}"))

        // Resolve the import chain (a generator may import generators shipped in other plugins).
        val chain = LinkedHashMap<String, File>()
        val missing = ArrayList<String>()
        fun visit(name: String) {
            if (name in chain) return
            val dir = searchDirs.map { File(it, name) }.firstOrNull { File(it, "generator.yaml").isFile }
            if (dir == null) { missing += name; return }
            chain[name] = dir
            GeneratorYaml.imports(File(dir, "generator.yaml").readText()).forEach(::visit)
        }
        visit(g.folder)
        missing.distinct().forEach { add(Finding(Severity.BLOCKER, "IMPORT_MISSING",
            "$tag imports \"$it\", which no installed and active plugin provides; install the plugin that contains it")) }
        if (chain.values.none { File(it, "templates").isDirectory }) add(Finding(Severity.BLOCKER, "NO_TEMPLATES", "$tag has no templates folder (itself or imported)"))
        if (chain.values.none { File(it, "workspacebase/build.gradle").isFile || File(it, "workspacebase/build.gradle.kts").isFile })
            add(Finding(Severity.WARNING, "NO_WORKSPACEBASE", "$tag has no workspacebase/build.gradle; the Gradle project cannot be configured from it"))
        if (generatableDefinitions.isNotEmpty()) {
            val defined = chain.values.flatMap { d -> d.listFiles { f -> f.name.endsWith(".definition.yaml") }.orEmpty().map { it.name.removeSuffix(".definition.yaml") } }.toSortedSet()
            val unsupported = defined - generatableDefinitions
            if (unsupported.isNotEmpty()) add(Finding(Severity.INFO, "ELEMENTS_UNSUPPORTED",
                "$tag defines element kinds that Mobile Creator cannot generate yet: ${unsupported.joinToString()}"))
        }
        addAll(checkTemplates(tag, chain.values.toList()))
    }

    /** Parse-only pass: syntax errors and templates using FreeMarker APIs this app refuses. Nothing is rendered. */
    private fun checkTemplates(tag: String, dirs: List<File>): List<Finding> {
        val cfg = Configuration(Configuration.VERSION_2_3_33)
        val broken = ArrayList<String>(); val unsafe = LinkedHashMap<String, MutableList<String>>()
        var count = 0
        for (dir in dirs) dir.walkTopDown().filter { it.isFile && it.name.endsWith(".ftl") && it.length() <= 2_000_000 }.forEach { f ->
            count++
            val rel = f.relativeTo(dir).path
            val text = f.readText()
            PluginRules.unsafeApiUsed(text).forEach { unsafe.getOrPut(it) { ArrayList() } += rel }
            try { Template(rel, StringReader(text), cfg) } catch (e: Exception) {
                broken += "$rel: ${(e.message ?: e::class.java.simpleName).lineSequence().first { it.isNotBlank() }.take(140)}"
            }
        }
        return buildList {
            if (broken.isNotEmpty()) add(Finding(Severity.WARNING, "TEMPLATE_SYNTAX",
                "$tag: ${broken.size} of $count templates do not parse with FreeMarker 2.3.33, e.g. ${broken.take(3).joinToString("; ")}"))
            for ((api, files) in unsafe) add(Finding(Severity.WARNING, "TEMPLATE_API_UNSUPPORTED",
                "$tag: ${files.size} template(s) use FreeMarker `$api`, which this app refuses to run (${files.take(3).joinToString()}); elements needing them cannot be generated"))
            if (broken.isEmpty() && unsafe.isEmpty() && count > 0) add(Finding(Severity.INFO, "TEMPLATES_OK", "$tag: all $count templates parse and use only supported FreeMarker features"))
        }
    }
}
