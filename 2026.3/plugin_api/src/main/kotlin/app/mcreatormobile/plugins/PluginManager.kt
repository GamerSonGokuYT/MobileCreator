package app.mcreatormobile.plugins

import app.mcreatormobile.core.UnsafeArchiveException
import app.mcreatormobile.core.ZipSafe
import app.mcreatormobile.generators.GeneratorDescriptor
import java.io.File
import java.util.zip.ZipInputStream

data class PluginReport(
    val manifest: PluginManifest,
    val compatibility: Compatibility,
    val generators: List<GeneratorDefinition>,
    /** The ZIP contains .jar/.class files: desktop Java code that cannot run on Android. */
    val hasJavaCode: Boolean,
    val procedureFiles: Int,
    val otherFolders: List<String>,
    val issues: List<String>,
    /** Folder inside the ZIP that holds plugin.json ("" = ZIP root). */
    val rootPrefix: String,
    /** Everything that can be said about the ZIP before installing it (see [PluginRules]). */
    val findings: List<Finding> = emptyList(),
)

data class InstalledPlugin(
    val id: String,
    val manifest: PluginManifest?,
    val enabled: Boolean,
    val compatibility: Compatibility?,
    val generators: List<GeneratorDefinition>,
    val error: String?,
    /** Dependencies (from plugin.json) that are not installed and active. A plugin with any of these is not loaded. */
    val missingDependencies: List<String> = emptyList(),
) {
    /** Enabled, not incompatible and all dependencies present: what actually contributes generators. */
    val active: Boolean get() = enabled && manifest != null && compatibility != Compatibility.INCOMPATIBLE && missingDependencies.isEmpty()
}

class PluginInstallException(message: String) : Exception(message)

/**
 * Analyzes, installs and manages MCreator-style plugin ZIPs. Nothing from a plugin is executed:
 * only its data files (plugin.json, generator.yaml, ...) are read. Desktop Java code is reported.
 */
class PluginManager(private val pluginsDir: File) {
    init { pluginsDir.mkdirs() }

    private val maxEntries = 20_000
    private val maxTotalBytes = 300L * 1024 * 1024
    private val maxTextBytes = 2 * 1024 * 1024

    // ---- analysis -------------------------------------------------------------------------------

