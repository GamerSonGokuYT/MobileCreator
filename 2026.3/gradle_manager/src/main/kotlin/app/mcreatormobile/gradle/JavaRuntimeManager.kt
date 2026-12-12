package app.mcreatormobile.gradle

import java.io.File

enum class JavaStatus { NOT_INSTALLED, READY, BROKEN, NO_SOURCE, UNSUPPORTED_DEVICE }

data class JavaInfo(
    val major: Int,
    val status: JavaStatus,
    val javaHome: File?,
    val versionLine: String?,
    val detail: String,
)

/**
 * Manages private Java runtimes for the architecture detected by Android.
 *
 * OpenJDK packages are downloaded from the matching Termux Bionic repository index
 * (binary-aarch64 for ARM64 or binary-x86_64 for x86_64) and verified against the SHA-256
 * published in that index. A runtime is READY only after its own `java -version` command
 * actually runs and reports the requested major version.
 *
 * Java 8 has no configured source and is reported as unavailable rather than fabricated.
 */
class JavaRuntimeManager(
    private val layout: RuntimeLayout,
    private val downloader: Downloader,
    private val runner: ProcessRunner,
    val architecture: RuntimeArchitecture?,
    private val sources: Map<Int, String> = DEFAULT_SOURCES,
    private val repoBases: List<String> = DEFAULT_REPOS,
    private val indexPath: String = architecture?.termuxIndexPath ?: DEFAULT_INDEX_PATH,
) {
    /** Exact Termux package index used by this instance. Null architecture is rejected before network access. */
    val selectedIndexPath: String get() = indexPath
    companion object {
        /** Java major -> Termux package name. */
        val DEFAULT_SOURCES: Map<Int, String> = mapOf(17 to "openjdk-17", 21 to "openjdk-21", 25 to "openjdk-25")
        val DEFAULT_REPOS = listOf(
            "https://packages.termux.dev/apt/termux-main/",
            "https://cdimage.debian.org/mirror/termux.dev/termux-main/",
        )
        /** Historical ARM64 default; runtime instances choose their index from [RuntimeArchitecture]. */
        const val DEFAULT_INDEX_PATH = "dists/stable/main/binary-aarch64/Packages"
        val REQUIRED_MAJORS = listOf(8, 17, 21, 25)
        private val versionRegex = Regex("version \"(\\d+)(?:\\.(\\d+))?")

        /** `-Djava.io.tmpdir=...`; quoted when the path has spaces so option lists keep one entry per option. */
        fun tmpDirOption(tmp: String): String = if (tmp.any { it.isWhitespace() }) "-Djava.io.tmpdir=\"$tmp\"" else "-Djava.io.tmpdir=$tmp"

        fun parseMajor(output: String): Int? {
            val m = versionRegex.find(output) ?: return null
            val first = m.groupValues[1].toInt()
            return if (first == 1) m.groupValues[2].toIntOrNull() else first
        }
    }

    /** [existing] options with any earlier `-Djava.io.tmpdir=` replaced by [tmp]. */
    fun withTmpDir(existing: String?, tmp: String): String {
        val kept = existing.orEmpty().trim().split(Regex("\\s+")).filter { it.isNotEmpty() && !it.startsWith("-Djava.io.tmpdir=") }
        return (kept + tmpDirOption(tmp)).joinToString(" ")
    }

    fun hasSource(major: Int) = major in sources

    fun architectureDescription(): String = architecture?.displayName ?: "unsupported ABI"

    fun environment(javaHome: File, inherited: Map<String, String> = System.getenv()): Map<String, String> {
        val tmp = layout.tmpDir.apply { mkdirs() }.path
        return mapOf(
            "JAVA_HOME" to javaHome.path,
            "LD_LIBRARY_PATH" to layout.prefixLib.path,
            "TMPDIR" to tmp,
            "HOME" to layout.root.path,
            // Reaches every JVM that Gradle itself forks (Kotlin daemon, test workers, toolchains), not only the
            // two we start explicitly.
            "JAVA_TOOL_OPTIONS" to withTmpDir(inherited["JAVA_TOOL_OPTIONS"], tmp),
        )
    }

    private fun storedHome(major: Int): File? {
        val f = layout.javaStateFile(major)
        if (!f.isFile) return null
        val rel = f.readText().trim()
        return if (rel.isEmpty()) null else File(layout.prefix, rel)
    }

    /** Looks at disk and (when [execute]) actually runs the runtime. */
    fun inspect(major: Int, execute: Boolean = true): JavaInfo {
        if (!hasSource(major)) {
            return JavaInfo(major, JavaStatus.NO_SOURCE, null, null, "No configured Android JDK source for Java $major")
        }
        if (architecture == null) return JavaInfo(
            major, JavaStatus.UNSUPPORTED_DEVICE, null, null,
            "No supported 64-bit Android ABI (arm64-v8a or x86_64)",
        )

        val home = storedHome(major) ?: return JavaInfo(major, JavaStatus.NOT_INSTALLED, null, null, "Not installed")
        val exe = File(home, "bin/java")
        if (!exe.isFile) return JavaInfo(major, JavaStatus.BROKEN, home, null, "Missing ${exe.path}")
        if (!execute) return JavaInfo(major, JavaStatus.READY, home, null, "Present (not executed)")
        val result = runner.run(listOf(exe.path, "-version"), environment(home), null, 30_000)
        val actual = parseMajor(result.output)
        return when {
            result.timedOut -> JavaInfo(major, JavaStatus.BROKEN, home, null, "java -version timed out")
            !result.ok || actual == null ->
                JavaInfo(major, JavaStatus.BROKEN, home, null, "java -version failed (exit ${result.exitCode}): ${result.output.take(400)}")
            actual != major -> JavaInfo(major, JavaStatus.BROKEN, home, null, "Expected Java $major but found $actual")
            else -> JavaInfo(major, JavaStatus.READY, home, result.output.lineSequence().firstOrNull(), "OK")
        }
    }

    fun readyHome(major: Int): File? = inspect(major).takeIf { it.status == JavaStatus.READY }?.javaHome

    /** Homes of every Java that is installed and ran, newest first. */
    fun readyHomes(): List<File> = sources.keys.sortedDescending().mapNotNull { readyHome(it) }

    fun installedPackages(): Map<String, String> =
        if (!layout.installedPackagesFile.isFile) emptyMap()
        else layout.installedPackagesFile.readLines().mapNotNull { l ->
            val parts = l.split(' ', limit = 2); if (parts.size == 2) parts[0] to parts[1] else null
        }.toMap()

    private fun saveInstalledPackages(map: Map<String, String>) {
        layout.state.mkdirs()
        layout.installedPackagesFile.writeText(map.entries.joinToString("\n") { "${it.key} ${it.value}" })
    }

    private fun fetchIndex(cancelled: () -> Boolean): Pair<TermuxIndex, String> {
        var last: Exception? = null
        for (base in repoBases) {
            try {
                val dest = File(layout.downloads, "termux-Packages")
                dest.delete()
                downloader.download(base + indexPath, dest, null, ByteProgress { _, _ -> }, cancelled)
                return TermuxIndex.parse(dest.readText()) to base
            } catch (e: DownloadException) {
                if (e.kind == DownloadException.Kind.CANCELLED) throw e
                last = e
            }
        }
        throw last ?: ComponentException(FailureKind.DOWNLOAD, "No repository configured")
    }

    /** Downloads, verifies, extracts and executes a runtime. Safe to call again after an interruption. */
    fun install(major: Int, listener: ProgressListener, cancelled: () -> Boolean = { false }) {
        val id = "java-$major"
        fun emit(phase: Phase, done: Long = 0, total: Long = -1, detail: String = "") =
            listener.on(ProgressEvent(id, phase, done, total, null, detail))
        val pkgName = sources[major]
            ?: throw ComponentException(FailureKind.NOT_SUPPORTED, "No configured Android JDK source for Java $major")
        if (architecture == null) throw ComponentException(
            FailureKind.NOT_SUPPORTED, "No supported 64-bit Android ABI (arm64-v8a or x86_64)",
        )
        layout.ensureDirs()
        try {
            if (inspect(major).status == JavaStatus.READY) { emit(Phase.DONE); return }

            emit(Phase.DOWNLOADING, 0, -1, "package index")
            val (index, base) = fetchIndex(cancelled)
            val installed = installedPackages()
            // The runtime package itself is always (re)extracted; only shared libraries may be skipped.
            val plan = index.resolve(listOf(pkgName), installed.keys - pkgName)
            val total = plan.sumOf { it.size }
            val freeNeeded = total * 4
            if (layout.root.usableSpace < freeNeeded) {
                throw ComponentException(FailureKind.STORAGE, "Need about ${freeNeeded / 1_000_000} MB free, have ${layout.root.usableSpace / 1_000_000} MB")
            }

            var finished = 0L
            val extractedRoot = ArrayList<String>()
            val newInstalled = installed.toMutableMap()
            for (pkg in plan) {
                val debFile = File(layout.downloads, pkg.filename.substringAfterLast('/'))
                downloader.download(base + pkg.filename, debFile, pkg.sha256, ByteProgress { done, _ ->
                    emit(Phase.DOWNLOADING, finished + done, total, pkg.name)
                }, cancelled)
                finished += pkg.size
                emit(Phase.EXTRACTING, finished, total, pkg.name)
                val files = DebExtractor.extract(debFile, layout.prefix, cancelled)
                if (pkg.name == pkgName) extractedRoot += files
                newInstalled[pkg.name] = pkg.version
                saveInstalledPackages(newInstalled)
            }

            emit(Phase.CHECKING, total, total)
            val rel = findJavaHome(extractedRoot)
                ?: throw ComponentException(FailureKind.BROKEN_INSTALL, "Package $pkgName contains no lib/jvm/*/bin/java")
            val home = File(layout.prefix, rel)
            File(home, "bin/java").setExecutable(true, false)
            layout.javaStateFile(major).writeText(rel)
            val info = inspect(major)
            if (info.status != JavaStatus.READY) {
                layout.javaStateFile(major).delete()
                throw ComponentException(FailureKind.BROKEN_INSTALL, info.detail)
            }
            emit(Phase.DONE, total, total, info.versionLine.orEmpty())
        } catch (e: Exception) {
            listener.on(ProgressEvent(id, if (e.toFailureKind() == FailureKind.CANCELLED) Phase.WAITING else Phase.FAILED,
                failure = e.toFailureKind(), detail = e.message.orEmpty()))
            throw e
        }
    }

    internal fun findJavaHome(extracted: List<String>): String? =
        extracted.firstOrNull { Regex("^lib/jvm/[^/]+/bin/java$").matches(it) }?.removeSuffix("/bin/java")

    fun remove(major: Int) {
        storedHome(major)?.deleteRecursively()
        layout.javaStateFile(major).delete()
        sources[major]?.let { pkg -> saveInstalledPackages(installedPackages() - pkg) }
    }

    /** Throws away the runtime and installs it again (downloads that still verify are reused). */
    fun repair(major: Int, listener: ProgressListener, cancelled: () -> Boolean = { false }) {
        remove(major)
        install(major, listener, cancelled)
    }
}
