package app.mcreatormobile.ui.workspace

import android.app.Application
import android.app.ActivityManager
import android.content.ContentValues
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import app.mcreatormobile.MobileCreatorApp
import app.mcreatormobile.plugins.GeneratorMapper
import app.mcreatormobile.R
import app.mcreatormobile.core.CrashLog
import app.mcreatormobile.gradle.BuildCompatibility
import app.mcreatormobile.gradle.BuildDiagnosis
import app.mcreatormobile.gradle.BuildFailure
import app.mcreatormobile.gradle.BuildPreflight
import app.mcreatormobile.gradle.LogSink
import app.mcreatormobile.gradle.BuildResult
import app.mcreatormobile.gradle.GeneratorProfiles
import app.mcreatormobile.gradle.BuildRunner
import app.mcreatormobile.gradle.ProgressListener
import app.mcreatormobile.gradle.ProjectMaterializer
import app.mcreatormobile.ui.common.userMessage
import app.mcreatormobile.workspace.codegen.GenContext
import app.mcreatormobile.workspace.codegen.MissingGeneratorException
import app.mcreatormobile.workspace.codegen.ftl.ClassIndexBuilder
import app.mcreatormobile.workspace.codegen.ftl.GeneratorPack
import app.mcreatormobile.workspace.codegen.ftl.TemplateGenerator
import app.mcreatormobile.workspace.elements.ElementStore
import app.mcreatormobile.workspace.textures.TextureStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/** [messageRes] is a string resource taking [arg] as its single argument (may be empty). */
data class BuildUi(
    val running: Boolean = false,
    val messageRes: Int? = null,
    val arg: String = "",
    val success: Boolean = false,
    val log: String = "",
)

private val ENVIRONMENT_FAILURES = setOf(
    app.mcreatormobile.gradle.DiagnosisKind.OUT_OF_MEMORY, app.mcreatormobile.gradle.DiagnosisKind.KILLED,
    app.mcreatormobile.gradle.DiagnosisKind.CERTIFICATE, app.mcreatormobile.gradle.DiagnosisKind.NETWORK,
    app.mcreatormobile.gradle.DiagnosisKind.DISK_FULL, app.mcreatormobile.gradle.DiagnosisKind.JAVA_VERSION,
)

class BuildViewModel(app: Application, handle: SavedStateHandle) : AndroidViewModel(app) {
    private val c = (app as MobileCreatorApp).container
    private val id: String = checkNotNull(handle["id"])
    private val crashFile = File(app.filesDir, "last-crash.txt")
    private val progressFile = File(app.filesDir, "build-progress.txt")

    /** If the previous run died, show where it stopped (last stage + exception) instead of a silent restart. */
    private val _ui = c.buildStates.getOrPut(id) { MutableStateFlow(BuildUi(log = previousRunReport())) }
    val ui: StateFlow<BuildUi> = _ui.asStateFlow()

    /** Names of the elements of the last build, to tell which element a compiler error belongs to. */
    @Volatile var elementNames: List<String> = emptyList()

    private val _skipped = MutableStateFlow<List<String>>(emptyList())
    /** Elements the last generation left out of the mod, each with the reason ("name: why"). */
    val skipped: StateFlow<List<String>> = _skipped.asStateFlow()

    private fun previousRunReport(): String {
        val crash = CrashLog.read(crashFile)
        val stages = CrashLog.read(progressFile)
        if (crash == null && stages == null) return ""
        return buildString {
            appendLine("=== Previous run did not finish ===")
            if (stages != null) { appendLine("Last build stages:"); appendLine(stages.takeLast(3_000)) }
            if (crash != null) { appendLine("Crash:"); appendLine(crash) }
        }
    }

    private fun mark(msg: String) {
        CrashLog.mark(progressFile, msg)
        // Stages also appear in the live console, so the screen is never silent during generation or downloads.
        pushLive("▶ $msg\n", force = true)
    }

    fun build() {
        if (_ui.value.running) return
        _ui.value = BuildUi(running = true, messageRes = R.string.build_running)
        synchronized(liveTail) { liveTail.clear() }
        app.mcreatormobile.BuildService.start(getApplication())
        runCatching { c.buildLogFile.apply { parentFile?.mkdirs(); writeText("") } }
        CrashLog.clear(crashFile)
        CrashLog.clear(progressFile)
        mark("build started")
        // Template generation recurses deeply; a normal worker thread has a ~1 MB stack and a StackOverflowError
        // is not an Exception, so it used to take the whole app down. Use a 256 MB stack and catch Throwable.
        Thread(null, {
            val result = try {
                run()
            } catch (t: Throwable) {
                mark("failed: ${t.javaClass.simpleName}")
                BuildUi(messageRes = R.string.error_generic, arg = t.userMessage(), log = CrashLog.format("build", t).takeLast(8_000))
            }
            CrashLog.clear(progressFile)
            app.mcreatormobile.BuildService.stop(getApplication())
            _ui.value = result
        }, "mc-build", 256L * 1024 * 1024).apply { isDaemon = true; start() }
    }

