package app.mcreatormobile.gradle

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BuildCompatibilityTest {
    @Test fun readsEveryBuildScriptStyle() {
        assertEquals(17, BuildCompatibility.declaredJava("java.toolchain.languageVersion = JavaLanguageVersion.of(17)", null))
        assertEquals(25, BuildCompatibility.declaredJava("it.options.release = 25\nsourceCompatibility = JavaVersion.VERSION_25", null))
        assertEquals(21, BuildCompatibility.declaredJava("tasks.withType(JavaCompile) { options.release.set(21) }", null))
        assertEquals(21, BuildCompatibility.declaredJava("sourceCompatibility = '21'", null))
        assertEquals(21, BuildCompatibility.declaredJava("// nothing", "java_version=21"))
        assertEquals(null, BuildCompatibility.declaredJava("plugins { id 'x' }", ""))
        assertEquals("9.7.0", BuildCompatibility.declaredGradle("distributionUrl=https\\://services.gradle.org/distributions/gradle-9.7.0-bin.zip"))
    }

    @Test fun javaFollowsMinecraftNotTheGeneratorsGuess() {
        // Minecraft 1.20.1 is built with Java 17 even when a generator declares 21
        val a = BuildCompatibility.resolve("1.20.1", 21, "8.14.3")
        assertEquals(17, a.java); assertTrue(a.notes.any { "needs".contains("needs") && "17" in it })
        assertEquals(21, BuildCompatibility.resolve("1.21.4", 17, "8.14.3").java)
        assertEquals(21, BuildCompatibility.resolve("1.21.4", 25, "8.14.3").java)
        assertEquals(25, BuildCompatibility.resolve("26.1.2", null, "9.7.0").java)
        assertEquals(17, BuildCompatibility.resolve("1.20.4", null, null).java)
        assertEquals(21, BuildCompatibility.resolve("1.20.6", null, null).java)
    }

    @Test fun gradleIsChosenWhenMissingOrTooOldForJava() {
        assertEquals("8.14.3", BuildCompatibility.resolve("1.21.1", 21, null).gradle)
        assertEquals("9.7.0", BuildCompatibility.resolve("26.1.2", 25, null).gradle)
        assertEquals("9.7.0", BuildCompatibility.resolve("26.1.2", 25, "8.10").gradle)
        assertEquals("9.6.1", BuildCompatibility.resolve("1.20.1", 17, "9.6.1").gradle)
        assertTrue(BuildCompatibility.resolve("1.21.1", 21, null).notes.any { "Gradle" in it })
    }

    @Test fun buildScriptIsPatchedToTheChosenJava() {
        val s = "java.toolchain.languageVersion = JavaLanguageVersion.of(21)\nit.options.release = 21\nsourceCompatibility = JavaVersion.VERSION_21\n"
        val p = BuildCompatibility.patchBuildScript(s, 17)
        assertTrue("JavaLanguageVersion.of(17)" in p && "release = 17" in p && "VERSION_17" in p && "21" !in p, p)
    }
}
