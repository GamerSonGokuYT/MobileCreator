package app.mcreatormobile.gradle

import java.io.File

/**
 * Where the on-device build environment lives. Everything is under one root so cleaning temporary
 * output can never touch Java runtimes, Gradle distributions, wrappers or the dependency cache.
 */
class RuntimeLayout(val root: File, tmpDirOverride: File? = null) {
    /**
     * Value of `java.io.tmpdir` for every JVM the app starts. The Termux OpenJDK build hard-codes
     * `/data/data/com.termux/files/usr/tmp` as its default and ignores `TMPDIR`; that directory does not exist for
     * this app, so Gradle refuses to start unless the property is set explicitly.
     */
    val tmpDir: File = tmpDirOverride ?: File(root, "tmp")

    /** Shared prefix that receives extracted runtime packages (Java and its native libraries). */
    val prefix: File = File(root, "usr")
    val prefixLib: File = File(prefix, "lib")

    /** Downloaded archives (verified, kept so an interrupted setup can resume). */
    val downloads: File = File(root, "downloads")
    val state: File = File(root, "state")

    fun gradleHome(version: String): File = File(root, "gradle/gradle-$version")
    val gradleRoot: File = File(root, "gradle")

    /** Gradle user home: contains the dependency cache (`caches/modules-2`). */
    val gradleUserHome: File = File(root, "gradle-user-home")
    val dependencyCache: File = File(gradleUserHome, "caches/modules-2")

    /** Temporary output of test builds. Safe to delete. */
    val testBuildOutput: File = File(tmpDir, "test-build")

    fun javaStateFile(major: Int): File = File(state, "java-$major.txt")
    val installedPackagesFile: File = File(state, "termux-packages.txt")
    fun gradleStateFile(version: String): File = File(state, "gradle-$version.txt")
    /** Written by the setup worker only when every installable component verified OK. */
    val setupComplete: File = File(state, "setup-complete")
    fun setupMarker(generatorId: String): File = File(state, "setup-ok-$generatorId")

    fun ensureDirs() {
        listOf(prefix, downloads, state, gradleRoot, gradleUserHome, tmpDir).forEach { it.mkdirs() }
    }
}