    private var genNote = ""

    private fun fail(res: Int, arg: String = "", log: String = "") = BuildUi(messageRes = res, arg = arg, log = app.mcreatormobile.gradle.LogDigest.compact(genNote + log))

    /** The Gradle log with a plain-language diagnosis in front; the full log also stays in the log file. */
    private fun withDiagnosis(log: String) = BuildDiagnosis.report(log) + "\n" + app.mcreatormobile.gradle.LogDigest.cause(log) + "\n" + log

    private var lastUiUpdate = 0L
    private val liveTail = StringBuilder()

    private fun pushLive(chunk: String, force: Boolean = false) {
        synchronized(liveTail) {
            liveTail.append(chunk)
            if (liveTail.length > 12_000) liveTail.delete(0, liveTail.length - 8_000)
            val now = System.currentTimeMillis()
            if ((force || now - lastUiUpdate > 500) && _ui.value.running) {
                lastUiUpdate = now
                _ui.value = _ui.value.copy(log = liveTail.toString())
            }
        }
    }

    /** Streams Gradle's output to the log file and to the live console. */
    private val sink = LogSink { chunk ->
        runCatching { c.buildLogFile.appendText(chunk) }
        pushLive(chunk)
    }

    private fun newRunner(heapMb: Int, workers: Int, detailed: Boolean, offline: Boolean) = BuildRunner(
        c.runtimeLayout, c.java, c.gradle,
        heapMb = heapMb, workerCount = workers, detailedLogs = detailed,
        trustStore = runCatching { c.trustStore.ensure() }.getOrNull(),
        offline = offline, sink = sink,
    )

    private fun failFrom(result: BuildResult.Failure, java: Int, gradleVersion: String) = when (result.kind) {
        BuildFailure.JAVA_NOT_READY -> fail(R.string.build_fail_java, java.toString(), result.log)
        BuildFailure.GRADLE_NOT_READY -> fail(R.string.build_fail_gradle, gradleVersion, result.log)
        BuildFailure.NO_SOURCES -> fail(R.string.build_fail_nosources, log = result.log)
        BuildFailure.GRADLE_FAILED -> fail(R.string.build_fail_gradle_run, log = withDiagnosis(result.log))
        BuildFailure.TIMEOUT -> fail(R.string.build_fail_timeout, log = withDiagnosis(result.log))
        BuildFailure.NO_JAR -> fail(R.string.build_fail_nojar, log = result.log)
    }

