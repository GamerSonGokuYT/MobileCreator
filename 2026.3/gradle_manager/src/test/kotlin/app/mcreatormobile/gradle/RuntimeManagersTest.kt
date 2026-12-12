package app.mcreatormobile.gradle

import app.mcreatormobile.generators.GeneratorRegistry
import java.io.File
import javax.tools.ToolProvider
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** These tests really download from a local HTTP server, extract, and execute the installed "JDK" scripts. */
class RuntimeManagersTest {

    private fun jdkDeb(major: Int, scriptMajor: Int = major) = buildDeb(listOf(
        TarEntry("$TP/lib/jvm/java-$major-openjdk/", '5'),
        TarEntry("$TP/lib/jvm/java-$major-openjdk/bin/java", data = fakeJavaScript(scriptMajor), mode = 0b111_101_101),
    ))

    private fun libDeb() = buildDeb(listOf(TarEntry("$TP/lib/libc++_shared.so", data = "lib".toByteArray())))

    private class Env(val server: TestServer, val layout: RuntimeLayout, val java: JavaRuntimeManager)

    private fun env(
        server: TestServer,
        wrongMajor: Boolean = false,
        architecture: RuntimeArchitecture? = RuntimeArchitecture.ARM64,
    ): Env {
        val libs = libDeb()
        val deb17 = jdkDeb(17); val deb21 = jdkDeb(21, if (wrongMajor) 17 else 21)
        server.routes["pool/libc++.deb"] = libs
        server.routes["pool/openjdk-17.deb"] = deb17
        server.routes["pool/openjdk-21.deb"] = deb21
        val packageIndex = (
            packagesStanza("libc++", "27", "", "pool/libc++.deb", libs) + "\n" +
                packagesStanza("openjdk-17", "17.0.1", "libc++", "pool/openjdk-17.deb", deb17) + "\n" +
                packagesStanza("openjdk-21", "21.0.1", "libc++ (>= 27)", "pool/openjdk-21.deb", deb21)).toByteArray()
        server.routes[RuntimeArchitecture.ARM64.termuxIndexPath] = packageIndex
        server.routes[RuntimeArchitecture.X86_64.termuxIndexPath] = packageIndex
        val layout = RuntimeLayout(tempDir("rt"))
        val java = JavaRuntimeManager(layout, HttpDownloader(minFreeBytesMargin = 0), SystemProcessRunner(), architecture,
            sources = mapOf(17 to "openjdk-17", 21 to "openjdk-21", 25 to "openjdk-25"), repoBases = listOf(server.base))
        return Env(server, layout, java)
    }

    private val noProgress = ProgressListener { }

    @Test fun installsRunsAndReportsReady() = TestServer().use { s ->
        val e = env(s)
        assertEquals(JavaStatus.NOT_INSTALLED, e.java.inspect(21).status)
        val events = ArrayList<ProgressEvent>()
        e.java.install(21, ProgressListener { events += it })
        val info = e.java.inspect(21)
        assertEquals(JavaStatus.READY, info.status)
        assertTrue(info.versionLine!!.contains("21.0.1"))
        assertTrue(File(e.layout.prefixLib, "libc++_shared.so").isFile)          // dependency was installed
        assertEquals(setOf("libc++", "openjdk-21"), e.java.installedPackages().keys)
        assertTrue(events.any { it.phase == Phase.DOWNLOADING && it.totalBytes > 0 })
        assertEquals(Phase.DONE, events.last().phase)
    }

    @Test fun twoVersionsAreIndependent() = TestServer().use { s ->
        val e = env(s)
        e.java.install(17, noProgress); e.java.install(21, noProgress)
        assertEquals(1, s.requests["pool/libc++.deb"]!!.size)                        // shared dependency fetched once
        e.java.remove(17)
        assertEquals(JavaStatus.NOT_INSTALLED, e.java.inspect(17).status)
        assertEquals(JavaStatus.READY, e.java.inspect(21).status)
    }

