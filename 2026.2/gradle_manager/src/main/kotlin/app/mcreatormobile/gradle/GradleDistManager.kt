package app.mcreatormobile.gradle

import app.mcreatormobile.core.ZipSafe
import java.io.File

/** Reads the Gradle version a project's wrapper asks for. The generator template decides it, not us. */
object WrapperProperties {
    private val versionRegex = Regex("gradle-([0-9][0-9A-Za-z.\\-]*?)-(?:bin|all)\\.zip")

    fun gradleVersion(propertiesText: String): String? {
        val line = propertiesText.lineSequence().firstOrNull { it.trim().startsWith("distributionUrl") } ?: return null
        val url = line.substringAfter('=').trim().replace("\\:", ":")
        return versionRegex.find(url)?.groupValues?.get(1)
    }
}

data class GradleInfo(val version: String, val installed: Boolean, val verified: Boolean, val detail: String)

/**
 * Installs official Gradle distributions (services.gradle.org), verifies them against the published
 * SHA-256 file and actually runs them (`GradleMain --version` on a managed JDK) before reporting ready.
 * Several versions live side by side.
 */
class GradleDistManager(
    private val layout: RuntimeLayout,
    private val downloader: Downloader,
    private val runner: ProcessRunner,
    private val java: JavaRuntimeManager,
    private val distBase: String = "https://services.gradle.org/distributions/",
    /** JDK used to run Gradle itself (not the one used to compile the mod). */
    private val hostJavaMajor: Int = 17,
) {
    private val versionOk = Regex("^[0-9]+(\\.[0-9]+){1,2}(-[A-Za-z0-9.]+)?$")

    private fun home(version: String): File {
        require(versionOk.matches(version)) { "Invalid Gradle version: $version" }
        return layout.gradleHome(version)
    }

    fun installedVersions(): List<String> =
        layout.gradleRoot.listFiles { f -> f.isDirectory && f.name.startsWith("gradle-") }.orEmpty()
            .map { it.name.removePrefix("gradle-") }.filter { layout.gradleStateFile(it).isFile }.sorted()

    fun inspect(version: String, execute: Boolean = true): GradleInfo {
        val h = home(version)
        if (!layout.gradleStateFile(version).isFile || !h.isDirectory) return GradleInfo(version, false, false, "Not installed")
        val launcher = launcherJar(h) ?: return GradleInfo(version, true, false, "Missing lib/gradle-launcher jar")
        if (!execute) return GradleInfo(version, true, true, "Present (not executed)")
        val javaHome = java.readyHome(hostJavaMajor)
            ?: return GradleInfo(version, true, false, "Java $hostJavaMajor is not ready, cannot run Gradle")
        val r = runner.run(
            listOf(File(javaHome, "bin/java").path, "-Xmx128m", "-Dorg.gradle.appname=gradle", "-Dorg.gradle.native=false",
                "-classpath", launcher.path, "org.gradle.launcher.GradleMain", "--version"),
            java.environment(javaHome) + mapOf("GRADLE_USER_HOME" to layout.gradleUserHome.path), h, 120_000,
        )
        val ok = r.ok && Regex("Gradle ${Regex.escape(version)}\\b").containsMatchIn(r.output)
        return GradleInfo(version, true, ok, if (ok) "OK" else "gradle --version failed (exit ${r.exitCode}): ${r.output.take(400)}")
    }

    private fun launcherJar(h: File): File? =
        File(h, "lib").listFiles { f -> f.name.startsWith("gradle-launcher-") && f.extension == "jar" }?.firstOrNull()

    fun install(version: String, listener: ProgressListener, cancelled: () -> Boolean = { false }) {
        val id = "gradle-$version"
        fun emit(p: Phase, done: Long = 0, total: Long = -1, detail: String = "") = listener.on(ProgressEvent(id, p, done, total, null, detail))
        try {
            layout.ensureDirs()
            if (inspect(version).verified) { emit(Phase.DONE); return }
            val zipName = "gradle-$version-bin.zip"
            emit(Phase.DOWNLOADING, 0, -1, "checksum")
            val shaFile = File(layout.downloads, "$zipName.sha256")
            shaFile.delete()
            downloader.download(distBase + "$zipName.sha256", shaFile, null, ByteProgress { _, _ -> }, cancelled)
            val sha = shaFile.readText().trim().split(Regex("\\s+")).first()
            if (!Regex("^[0-9a-fA-F]{64}$").matches(sha)) {
                throw ComponentException(FailureKind.DOWNLOAD, "Unexpected checksum file for $zipName")
            }
            val zip = File(layout.downloads, zipName)
            downloader.download(distBase + zipName, zip, sha, ByteProgress { d, t -> emit(Phase.DOWNLOADING, d, t) }, cancelled)
            emit(Phase.EXTRACTING)
            val staging = File(layout.gradleRoot, ".extract-$version")
            staging.deleteRecursively()
            zip.inputStream().use { ZipSafe.extract(it, staging) }
            val inner = staging.listFiles()?.singleOrNull { it.isDirectory }
                ?: throw ComponentException(FailureKind.BROKEN_INSTALL, "Unexpected archive layout")
            val target = home(version)
            target.deleteRecursively()
            if (!inner.renameTo(target)) throw ComponentException(FailureKind.OTHER, "Cannot move Gradle into place")
            staging.deleteRecursively()
            layout.gradleStateFile(version).writeText("installed")
            emit(Phase.CHECKING)
            val info = inspect(version)
            if (!info.verified) {
                layout.gradleStateFile(version).delete()
                throw ComponentException(FailureKind.BROKEN_INSTALL, info.detail)
            }
            emit(Phase.DONE)
        } catch (e: Exception) {
            listener.on(ProgressEvent(id, if (e.toFailureKind() == FailureKind.CANCELLED) Phase.WAITING else Phase.FAILED,
                failure = e.toFailureKind(), detail = e.message.orEmpty()))
            throw e
        }
    }

    fun remove(version: String) {
        home(version).deleteRecursively()
        layout.gradleStateFile(version).delete()
    }

    fun repair(version: String, listener: ProgressListener, cancelled: () -> Boolean = { false }) {
        remove(version)
        install(version, listener, cancelled)
    }
}