    private fun run(): BuildUi {
        genNote = ""
        val meta = c.workspaces.load(id)
        val gen = c.generators.find(meta.generatorId) ?: return fail(R.string.build_fail_generator, meta.generatorId)
        val enabledPlugins = c.plugins.list().filter { it.enabled }
        val explicitPluginId = gen.sourceUrl.removePrefix("plugin:").takeIf { gen.sourceUrl.startsWith("plugin:") }
        // Built-in descriptors identify the target, but their actual templates still need to be
        // supplied by an installed generator package. Match by generator folder rather than assuming
        // every descriptor's sourceUrl is a plugin id.
        val owner = enabledPlugins.firstOrNull { plugin ->
            (explicitPluginId == null || plugin.id == explicitPluginId) && plugin.generators.any { it.folder == gen.id }
        } ?: return fail(R.string.build_fail_generator,
            "${gen.id}: install/enable a compatible generator plugin containing workspacebase and templates")
        if (owner.missingDependencies.isNotEmpty()) {
            return fail(R.string.error_generic, "${gen.id}: plugin ${owner.id} needs ${owner.missingDependencies.joinToString()}; install it under Plugins first")
        }
        val pluginId = owner.id
        val definition = owner.generators.firstOrNull { it.folder == gen.id }
        val base = File(c.plugins.generatorDir(pluginId, gen.id), "workspacebase")
        if (!base.isDirectory) return fail(R.string.build_fail_generator, "${gen.id}: workspacebase is missing")
        // Java and Gradle follow what Minecraft supports; the generator's own declaration is used when it fits.
        fun baseText(vararg names: String) = names.map { File(base, it) }.firstOrNull { it.isFile }?.readText()
        val declaredJava = BuildCompatibility.declaredJava(baseText("build.gradle", "build.gradle.kts"), baseText("gradle.properties"))
            ?: gen.javaVersion ?: definition?.base?.javaToolchain
        val declaredGradle = gen.gradleVersion ?: definition?.base?.gradleVersion
            ?: BuildCompatibility.declaredGradle(baseText("gradle/wrapper/gradle-wrapper.properties"))
        // the generator picked for the project decides the profile: loader, build plugin, fallback Gradle and how long a cold build may take
        val profile = GeneratorProfiles.detect(gen.id, gen.minecraftVersion)
        val toolchain = BuildCompatibility.resolve(gen.minecraftVersion, declaredJava, declaredGradle, profile)
        val java = toolchain.java
        val gradleVersion = toolchain.gradle
        val loaderVersion = gen.loaderVersion ?: definition?.topLevel?.get("buildfileversion") ?: gen.minecraftVersion

        val buildSettings = c.settings.settings.value
        val buildTimeoutMs = maxOf(buildSettings.buildTimeoutMinutes * 60_000L, profile.timeoutMs)
        val memoryInfo = ActivityManager.MemoryInfo()
        (getApplication<Application>().getSystemService(Application.ACTIVITY_SERVICE) as? ActivityManager)
            ?.getMemoryInfo(memoryInfo)
        val availableMb = (memoryInfo.availMem / (1024L * 1024L)).toInt().coerceAtLeast(512)
        mark("preflight")
        val pre = BuildPreflight(c.runtimeLayout, { availableMb }).run(buildSettings.gradleHeapMb, buildSettings.gradleWorkers)
        val safeHeapMb = pre.memory.heapMb
        val safeWorkers = pre.memory.workers
        val useOffline = pre.useOffline
        genNote = pre.text() + "\nJava ${toolchain.java}, Gradle ${toolchain.gradle} (Minecraft ${gen.minecraftVersion})\n" +
            toolchain.notes.joinToString("") { "NOTE: $it\n" } + "\n"
        if (!pre.ok) return fail(R.string.build_fail_gradle_run, log = pre.text())

        mark("materializing project")
        val project = File(c.runtimeLayout.root, "projects/${meta.id}")
        ProjectMaterializer.materialize(base, project, ProjectMaterializer.variables(meta.modId, gen.minecraftVersion, loaderVersion))
        // The project must ask for the Java that will actually be installed.
        listOf("build.gradle", "build.gradle.kts").map { File(project, it) }.filter { it.isFile }.forEach { f ->
            val text = f.readText(); val patched = BuildCompatibility.patchBuildScript(text, java)
            if (patched != text) f.writeText(patched)
        }
        listOf("settings.gradle", "settings.gradle.kts").map { File(project, it) }.filter { it.isFile }.forEach { f ->
            val text = f.readText(); val patched = BuildCompatibility.patchSettingsScript(text)
            if (patched != text) f.writeText(patched)
        }
        // Keep generated builds conservative on Android. Preserve generator-provided properties.
        val gradleProps = File(project, "gradle.properties")
        val existingProps = if (gradleProps.isFile) gradleProps.readText() else ""
        val safeProps = buildString {
            append(existingProps.trimEnd())
            if (existingProps.isNotBlank()) appendLine()
            if (!existingProps.contains("org.gradle.parallel=")) appendLine("org.gradle.parallel=false")
            if (!existingProps.contains("org.gradle.workers.max=")) appendLine("org.gradle.workers.max=2")
            if (!existingProps.contains("org.gradle.caching=")) appendLine("org.gradle.caching=true")
        }
        gradleProps.writeText(safeProps)
        val pack = try { GeneratorPack(c.plugins.generatorSearchDirs(pluginId), gen.id) }
        catch (e: MissingGeneratorException) { return fail(R.string.build_fail_missing_generator, e.missing) }
        val elementEntries = ElementStore(File(c.workspaces.dir(id), "elements")).list()
        val brokenElements = elementEntries.filter { it.element == null }
        if (brokenElements.isNotEmpty()) {
            val detail = brokenElements.joinToString("\n") { "${it.fileName}: ${it.error ?: "invalid element file"}" }
            return fail(R.string.build_fail_generator, "Workspace contains unreadable element files. Fix or remove them before building.", detail)
        }
        val elements = elementEntries.mapNotNull { it.element }
        elementNames = elements.map { it.name }
        val textureStore = TextureStore(File(c.workspaces.dir(id), "resources/textures"))
        val soundStore = app.mcreatormobile.workspace.sounds.SoundStore(File(c.workspaces.dir(id), "resources/sounds"))
        val ctx = GenContext(meta.modId, meta.name, meta.packageName, meta.author, meta.description, meta.version, meta.license,
            gen.minecraftVersion, loaderVersion)
        val gradleVersionNeeded = gradleVersion
        // build scripts of the generators apply this file; it must exist even when the class index is already warm
        File(project, "mcreator.gradle").let { if (!it.exists()) it.writeText("// Workspace dependencies (none yet)\n") }
        fun index(): app.mcreatormobile.workspace.codegen.ftl.ClassIndex {
            val jdkStream = TemplateGenerator::class.java.getResourceAsStream("/jdk-classes.txt")
            val jdkClasses = jdkStream?.bufferedReader()?.use { it.readLines().asSequence() } ?: emptySequence()
            return ClassIndexBuilder.build(
                jdkClasses,
                listOf(File(project, "build/moddev"), File(project, "build/loom-cache"), File(project, ".gradle"),
                    File(c.runtimeLayout.gradleUserHome, "caches/fabric-loom"), File(c.runtimeLayout.gradleUserHome, "caches/forge_gradle"),
                    File(c.runtimeLayout.gradleUserHome, "caches/neoformruntime"), File(c.runtimeLayout.gradleUserHome, "caches/modules-2/files-2.1")),
                maxJars = 120,
                maxJarBytes = 64L * 1024 * 1024,
                maxEntriesPerJar = 10_000,
                maxTotalEntries = 400_000,
                classpathJars = BuildRunner.readClasspath(project),
            )
        }
        mark("indexing classes")
        var classIndex = index()
        mark("class index ready: ${classIndex.size}")
        // The imports need the jars the project really compiles against. A leftover index with a few Minecraft classes
        // (an earlier generator, vanilla jars in a cache) is not enough: a captured classpath for these build files is.
        val needsBootstrap = !BuildRunner.classpathValid(project)
        mark("generating code (first pass)")
        var gen2 = TemplateGenerator(pack, ctx, if (needsBootstrap) null else classIndex, textureStore, soundStore).generate(elements, project)
        if (needsBootstrap) {
            // Imports need the Minecraft/loader jars, which Gradle downloads on the first compile.
            // A project that mixes mod loaders cannot compile on any version: stop here with the exact files instead of after a long build.
        if (gen2.loaderMixing.isNotEmpty()) return fail(R.string.build_fail_generator, "Generated code mixes mod loaders for ${gen.id}", genNote)
        File(project, "mcreator.gradle").let { if (!it.exists()) it.writeText("// Workspace dependencies (none yet)\n") }
            if (!c.gradle.inspect(gradleVersionNeeded).verified) c.gradle.install(gradleVersionNeeded, ProgressListener { })
            val runner = newRunner(safeHeapMb, safeWorkers, buildSettings.detailedBuildLogs, useOffline)
            mark("gradle: downloading Minecraft dependencies")
            val prep = runner.prepareDependencies(project, java, gradleVersionNeeded,
                timeoutMs = buildTimeoutMs)
            if (prep is BuildResult.Failure && prep.kind != BuildFailure.GRADLE_FAILED) return failFrom(prep, java, gradleVersionNeeded)
            // A failed first compile is normal (imports are still missing), but an environment failure is not:
            // continuing would only repeat it after another long wait.
            if (prep is BuildResult.Failure) {
                val env = BuildDiagnosis.diagnose(prep.log).firstOrNull { it.kind in ENVIRONMENT_FAILURES }
                if (env != null) return failFrom(prep, java, gradleVersionNeeded)
            }
            if (!BuildRunner.classpathValid(project)) {
                // the first run may have ended before the classpath task: ask Gradle for the classpath alone (the dependencies are in place now)
                mark("gradle: reading compile classpath")
                runner.captureClasspath(project, java, gradleVersionNeeded, timeoutMs = 15 * 60_000L)
            }
            classIndex = index()
            gen2 = TemplateGenerator(pack, ctx, if (classIndex.hasPackagePrefix("net.minecraft")) classIndex else null, textureStore, soundStore).generate(elements, project)
        }
        genNote = buildString {
            append(pre.text())
            appendLine("Java ${toolchain.java} (${(c.java.readyHome(toolchain.java)?.path ?: "not ready")}), Gradle ${toolchain.gradle}, generator ${gen.id}, installed Java: ${c.java.readyHomes().joinToString { it.name }}")
            appendLine("Compile classpath from Gradle: ${BuildRunner.readClasspath(project).size} jar(s)" + if (BuildRunner.classpathValid(project)) "" else " (not available: imports use a guess of the cache folders)")
            appendLine("Class index: ${classIndex.size} unique class names")
            // pre-build project check: only reported, never blocks the build (elements the generator cannot write are skipped anyway)
            val found = try { app.mcreatormobile.workspace.ProjectChecker.check(elements, null, pack.unsupportedTypes(), textureStore.keys().mapNotNull { k -> textureStore.size(k)?.let { k to it } }.toMap()) } catch (e: Exception) { emptyList() }
            if (found.isNotEmpty()) {
                appendLine("Project check: ${found.count { it.severity == app.mcreatormobile.workspace.Severity.ERROR }} problem(s), ${found.count { it.severity == app.mcreatormobile.workspace.Severity.WARNING }} warning(s)")
                found.take(30).forEach { appendLine("  $it") }
            }
            appendLine("Generated ${gen2.files.size} files from the plugin's templates.")
            gen2.sync?.let { appendLine("Project sync: ${it.written} written, ${it.unchanged} unchanged, ${it.deleted} removed (unchanged files keep their time so Gradle recompiles only what changed).") }
            gen2.notes.entries.take(10).forEach { (n, w) -> appendLine("NOTE $n: $w") }
            if (!gen2.importsApplied) appendLine("WARNING: no Minecraft class index was available, imports were not added.")
            if (gen2.loaderMixing.isNotEmpty()) {
                appendLine("ERROR: generated code mixes mod loaders (${gen.id}):")
                gen2.loaderMixing.entries.take(10).forEach { (f, n) -> appendLine("  ${f.substringAfterLast('/')}: ${n.joinToString()}") }
            }
            if (gen2.unresolved.isNotEmpty()) {
                appendLine("WARNING: ${gen2.unresolved.size} class name(s) in the generated code could not be imported and will fail to compile:")
                gen2.unresolved.entries.take(30).forEach { (n, fs) -> appendLine("  $n  (${fs.take(2).joinToString { it.substringAfterLast('/') }}${if (fs.size > 2) ", …" else ""})") }
            }
            gen2.skipped.forEach { (n, why) -> appendLine("Skipped $n: $why") }
            _skipped.value = gen2.skipped.map { (n, why) -> "$n: $why" }
            if (gen2.placeholderTextures.isNotEmpty()) appendLine("Textures not drawn yet (flat-colour placeholders): ${gen2.placeholderTextures.size}")
            appendLine()
        }
        if (gen2.loaderMixing.isNotEmpty()) return fail(R.string.build_fail_generator, "Generated code mixes mod loaders for ${gen.id}", genNote)

        if (!c.gradle.inspect(gradleVersion).verified) c.gradle.install(gradleVersion, ProgressListener { })
        mark("gradle: build")
        val result = newRunner(safeHeapMb, safeWorkers, buildSettings.detailedBuildLogs, useOffline).build(
                project, java, gradleVersion, "build/libs/modid-1.0.jar",
                timeoutMs = buildTimeoutMs)
        return when (result) {
            is BuildResult.Failure -> failFrom(result, java, gradleVersion)
            is BuildResult.Success -> {
                val name = "${meta.modId}-${meta.version}.jar"
                BuildUi(success = true, messageRes = R.string.build_exported, arg = exportJar(result.jar, name, app.mcreatormobile.core.ExportNames.modFolder(meta.name, meta.modId)), log = app.mcreatormobile.gradle.LogDigest.compact(genNote + result.log))
            }
        }
    }