    fun analyze(zip: File): PluginReport {
        val names = ArrayList<String>()
        val texts = HashMap<String, String>()
        var total = 0L
        try {
            ZipInputStream(zip.inputStream().buffered()).use { z ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val e = z.nextEntry ?: break
                    val name = e.name.replace('\\', '/')
                    if (names.size >= maxEntries) throw PluginInstallException("Too many files in archive")
                    if (name.startsWith("/") || name.split('/').any { it == ".." } || Regex("^[A-Za-z]:").containsMatchIn(name)) {
                        throw PluginInstallException("Unsafe path in archive: ${e.name}")
                    }
                    names += name
                    val wantText = !e.isDirectory && (name.endsWith("plugin.json") || name.endsWith("generator.yaml") ||
                        name.endsWith("workspacebase/build.gradle") || name.endsWith("workspacebase/gradle/wrapper/gradle-wrapper.properties"))
                    val sink = if (wantText) java.io.ByteArrayOutputStream() else null
                    while (true) {
                        val n = z.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > maxTotalBytes) throw PluginInstallException("Archive is too large when unpacked")
                        if (sink != null) {
                            if (sink.size() + n > maxTextBytes) throw PluginInstallException("Text file too large: $name")
                            sink.write(buf, 0, n)
                        }
                    }
                    if (sink != null) texts[name] = sink.toString(Charsets.UTF_8)
                }
            }
        } catch (e: java.util.zip.ZipException) {
            throw PluginInstallException("Not a valid ZIP file: ${e.message}")
        }

        val manifestPath = names.filter { it == "plugin.json" || Regex("^[^/]+/plugin\\.json$").matches(it) }.minByOrNull { it.length }
            ?: throw PluginInstallException("plugin.json not found (expected at the ZIP root or in a single top folder)")
        val prefix = manifestPath.removeSuffix("plugin.json")
        val manifest = try {
            PluginManifest.parse(texts.getValue(manifestPath))
        } catch (e: InvalidPluginException) {
            throw PluginInstallException(e.message ?: "Invalid plugin.json")
        }

        val inside = names.filter { it.startsWith(prefix) }.map { it.removePrefix(prefix) }
        val issues = ArrayList<String>()
        val generators = inside.filter { Regex("^[^/]+/generator\\.yaml$").matches(it) }.map { path ->
            val folder = path.substringBefore('/')
            GeneratorDefinition(
                folder, GeneratorYaml.parseTopLevel(texts[prefix + path].orEmpty()),
                WorkspaceBaseInfo.parse(
                    texts["$prefix$folder/workspacebase/build.gradle"],
                    texts["$prefix$folder/workspacebase/gradle/wrapper/gradle-wrapper.properties"],
                ),
            )
        }
        val javaFiles = inside.filter { PluginRules.isJavaCode(it) }
        val hasJava = javaFiles.isNotEmpty() || manifest.declaresJava
        if (hasJava) issues += "Contains desktop Java code (cannot run on Android; only its data files are used)"
        val findings = ArrayList<Finding>(PluginRules.manifestFindings(manifest, activeIds()))
        javaFiles.take(5).takeIf { it.isNotEmpty() }?.let {
            findings += Finding(Severity.WARNING, "JAVA_CODE", "Contains compiled Java (${it.joinToString()}); it is stored but never loaded or run")
        }
        if (generators.isEmpty()) findings += Finding(Severity.INFO, "NO_GENERATOR", "No generator folder (generator.yaml) found")
        for (g in generators) {
            val why = ArrayList<String>()
            GeneratorMapper.toDescriptor(g, manifest, why)
            why.forEach { findings += Finding(Severity.WARNING, "GENERATOR_TARGET", it) }
        }
        val topFolders = inside.filter { it.contains('/') }.map { it.substringBefore('/') }.distinct().sorted()
        return PluginReport(
            manifest = manifest,
            compatibility = MCreatorVersion.check(manifest),
            generators = generators,
            hasJavaCode = hasJava,
            procedureFiles = inside.count { it.startsWith("procedures/") && !it.endsWith("/") },
            otherFolders = topFolders.filter { f -> generators.none { it.folder == f } && f != "procedures" },
            issues = issues,
            rootPrefix = prefix,
            findings = findings,
        )
    }

    // ---- install / manage --------------------------------------------------------------------

    private fun dirOf(id: String): File {
        require(Regex("^[A-Za-z0-9][A-Za-z0-9_.\\-]{0,63}$").matches(id)) { "Invalid plugin id" }
        return File(pluginsDir, id)
    }

    fun isInstalled(id: String) = dirOf(id).isDirectory

    fun installedVersion(id: String): String? =
        runCatching { PluginManifest.parse(File(dirOf(id), "plugin.json").readText()).version }.getOrNull()

    /** Installs (or replaces) the plugin. Incompatible plugins are refused. Returns the report. */
    fun install(zip: File): PluginReport {
        val report = analyze(zip)
        if (report.compatibility == Compatibility.INCOMPATIBLE) {
            throw PluginInstallException("Plugin ${report.manifest.name} does not support MCreator ${MCreatorVersion.TARGET}")
        }
        val id = report.manifest.id
        val target = dirOf(id)
        val staging = File(pluginsDir, ".install-$id")
        val backup = File(pluginsDir, ".old-$id")
        staging.deleteRecursively(); backup.deleteRecursively()
        try {
            try {
                zip.inputStream().use { ZipSafe.extract(it, staging) }
            } catch (e: UnsafeArchiveException) {
                throw PluginInstallException(e.message ?: "Unsafe archive")
            }
            val root = if (report.rootPrefix.isEmpty()) staging else File(staging, report.rootPrefix.trimEnd('/'))
            if (!File(root, "plugin.json").isFile) throw PluginInstallException("plugin.json missing after extraction")
            val wasDisabled = File(pluginsDir, "$id.disabled").exists()
            if (target.exists() && !target.renameTo(backup)) throw PluginInstallException("Cannot replace the installed version")
            if (!root.renameTo(target)) {
                backup.renameTo(target)
                throw PluginInstallException("Cannot store the plugin")
            }
            if (!wasDisabled) File(pluginsDir, "$id.disabled").delete()
        } finally {
            staging.deleteRecursively()
            backup.deleteRecursively()
        }
        return report
    }

    fun setEnabled(id: String, enabled: Boolean) {
        dirOf(id)
        val marker = File(pluginsDir, "$id.disabled")
        if (enabled) marker.delete() else marker.writeText("disabled")
    }

    fun remove(id: String) {
        dirOf(id).deleteRecursively()
        File(pluginsDir, "$id.disabled").delete()
    }

    fun pluginDir(id: String): File = dirOf(id)

    fun list(): List<InstalledPlugin> {
        val base = pluginsDir.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }.orEmpty().sortedBy { it.name }.map { d ->
            try {
                val m = PluginManifest.parse(File(d, "plugin.json").readText())
                InstalledPlugin(d.name, m, !File(pluginsDir, "${d.name}.disabled").exists(), MCreatorVersion.check(m), generatorsIn(d), null)
            } catch (e: Exception) {
                InstalledPlugin(d.name, null, false, null, emptyList(), e.message ?: e::class.java.simpleName)
            }
        }
        // A plugin counts as present only when it is itself active, so resolve to a fixed point (A needs B needs C).
        val active = HashSet<String>()
        var changed = true
        while (changed) {
            changed = false
            for (p in base) {
                if (p.id in active || !p.copy(missingDependencies = emptyList()).active) continue
                if (PluginRules.missingDependencies(p.manifest!!, active).isEmpty()) { active += p.id; changed = true }
            }
        }
        return base.map { p -> if (p.manifest == null) p else p.copy(missingDependencies = PluginRules.missingDependencies(p.manifest, active - p.id)) }
    }

    /** Ids of plugins that currently contribute (enabled, compatible, dependencies satisfied). */
    fun activeIds(): Set<String> = list().filter { it.active }.map { it.id }.toSet()

    private fun generatorsIn(dir: File): List<GeneratorDefinition> =
        dir.listFiles { f -> f.isDirectory && File(f, "generator.yaml").isFile }.orEmpty().sortedBy { it.name }.map { generatorDir ->
            val base = File(generatorDir, "workspacebase")
            GeneratorDefinition(
                generatorDir.name,
                GeneratorYaml.parseTopLevel(File(generatorDir, "generator.yaml").readText()),
                WorkspaceBaseInfo.parse(
                    File(base, "build.gradle").takeIf { it.isFile }?.readText(),
                    File(base, "gradle/wrapper/gradle-wrapper.properties").takeIf { it.isFile }?.readText(),
                ),
            )
        }

    /** Descriptors of all generators in enabled, not-incompatible plugins (what the registry should hold). */
    fun enabledGeneratorDescriptors(): List<GeneratorDescriptor> =
        list().filter { it.active }
            .flatMap { p -> p.generators.mapNotNull { GeneratorMapper.toDescriptor(it, p.manifest!!, ArrayList()) } }

    /** Folder of an installed generator, needed later to read its templates. */
    fun generatorDir(pluginId: String, generatorFolder: String): File = File(dirOf(pluginId), generatorFolder)

    /**
     * Directories to search for generators imported by [pluginId]'s generators: the plugin itself first, then every
     * other enabled, compatible plugin (MCreator generators routinely import ones shipped in a different plugin ZIP).
     */
    fun generatorSearchDirs(pluginId: String): List<File> =
        listOf(dirOf(pluginId)) + list().filter { it.id != pluginId && it.active }.map { dirOf(it.id) }
}
