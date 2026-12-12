package app.mcreatormobile.gradle

import java.io.File

enum class BuildFailure { JAVA_NOT_READY, GRADLE_NOT_READY, NO_SOURCES, GRADLE_FAILED, TIMEOUT, NO_JAR }

sealed class BuildResult {
    data class Success(val jar: File, val log: String) : BuildResult()
    data class Failure(val kind: BuildFailure, val log: String) : BuildResult()
}

/**
 * Runs a real Gradle build with the app-managed Java and Gradle. Nothing is simulated: the result is
 * Success only when Gradle exited with 0 and a JAR exists afterwards.
 */
class BuildRunner(
    private val layout: RuntimeLayout,
    private val java: JavaRuntimeManager,
    private val gradle: GradleDistManager,
    private val process: ProcessRunner = SystemProcessRunner(),
    private val heapMb: Int = MemoryBudget.WANTED_HEAP_MB,
    private val workerCount: Int = 1,
    private val detailedLogs: Boolean = true,
    private val trustStore: TrustStore? = null,
    private val offline: Boolean = false,
    private val sink: LogSink? = null,
    /** how long to wait before retrying after a network failure */
    private val retryDelayMs: Long = 20_000L,
) {
    /**
     * Runs `compileJava` once so Gradle downloads Minecraft and the loader. The compile may fail (generated code
     * still lacks imports at this point) and that is fine: the point is that the dependency jars now exist.
     * A GRADLE_FAILED result is therefore expected and not an error; JAVA_NOT_READY, GRADLE_NOT_READY and TIMEOUT are.
     */
    fun prepareDependencies(projectDir: File, javaMajor: Int, gradleVersion: String, timeoutMs: Long = 45 * 60_000L): BuildResult =
        runResilient(projectDir, javaMajor, gradleVersion, listOf("compileJava", CP_TASK, "--continue"), timeoutMs)

    /** Only reads the compile classpath (see [CP_TASK]); fast when the dependencies were already downloaded. */
    fun captureClasspath(projectDir: File, javaMajor: Int, gradleVersion: String, timeoutMs: Long = 15 * 60_000L): BuildResult =
        runResilient(projectDir, javaMajor, gradleVersion, listOf(CP_TASK, "--continue"), timeoutMs)

    fun build(
        projectDir: File,
        javaMajor: Int,
        gradleVersion: String,
        exportFile: String?,
        timeoutMs: Long = 45 * 60_000L,
    ): BuildResult {
        // Without generated sources the build would only produce an empty mod, which is not a result.
        if (projectDir.resolve("src/main/java").walkTopDown().none { it.isFile && it.extension == "java" }) {
            return BuildResult.Failure(BuildFailure.NO_SOURCES, "The project has no generated Java source files")
        }
        // an older jar must never be mistaken for this build's result
        File(projectDir, "build/libs").listFiles { f -> f.extension.equals("jar", true) }?.forEach { it.delete() }
        val r = runResilient(projectDir, javaMajor, gradleVersion, listOf("build"), timeoutMs)
        if (r is BuildResult.Failure) return r
        val log = (r as BuildResult.Success).log
        val requestedJar = exportFile?.let { File(projectDir, it) }?.takeIf(JarFinder::isValidJar)
        val jar = requestedJar ?: JarFinder.find(File(projectDir, "build/libs"))
            ?: return BuildResult.Failure(BuildFailure.NO_JAR, log)
        JarFinder.modProblem(jar)?.let { return BuildResult.Failure(BuildFailure.NO_JAR, "Gradle finished, but ${jar.name} is not a usable mod: $it\n\n$log") }
        return BuildResult.Success(jar, log)
    }

    /**
     * Runs Gradle and, when it fails for a reason that a retry can fix (a dropped download, a half-written cache file), fixes
     * that and runs it again, at most twice. Failures caused by the project itself are returned at once.
     */
    private fun runResilient(projectDir: File, javaMajor: Int, gradleVersion: String, tasks: List<String>, timeoutMs: Long): BuildResult {
        var r = runGradle(projectDir, javaMajor, gradleVersion, tasks, timeoutMs)
        repeat(MAX_RETRIES) {
            val f = r as? BuildResult.Failure ?: return r
            if (f.kind != BuildFailure.GRADLE_FAILED) return r
            val healed = CacheHealer.heal(f.log, layout.gradleUserHome)
            val kinds = BuildDiagnosis.diagnose(f.log).map { it.kind }
            // a missing Java/toolchain is not a network problem, waiting and retrying would only repeat it
            val network = DiagnosisKind.NETWORK in kinds && DiagnosisKind.JAVA_VERSION !in kinds
            if (healed.isEmpty() && !network) return r
            sink?.write(if (healed.isNotEmpty()) "\n[retry] removed ${healed.size} damaged cache file(s); running Gradle again\n" else "\n[retry] a download failed; waiting ${retryDelayMs / 1000}s and running Gradle again\n")
            if (healed.isEmpty()) Thread.sleep(retryDelayMs)
            r = runGradle(projectDir, javaMajor, gradleVersion, tasks, timeoutMs)
        }
        return r
    }


    /** Returns success only after Gradle exits with 0 and a structurally valid JAR is found. */
    private fun runGradle(projectDir: File, javaMajor: Int, gradleVersion: String, tasks: List<String>, timeoutMs: Long): BuildResult {
        val javaHome = java.readyHome(javaMajor)
            ?: return BuildResult.Failure(BuildFailure.JAVA_NOT_READY, "Java $javaMajor is not installed or did not run")
        if (!gradle.inspect(gradleVersion).verified) {
            return BuildResult.Failure(BuildFailure.GRADLE_NOT_READY, "Gradle $gradleVersion is not installed or did not run")
        }
        val gradleHome = layout.gradleHome(gradleVersion)
        val launcher = File(gradleHome, "lib").listFiles { f -> f.name.startsWith("gradle-launcher-") && f.extension == "jar" }
            ?.firstOrNull() ?: return BuildResult.Failure(BuildFailure.GRADLE_NOT_READY, "gradle-launcher jar missing in $gradleHome")
        layout.gradleUserHome.mkdirs()
        val allHomes = runCatching { java.readyHomes().map { it.path } }.getOrDefault(emptyList())
        // -D flags of the launcher JVM do not always reach the single-use daemon; gradle.properties in the user home always does.
        runCatching { GradleUserProperties.write(File(layout.gradleUserHome, "gradle.properties"), BuildCompatibility.toolchainProperties(javaHome.path, allHomes)) }
        val tmp = layout.tmpDir.apply { mkdirs() }.path
        val tmpOpt = JavaRuntimeManager.tmpDirOption(tmp)
        val trustOpts = trustStore?.jvmOptions().orEmpty()
        val homeOpt = "-Duser.home=${layout.root.path}"
        val baseEnv = java.environment(javaHome)
        val env = baseEnv + mapOf(
            "JAVA_HOME" to javaHome.path,
            "GRADLE_USER_HOME" to layout.gradleUserHome.path,
            // Every JVM Gradle forks (Kotlin daemon, toolchain probes) must also trust the same certificates.
            "JAVA_TOOL_OPTIONS" to ((baseEnv["JAVA_TOOL_OPTIONS"].orEmpty().split(" ").filter { it.isNotBlank() } + trustOpts + homeOpt).joinToString(" ")),
        )
        // The heap decides whether Minecraft can be decompiled at all; only extreme values are corrected here.
        val safeHeapMb = heapMb.coerceIn(MemoryBudget.MIN_HEAP_MB, MemoryBudget.MAX_HEAP_MB)
        val safeWorkers = workerCount.coerceIn(1, 2)
        val metaspaceMb = if (safeHeapMb >= MemoryBudget.WANTED_HEAP_MB) 1024 else 512
        val daemonJvmArgs = (listOf(tmpOpt, homeOpt, "-Xmx${safeHeapMb}m", "-XX:MaxMetaspaceSize=${metaspaceMb}m",
            "-XX:+UseSerialGC", "-XX:-UsePerfData", "-XX:+HeapDumpOnOutOfMemoryError", "-XX:HeapDumpPath=$tmp", "-Dfile.encoding=UTF-8") + trustOpts).joinToString(" ")
        val cmd = buildList {
            add(File(javaHome, "bin/java").path)
            // The launcher JVM, and (through org.gradle.jvmargs below) the daemon it forks, must not fall back to the
            // package-baked /data/data/com.termux/... default.
            add("-Djava.io.tmpdir=$tmp")
            add(homeOpt)
            add("-Xmx256m"); add("-XX:+UseSerialGC"); add("-XX:-UsePerfData")
            addAll(trustOpts)
            add("-Dorg.gradle.native=false")
            add("-Dorg.gradle.appname=gradle")
            // --no-daemon still creates a single-use daemon; configure its heap explicitly.
            add("-Dorg.gradle.jvmargs=$daemonJvmArgs")
            add("-Dorg.gradle.workers.max=$safeWorkers")
            add("-Dorg.gradle.parallel=false")
            add("-Dorg.gradle.vfs.watch=false")
            add("-Dorg.gradle.internal.http.connectionTimeout=60000")
            add("-Dorg.gradle.internal.http.socketTimeout=120000")
            add("-Dorg.gradle.internal.repository.max.retries=6")
            add("-Dorg.gradle.internal.repository.initial.backoff=1000")
            add("-Dorg.gradle.java.installations.auto-download=false")
            add("-Dorg.gradle.java.installations.paths=${BuildCompatibility.toolchainProperties(javaHome.path, allHomes).getValue("org.gradle.java.installations.paths")}")
            add("-cp"); add(launcher.path); add("org.gradle.launcher.GradleMain")
            BuildCompatibility.toolchainProperties(javaHome.path, allHomes).forEach { (k, v) -> add("-P$k=$v") }
            add("--no-daemon"); add("--no-parallel"); add("--max-workers=$safeWorkers"); add("--no-configuration-cache")
            if (offline) add("--offline")
            if (detailedLogs) add("--stacktrace")
            add("--console=plain"); add("-p"); add(projectDir.path)
            if (CP_TASK in tasks) { add("--init-script"); add(writeClasspathInitScript(projectDir).path) }
            addAll(tasks)
        }
        val r = process.run(cmd, env, projectDir, timeoutMs, sink)
        // remember which build files the classpath belongs to, so a changed generator or loader version is noticed
        if (CP_TASK in tasks && classpathFile(projectDir).let { it.isFile && it.length() > 0 }) runCatching { stampFile(projectDir).writeText(buildStamp(projectDir)) }
        if (r.timedOut) return BuildResult.Failure(BuildFailure.TIMEOUT, r.output)
        if (r.exitCode != 0) return BuildResult.Failure(BuildFailure.GRADLE_FAILED, r.output)
        return BuildResult.Success(projectDir, r.output)
    }

    /**
     * Init script with one extra task that writes the project's real compile classpath (Minecraft, the mod loader and every
     * library the mod compiles against) to a file. Gradle itself knows exactly which jars those are, whatever the loader
     * plugin does with its caches; the class index uses them so imports can be added for any generator.
     */
    private fun writeClasspathInitScript(projectDir: File): File {
        val out = classpathFile(projectDir).path.replace("\\", "/").replace("'", "\\'")
        val f = File(layout.tmpDir.apply { mkdirs() }, "mcm-classpath.init.gradle")
        f.writeText("""
            allprojects {
                tasks.register('$CP_TASK') {
                    outputs.upToDateWhen { false }
                    dependsOn { try { project.sourceSets.main.compileClasspath } catch (Throwable t) { [] } }
                    doLast {
                        def jars = []
                        try { jars = project.sourceSets.main.compileClasspath.files.findAll { it.name.endsWith('.jar') }.collect { it.absolutePath } }
                        catch (Throwable t) { println 'MCM-CP-ERROR: ' + t }
                        def out = new File('$out')
                        out.parentFile.mkdirs()
                        out.text = jars.join('\n')
                    }
                }
            }
        """.trimIndent() + "\n")
        classpathFile(projectDir).delete(); stampFile(projectDir).delete()
        return f
    }

    companion object {
        private const val MAX_RETRIES = 2
        const val CP_TASK = "mcmPrintClasspath"
        fun classpathFile(projectDir: File) = File(projectDir, ".mcm/classpath.txt")
        private fun stampFile(projectDir: File) = File(projectDir, ".mcm/classpath.stamp")

        /** Text that changes when the loader, Minecraft version or dependencies of the project change. */
        fun buildStamp(projectDir: File): String {
            val text = listOf("build.gradle", "build.gradle.kts", "settings.gradle", "settings.gradle.kts", "gradle.properties", "mcreator.gradle")
                .joinToString("\u0000") { n -> File(projectDir, n).takeIf { it.isFile }?.readText().orEmpty() }
            return java.security.MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
        }

        /** The compile classpath jars written by the last [prepareDependencies] run (empty when there are none). */
        fun readClasspath(projectDir: File): List<File> =
            classpathFile(projectDir).takeIf { it.isFile }?.readLines()?.filter { it.isNotBlank() }?.map(::File)?.filter { it.isFile }.orEmpty()

        /** True when a classpath was captured for exactly the current build files and its jars still exist. */
        fun classpathValid(projectDir: File): Boolean {
            val listed = classpathFile(projectDir).takeIf { it.isFile }?.readLines()?.filter { it.isNotBlank() }.orEmpty()
            return listed.isNotEmpty() && listed.all { File(it).isFile } &&
                runCatching { stampFile(projectDir).readText() == buildStamp(projectDir) }.getOrDefault(false)
        }
    }
}