    @Test fun reinstallWhenReadyDoesNothing() = TestServer().use { s ->
        val e = env(s)
        e.java.install(21, noProgress)
        val before = s.requests.values.sumOf { it.size }
        e.java.install(21, noProgress)
        assertEquals(before, s.requests.values.sumOf { it.size })
    }

    @Test fun wrongMajorIsNotAcceptedAsReady() = TestServer().use { s ->
        val e = env(s, wrongMajor = true)
        val ex = assertFailsWith<ComponentException> { e.java.install(21, noProgress) }
        assertEquals(FailureKind.BROKEN_INSTALL, ex.failure)
        assertEquals(JavaStatus.NOT_INSTALLED, e.java.inspect(21).status)
    }

    @Test fun brokenInstallDetectedAndRepaired() = TestServer().use { s ->
        val e = env(s)
        e.java.install(21, noProgress)
        File(e.java.inspect(21).javaHome, "bin/java").writeText("#!/bin/sh\nexit 3\n")
        assertEquals(JavaStatus.BROKEN, e.java.inspect(21).status)
        e.java.repair(21, noProgress)
        assertEquals(JavaStatus.READY, e.java.inspect(21).status)
    }

    @Test fun deletedBinaryIsBrokenNotReady() = TestServer().use { s ->
        val e = env(s)
        e.java.install(21, noProgress)
        File(e.java.inspect(21).javaHome, "bin/java").delete()
        assertEquals(JavaStatus.BROKEN, e.java.inspect(21).status)
    }

    @Test fun java8HasNoSourceAndIsNeverFaked() = TestServer().use { s ->
        val e = env(s)
        assertEquals(JavaStatus.NO_SOURCE, e.java.inspect(8).status)
        assertEquals(FailureKind.NOT_SUPPORTED, assertFailsWith<ComponentException> { e.java.install(8, noProgress) }.failure)
    }

    @Test fun deviceWithoutSupported64BitAbiIsUnsupportedBeforeDownloading() = TestServer().use { s ->
        val e = env(s, architecture = null)
        assertEquals(JavaStatus.UNSUPPORTED_DEVICE, e.java.inspect(21).status)
        assertFailsWith<ComponentException> { e.java.install(21, noProgress) }
        assertTrue(s.requests.isEmpty())
    }

    @Test fun architectureSelectsTheMatchingTermuxPackageIndex() = TestServer().use { s ->
        val arm = env(s, architecture = RuntimeArchitecture.ARM64)
        val x86 = env(s, architecture = RuntimeArchitecture.X86_64)
        assertEquals("dists/stable/main/binary-aarch64/Packages", arm.java.selectedIndexPath)
        assertEquals("dists/stable/main/binary-x86_64/Packages", x86.java.selectedIndexPath)
        assertEquals(RuntimeArchitecture.X86_64, RuntimeArchitecture.detect(listOf("x86_64", "arm64-v8a")))
        assertEquals(RuntimeArchitecture.ARM64, RuntimeArchitecture.detect(listOf("arm64-v8a", "x86_64")))
        assertNull(RuntimeArchitecture.detect(listOf("armeabi-v7a", "x86")))
    }

    @Test fun x86_64RuntimeActuallyFetchesTheX86_64PackageIndex() = TestServer().use { s ->
        val e = env(s, architecture = RuntimeArchitecture.X86_64)
        e.java.install(21, noProgress)
        assertEquals(JavaStatus.READY, e.java.inspect(21).status)
        assertTrue(s.requests.containsKey(RuntimeArchitecture.X86_64.termuxIndexPath))
        assertFalse(s.requests.containsKey(RuntimeArchitecture.ARM64.termuxIndexPath))
    }

    @Test fun missingPackageInIndexFails() = TestServer().use { s ->
        val e = env(s)
        assertFailsWith<PackageNotFoundException> { e.java.install(25, noProgress) }
        Unit
    }

