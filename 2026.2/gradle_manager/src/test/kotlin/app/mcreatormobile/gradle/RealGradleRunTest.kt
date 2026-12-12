package app.mcreatormobile.gradle

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Runs [BuildRunner] with a real Gradle and a real JDK (offline, tiny Java project), so the command line, the Gradle user home
 * properties and the toolchain handling are checked against the real tools and not against fakes.
 * Runs only when MCREATOR_REAL_GRADLE_HOME (an unpacked Gradle) and MCREATOR_REAL_JDK (a JDK home) are set.
 */
class RealGradleRunTest {
    private fun setup(): Triple<RuntimeLayout, BuildRunner, File>? {
        val gradleHome = System.getenv("MCREATOR_REAL_GRADLE_HOME")?.let(::File)?.takeIf { it.isDirectory } ?: return null
        val jdk = System.getenv("MCREATOR_REAL_JDK")?.let(::File)?.takeIf { File(it, "bin/java").isFile } ?: return null
        val major = Regex("gradle-(\\d+\\.\\d+(?:\\.\\d+)?)").find(gradleHome.name)?.groupValues?.get(1) ?: return null
        val layout = RuntimeLayout(Files.createTempDirectory("real").toFile()).also { it.ensureDirs() }
        val jlink = File(layout.prefix, "lib/jvm/jdk"); jlink.parentFile.mkdirs(); Files.createSymbolicLink(jlink.toPath(), jdk.toPath())
        layout.javaStateFile(21).writeText("lib/jvm/jdk")
        layout.gradleHome(major).parentFile.mkdirs(); Files.createSymbolicLink(layout.gradleHome(major).toPath(), gradleHome.toPath())
        layout.gradleStateFile(major).writeText("ok")
        val java = JavaRuntimeManager(layout, HttpDownloader(), SystemProcessRunner(), RuntimeArchitecture.ARM64)
        val gradle = GradleDistManager(layout, HttpDownloader(), SystemProcessRunner(), java, hostJavaMajor = 21)
        val runner = BuildRunner(layout, java, gradle, offline = true, heapMb = 512, detailedLogs = false)
        val project = Files.createTempDirectory("proj").toFile()
        File(project, "settings.gradle").writeText("rootProject.name = 't'\n")
        File(project, "src/main/java/a").mkdirs(); File(project, "src/main/java/a/A.java").writeText("package a; public class A {}\n")
        return Triple(layout, runner, project).also { System.setProperty("real.gradle.version", major) }
    }

    @Test fun toolchainMatchingTheInstalledJdkBuilds() {
        val (layout, runner, project) = setup() ?: return
        File(project, "build.gradle").writeText("plugins { id 'java' }\njava.toolchain.languageVersion = JavaLanguageVersion.of(21)\n")
        val r = runner.prepareDependencies(project, 21, System.getProperty("real.gradle.version"), 300_000)
        assertTrue(r is BuildResult.Success, (r as? BuildResult.Failure)?.log.orEmpty().takeLast(1500))
        assertTrue(File(project, "build/classes/java/main/a/A.class").isFile)
        val props = File(layout.gradleUserHome, "gradle.properties").readText()
        assertTrue("installations.auto-download=false" in props && "installations.paths=" in props)
    }

    @Test fun otherJavaVersionFailsFastWithoutTryingToDownload() {
        val (_, runner, project) = setup() ?: return
        File(project, "build.gradle").writeText("plugins { id 'java' }\njava.toolchain.languageVersion = JavaLanguageVersion.of(17)\n")
        val r = runner.prepareDependencies(project, 21, System.getProperty("real.gradle.version"), 300_000)
        assertTrue(r is BuildResult.Failure)
        val log = (r as BuildResult.Failure).log
        assertTrue("auto-provisioning is not enabled" in log, log.takeLast(1500))
        assertFalse("download repositories have not been configured" in log)
        assertEquals(DiagnosisKind.JAVA_VERSION, BuildDiagnosis.diagnose(log).first().kind)
    }

    @Test fun compileClasspathIsWrittenEvenWhenCompilationFails() {
        val (layout, runner, project) = setup() ?: return
        // a library jar and a source file that cannot compile (missing import), as in the first pass of a real build
        val lib = File(project, "libs/lib.jar"); lib.parentFile.mkdirs()
        java.util.zip.ZipOutputStream(lib.outputStream()).use { z -> z.putNextEntry(java.util.zip.ZipEntry("x/y/Thing.class")); z.closeEntry() }
        File(project, "build.gradle").writeText("plugins { id 'java' }\njava.toolchain.languageVersion = JavaLanguageVersion.of(21)\ndependencies { implementation files('libs/lib.jar') }\n")
        File(project, "src/main/java/a/B.java").writeText("package a; public class B { Missing m; }\n")
        val r = runner.prepareDependencies(project, 21, System.getProperty("real.gradle.version"), 300_000)
        assertTrue(r is BuildResult.Failure, "the compile must fail")
        val cp = BuildRunner.readClasspath(project)
        assertTrue(cp.any { it.name == "lib.jar" }, cp.toString() + (r as BuildResult.Failure).log.takeLast(800))
        assertTrue(BuildRunner.classpathValid(project))
        File(project, "build.gradle").appendText("// changed\n")
        assertTrue(!BuildRunner.classpathValid(project), "a changed build file invalidates the captured classpath")
        // the classpath alone can be read again without compiling
        val again = runner.captureClasspath(project, 21, System.getProperty("real.gradle.version"), 300_000)
        assertTrue(again is BuildResult.Success, (again as? BuildResult.Failure)?.log.orEmpty().takeLast(800))
        assertTrue(BuildRunner.classpathValid(project))
    }
}