    /** Copies the JAR into a folder named after the mod, inside the folder chosen in settings or Download/MobileCreator. Returns a readable location. */
    private fun exportJar(jar: File, name: String, modFolder: String): String {
        val ctx = getApplication<Application>()
        val tree = c.settings.settings.value.exportTreeUri
        if (tree != null) {
            val dir = DocumentFile.fromTreeUri(ctx, Uri.parse(tree))
            if (dir != null && dir.canWrite()) {
                val modDir = dir.findFile(modFolder)?.takeIf { it.isDirectory } ?: dir.createDirectory(modFolder) ?: error("Cannot create folder $modFolder")
                modDir.findFile(name)?.delete()
                val out = modDir.createFile("application/java-archive", name) ?: error("Cannot create $name")
                ctx.contentResolver.openOutputStream(out.uri, "wt")!!.use { o -> jar.inputStream().use { it.copyTo(o) } }
                return "${dir.name ?: tree}/$modFolder/$name"
            }
        }
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "application/java-archive")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/MobileCreator/" + modFolder)
        }
        val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("Cannot create $name in Downloads")
        ctx.contentResolver.openOutputStream(uri, "wt")!!.use { o -> jar.inputStream().use { it.copyTo(o) } }
        return "Download/MobileCreator/$modFolder/$name"
    }
}