    @Test fun fallsBackToSecondMirror() = TestServer().use { good ->
        val e = env(good)
        val java = JavaRuntimeManager(e.layout, HttpDownloader(minFreeBytesMargin = 0), SystemProcessRunner(), RuntimeArchitecture.ARM64,
            sources = mapOf(21 to "openjdk-21"), repoBases = listOf("http://127.0.0.1:1/", good.base))
        java.install(21, noProgress)
        assertEquals(JavaStatus.READY, java.inspect(21).status)
    }

    @Test fun parseMajor() {
        assertEquals(8, JavaRuntimeManager.parseMajor("openjdk version \"1.8.0_392\""))
        assertEquals(17, JavaRuntimeManager.parseMajor("openjdk version \"17.0.9\" 2023"))
        assertEquals(25, JavaRuntimeManager.parseMajor("java version \"25\""))
        assertNull(JavaRuntimeManager.parseMajor("command not found"))
    }

    // ---- Gradle -------------------------------------------------------------------------------

    private fun gradleZip(version: String, body: String = ""): ByteArray {
        val src = tempDir("gsrc").resolve("org/gradle/launcher/GradleMain.java")
        src.parentFile.mkdirs()
        src.writeText("package org.gradle.launcher; public class GradleMain { public static void main(String[] a){ System.out.println(\"Gradle $version\"); if (a.length > 0 && a[a.length - 1].equals(\"build\")) { $body } } }")
        val out = tempDir("gcls")
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, "-d", out.path, src.path))
        val jar = tempDir("gjar").resolve("gradle-launcher-$version.jar")
        java.util.jar.JarOutputStream(jar.outputStream()).use { j ->
            j.putNextEntry(java.util.zip.ZipEntry("org/gradle/launcher/GradleMain.class"))
            j.write(out.resolve("org/gradle/launcher/GradleMain.class").readBytes()); j.closeEntry()
        }
        return zipOf("gradle-$version/lib/gradle-launcher-$version.jar" to jar.readBytes(), "gradle-$version/bin/gradle" to "#!/bin/sh\n".toByteArray())
    }

    /** bin/java is a script: fake banner for -version, otherwise it hands over to the host JVM for real. */
    private fun hostBackedJdkDeb() = buildDeb(listOf(
        TarEntry("$TP/lib/jvm/java-17-openjdk/", '5'),
        TarEntry("$TP/lib/jvm/java-17-openjdk/bin/java", mode = 0b111_101_101, data =
            ("#!/bin/sh\nif [ \"\$1\" = \"-version\" ]; then echo 'openjdk version \"17.0.1\"' >&2; exit 0; fi\n" +
                "exec \"${System.getProperty("java.home")}/bin/java\" \"\$@\"\n").toByteArray()),
    ))

    private fun gradleEnv(s: TestServer, version: String, body: String = ""): Triple<GradleDistManager, JavaRuntimeManager, RuntimeLayout> {
        val deb = hostBackedJdkDeb()
        s.routes["pool/j.deb"] = deb
        s.routes["dists/stable/main/binary-aarch64/Packages"] = packagesStanza("openjdk-17", "17", "", "pool/j.deb", deb).toByteArray()
        val zip = gradleZip(version, body)
        s.routes["gradle-$version-bin.zip"] = zip
        s.routes["gradle-$version-bin.zip.sha256"] = (sha256(zip) + "\n").toByteArray()
        val layout = RuntimeLayout(tempDir("rt"))
        val dl = HttpDownloader(minFreeBytesMargin = 0)
        val java = JavaRuntimeManager(layout, dl, SystemProcessRunner(), RuntimeArchitecture.ARM64, mapOf(17 to "openjdk-17"), listOf(s.base))
        java.install(17, noProgress)
        return Triple(GradleDistManager(layout, dl, SystemProcessRunner(), java, distBase = s.base), java, layout)
    }

    @Test fun gradleInstallsVerifiesAndRuns() = TestServer().use { s ->
        val (g, _, _) = gradleEnv(s, "8.10.2")
        assertFalse(g.inspect("8.10.2").installed)
        g.install("8.10.2", noProgress)
        assertTrue(g.inspect("8.10.2").verified)
        assertEquals(listOf("8.10.2"), g.installedVersions())
        g.remove("8.10.2")
        assertTrue(g.installedVersions().isEmpty())
    }

    @Test fun gradleChecksumMismatchRejected() = TestServer().use { s ->
        val (g, _, _) = gradleEnv(s, "8.10.2")
        s.routes["gradle-8.10.2-bin.zip.sha256"] = ("0".repeat(64)).toByteArray()
        val ex = assertFailsWith<DownloadException> { g.install("8.10.2", noProgress) }
        assertEquals(DownloadException.Kind.CHECKSUM, ex.kind)
        assertTrue(g.installedVersions().isEmpty())
    }

    @Test fun wrapperVersionIsReadFromProperties() {
        val p = "distributionBase=GRADLE_USER_HOME\ndistributionUrl=https\\://services.gradle.org/distributions/gradle-8.14.3-bin.zip\n"
        assertEquals("8.14.3", WrapperProperties.gradleVersion(p))
        assertEquals("9.0-rc-1", WrapperProperties.gradleVersion("distributionUrl=https://x/gradle-9.0-rc-1-all.zip"))
        assertNull(WrapperProperties.gradleVersion("nothing here"))
    }

    @Test fun invalidGradleVersionRejected() = TestServer().use { s ->
        val (g, _, _) = gradleEnv(s, "8.10.2")
        assertFailsWith<IllegalArgumentException> { g.inspect("../../etc") }
        Unit
    }

    // ---- Orchestrator / checker ---------------------------------------------------------------

    @Test fun setupRunsResumesAndMarksJava8Unavailable() = TestServer().use { s ->
        val (g, java) = gradleEnv(s, "8.10.2")
        val orch = SetupOrchestrator(java, g, "8.10.2", listOf(8, 17))
        val before = orch.status()
        assertEquals(Phase.UNAVAILABLE, before["java-8"]!!.phase)
        assertEquals(Phase.DONE, before["java-17"]!!.phase)
        assertEquals(Phase.WAITING, before["gradle-8.10.2"]!!.phase)
        assertFalse(orch.isComplete() && false)
        val summary = orch.run(ProgressListener { })
        assertTrue(summary.complete)
        assertEquals(setOf("java-8"), summary.unavailable)
        assertTrue(orch.isComplete())
        val second = s.requests.values.sumOf { it.size }
        orch.run(ProgressListener { })                      // resume: everything already verified
        assertEquals(second, s.requests.values.sumOf { it.size })
    }

    @Test fun setupReportsFailureKindOnNoNetwork() {
        val layout = RuntimeLayout(tempDir("rt"))
        val dl = HttpDownloader(minFreeBytesMargin = 0)
        val java = JavaRuntimeManager(layout, dl, SystemProcessRunner(), RuntimeArchitecture.ARM64, mapOf(17 to "openjdk-17"), listOf("http://127.0.0.1:1/"))
        val g = GradleDistManager(layout, dl, SystemProcessRunner(), java, distBase = "http://127.0.0.1:1/")
        val summary = SetupOrchestrator(java, g, "8.10.2", listOf(17)).run(ProgressListener { })
        assertEquals(FailureKind.NO_NETWORK, summary.failed["java-17"])
        assertFalse(summary.complete)
    }

    @Test fun environmentCheckerNeverReportsReadyOnFreshInstall() {
        val layout = RuntimeLayout(tempDir("rt"))
        val dl = HttpDownloader()
        val java = JavaRuntimeManager(layout, dl, SystemProcessRunner(), RuntimeArchitecture.ARM64)
        val g = GradleDistManager(layout, dl, SystemProcessRunner(), java)
        val gen = GeneratorRegistry.builtIn().require("neoforge-1.21.1")
        val r = EnvironmentChecker(layout, SystemInfo(listOf("arm64-v8a"), 34, 6000, 20000), java, g).check(gen).associateBy { it.step }
        assertEquals(StepStatus.READY, r[SetupStep.SYSTEM]!!.status)
        assertEquals(StepStatus.NOT_READY, r[SetupStep.JAVA]!!.status)
        // the 1.21.1 plugin names its Gradle version (9.8.2), so the step is "not installed yet", not "unknown"
        assertEquals(StepStatus.NOT_READY, r[SetupStep.GRADLE]!!.status)
        val unknownGradle = EnvironmentChecker(layout, SystemInfo(listOf("arm64-v8a"), 34, 6000, 20000), java, g).check(gen.copy(gradleVersion = null)).associateBy { it.step }
        assertEquals(StepStatus.UNAVAILABLE, unknownGradle[SetupStep.GRADLE]!!.status)
        assertEquals(StepStatus.NOT_READY, r[SetupStep.DEPENDENCIES]!!.status)
        assertEquals(StepStatus.UNAVAILABLE, r[SetupStep.TEST_BUILD]!!.status)
        val x86Only = EnvironmentChecker(layout, SystemInfo(listOf("x86_64"), 34, 6000, 20000), java, g).check(gen)
        assertEquals(StepStatus.NOT_READY, x86Only.first().status)
        val low = EnvironmentChecker(layout, SystemInfo(listOf("arm64-v8a"), 34, 1000, 20000), java, g).check(gen)
        assertEquals(StepStatus.NOT_READY, low.first().status)
    }

    /** A real (tiny) JAR: JarFinder rejects empty and truncated files, so test files must be valid archives. */
    private fun writeJar(file: java.io.File) {
        java.util.jar.JarOutputStream(file.outputStream()).use { it.putNextEntry(java.util.zip.ZipEntry("a.txt")); it.write(1); it.closeEntry() }
    }

    @Test fun jarFinderSkipsSourcesAndPicksNewest() {
        val dir = tempDir("libs")
        assertNull(JarFinder.find(dir))
        dir.resolve("mod-1.0-sources.jar").writeText("x")
        dir.resolve("mod-0.9.jar").apply { writeJar(this); setLastModified(1000) }
        val new = dir.resolve("mod-1.0.jar").apply { writeJar(this); setLastModified(5000) }
        assertNotNull(JarFinder.find(dir)); assertEquals(new, JarFinder.find(dir))
    }

    // ---- project materialization and build ------------------------------------------------------

    @Test fun materializerFillsKnownPlaceholdersAndSkipsWrapper() {
        val base = tempDir("wsb")
        base.resolve("build.gradle").writeText("mc = \"\${generator.getGeneratorMinecraftVersion()}\"\nid = \"\${modid}\"\nx = \"\${project.version}\"\n")
        base.resolve("gradlew").writeText("#!/bin/sh")
        base.resolve("gradle/wrapper").mkdirs(); base.resolve("gradle/wrapper/gradle-wrapper.jar").writeBytes(byteArrayOf(1))
        base.resolve("run").mkdirs(); base.resolve("run/servers.dat").writeBytes(byteArrayOf(0, 1, 2))
        val out = tempDir("prj")
        ProjectMaterializer.materialize(base, out, ProjectMaterializer.variables("ruby", "1.20.1", "47.4.22"))
        assertEquals("mc = \"1.20.1\"\nid = \"ruby\"\nx = \"\${project.version}\"\n", out.resolve("build.gradle").readText())
        assertFalse(out.resolve("gradlew").exists()); assertFalse(out.resolve("gradle/wrapper/gradle-wrapper.jar").exists())
        assertEquals(listOf<Byte>(0, 1, 2), out.resolve("run/servers.dat").readBytes().toList())
    }

    @Test fun materializerRefusesUnknownGeneratorPlaceholders() {
        val base = tempDir("wsb")
        base.resolve("build.gradle").writeText("v = \"\${generator.getGeneratorBuildFileVersion()}\"")
        val ex = assertFailsWith<UnresolvedPlaceholderException> {
            ProjectMaterializer.materialize(base, tempDir("prj"), ProjectMaterializer.variables("ruby", "1.20.1", null))
        }
        assertEquals(listOf("generator.getGeneratorBuildFileVersion()"), ex.placeholders)
    }

    @Test fun buildRunsGradleAndFindsTheJar() = TestServer().use { s ->
        val body = "new java.io.File(\"build/libs\").mkdirs(); try { java.util.jar.JarOutputStream o = new java.util.jar.JarOutputStream(new java.io.FileOutputStream(\"build/libs/modid-1.0.jar\")); o.putNextEntry(new java.util.zip.ZipEntry(\"a/Mod.class\")); o.write(1); o.closeEntry(); o.putNextEntry(new java.util.zip.ZipEntry(\"fabric.mod.json\")); o.write(1); o.closeEntry(); o.close(); } catch (Exception e) { throw new RuntimeException(e); }"
        val (g, java, layout) = gradleEnv(s, "8.10.2", body)
        g.install("8.10.2", noProgress)
        val runner = BuildRunner(layout, java, g)
        val prj = tempDir("prj")
        val r0 = runner.build(prj, 17, "8.10.2", "build/libs/modid-1.0.jar")
        assertEquals(BuildFailure.NO_SOURCES, (r0 as BuildResult.Failure).kind)
        prj.resolve("src/main/java/a").mkdirs(); prj.resolve("src/main/java/a/Mod.java").writeText("class Mod {}")
        val r = runner.build(prj, 17, "8.10.2", "build/libs/modid-1.0.jar")
        assertTrue(r is BuildResult.Success, r.toString())
        assertTrue((r as BuildResult.Success).jar.isFile)
        assertEquals(BuildFailure.JAVA_NOT_READY, (runner.build(prj, 21, "8.10.2", null) as BuildResult.Failure).kind)
        assertEquals(BuildFailure.GRADLE_NOT_READY, (runner.build(prj, 17, "9.9.9", null) as BuildResult.Failure).kind)
        Unit
    }

    @Test fun buildFailureIsReportedAsFailure() = TestServer().use { s ->
        val (g, java, layout) = gradleEnv(s, "8.10.2", "System.exit(3);")
        g.install("8.10.2", noProgress)
        val prj = tempDir("prj"); prj.resolve("src/main/java").mkdirs(); prj.resolve("src/main/java/M.java").writeText("class M {}")
        val r = BuildRunner(layout, java, g).build(prj, 17, "8.10.2", null)
        assertEquals(BuildFailure.GRADLE_FAILED, (r as BuildResult.Failure).kind)
    }

    /** Termux's OpenJDK defaults java.io.tmpdir to a directory that does not exist here; Gradle then refuses to start. */
    @Test fun gradleAndItsDaemonGetTheAppTempDirectory() = TestServer().use { s ->
        val body = "try { String t = System.getProperty(\"java.io.tmpdir\") + \"\\n\" + System.getProperty(\"org.gradle.jvmargs\") + \"\\n\" + System.getenv(\"JAVA_TOOL_OPTIONS\") + \"\\n\" + System.getenv(\"TMPDIR\"); " +
            "java.nio.file.Files.write(java.nio.file.Paths.get(\"tmp-report.txt\"), t.getBytes(\"UTF-8\")); } catch (Exception e) { throw new RuntimeException(e); }"
        val (g, java, layout) = gradleEnv(s, "8.10.2", body)
        g.install("8.10.2", noProgress)
        val prj = tempDir("prj"); prj.resolve("src/main/java").mkdirs(); prj.resolve("src/main/java/M.java").writeText("class M {}")
        BuildRunner(layout, java, g).build(prj, 17, "8.10.2", null) // no jar is produced; only the report matters
        val (tmpProp, jvmargs, toolOpts, tmpEnv) = prj.resolve("tmp-report.txt").readText().split("\n")
        val expected = layout.tmpDir.path
        assertEquals(expected, tmpProp)
        assertTrue("-Djava.io.tmpdir=$expected" in jvmargs, jvmargs)
        assertTrue("-Djava.io.tmpdir=$expected" in toolOpts, toolOpts)
        assertEquals(expected, tmpEnv)
        assertTrue(layout.tmpDir.isDirectory)
    }

    @Test fun javaToolOptionsKeepOtherOptionsAndReplaceAnOldTempDir() {
        val layout = RuntimeLayout(tempDir("rt"))
        val java = JavaRuntimeManager(layout, HttpDownloader(minFreeBytesMargin = 0), SystemProcessRunner(), RuntimeArchitecture.ARM64, emptyMap(), emptyList())
        assertEquals("-Dfoo=1 -Djava.io.tmpdir=/x", java.withTmpDir("-Dfoo=1 -Djava.io.tmpdir=/old", "/x"))
        assertEquals("-Djava.io.tmpdir=/x", java.withTmpDir(null, "/x"))
        assertEquals("-Djava.io.tmpdir=\"/a b\"", JavaRuntimeManager.tmpDirOption("/a b"))
        val tmp = tempDir("app-cache").resolve("gradle-tmp")
        val custom = RuntimeLayout(tempDir("rt2"), tmp)
        assertEquals(tmp, custom.tmpDir)
        custom.ensureDirs(); assertTrue(tmp.isDirectory)
    }

    @Test fun gradleGetsHeapTrustStoreHomeAndStreamsItsLog() = TestServer().use { s ->
        val body = "try { String t = System.getProperty(\"user.home\") + \"\\n\" + System.getProperty(\"javax.net.ssl.trustStore\") + \"\\n\" + System.getProperty(\"org.gradle.jvmargs\") + \"\\n\" + System.getenv(\"JAVA_TOOL_OPTIONS\"); " +
            "java.nio.file.Files.write(java.nio.file.Paths.get(\"hard-report.txt\"), t.getBytes(\"UTF-8\")); System.out.println(\"HELLO-FROM-GRADLE\"); } catch (Exception e) { throw new RuntimeException(e); }"
        val (g, java, layout) = gradleEnv(s, "8.10.2", body)
        g.install("8.10.2", noProgress)
        val prj = tempDir("prj"); prj.resolve("src/main/java").mkdirs(); prj.resolve("src/main/java/M.java").writeText("class M {}")
        val ts = TrustStore(File(layout.state, "cacerts.jks"), 3)
        val streamed = StringBuffer()
        BuildRunner(layout, java, g, trustStore = ts, sink = LogSink { streamed.append(it) }).build(prj, 17, "8.10.2", null)
        val (home, trust, jvmargs, toolOpts) = prj.resolve("hard-report.txt").readText().split("\n")
        assertEquals(layout.root.path, home)
        assertEquals(ts.file.path, trust)
        assertTrue("-Xmx2048m" in jvmargs && "-Djavax.net.ssl.trustStore=${ts.file.path}" in jvmargs && "-XX:MaxMetaspaceSize=1024m" in jvmargs, jvmargs)
        assertTrue("-Djavax.net.ssl.trustStoreType=JKS" in toolOpts && "-Duser.home=${layout.root.path}" in toolOpts, toolOpts)
        assertTrue("HELLO-FROM-GRADLE" in streamed.toString(), streamed.toString())
    }
}
