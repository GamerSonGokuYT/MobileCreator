package app.mcreatormobile.gradle

import java.io.File
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * Runs the real `gradle help` over the settings script of every sample generator after [BuildCompatibility.patchSettingsScript].
 * Only runs when MCREATOR_SAMPLE_PLUGINS points to unpacked generator plugins and MCREATOR_GRADLE names a Gradle launcher script.
 */
class SettingsScriptsGradleTest {
    @Test fun patchedSettingsScriptsStillConfigure() {
        val roots = System.getenv("MCREATOR_SAMPLE_PLUGINS")?.let(::File)?.takeIf { it.isDirectory } ?: return
        val gradle = System.getenv("MCREATOR_GRADLE")?.let(::File)?.takeIf { it.isFile } ?: return
        val scripts = roots.walkTopDown().filter { it.isFile && it.name == "settings.gradle" && it.parentFile.name == "workspacebase" }.toList()
        val failures = ArrayList<String>()
        val home = Files.createTempDirectory("guh").toFile()
        for (s in scripts.take(40)) {
            val dir = Files.createTempDirectory("st").toFile()
            val patched = BuildCompatibility.patchSettingsScript(s.readText())
            assertFalse("foojay" in patched, s.path)
            File(dir, "settings.gradle").writeText(patched)
            val p = ProcessBuilder(gradle.path, "--offline", "--no-daemon", "-q", "help", "-Dorg.gradle.native=false").directory(dir)
                .redirectErrorStream(true).also { it.environment()["GRADLE_USER_HOME"] = home.path }.start()
            val out = p.inputStream.bufferedReader().readText()
            if (!p.waitFor(240, TimeUnit.SECONDS) || p.exitValue() != 0) failures += "${s.parentFile.parentFile.name}: ${out.lines().filter { it.isNotBlank() && "Picked up" !in it }.take(4)}"
            dir.deleteRecursively()
        }
        assertEquals(emptyList<String>(), failures)
        home.deleteRecursively()
    }
}
