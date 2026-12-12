package app.mcreatormobile.gradle

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ToolchainPatchTest {
    @Test fun foojayIsRemovedFromSettings() {
        val s = "plugins {\n    id 'org.gradle.toolchains.foojay-resolver-convention' version '1.0.0'\n}\n\nrootProject.name = 'x'\n"
        val p = BuildCompatibility.patchSettingsScript(s)
        assertFalse("foojay" in p); assertTrue("rootProject.name" in p)
    }

    @Test fun toolchainManagementBlockIsRemoved() {
        val s = "pluginManagement { }\ntoolchainManagement {\n  jvm {\n    javaRepositories {\n      repository('foojay') { resolverClass = X }\n    }\n  }\n}\nrootProject.name = 'x'\n"
        val p = BuildCompatibility.patchSettingsScript(s)
        assertFalse("toolchainManagement" in p); assertTrue("pluginManagement" in p && "rootProject.name" in p)
    }

    @Test fun untouchedWhenNothingToRemove() { val s = "rootProject.name = 'x'\n"; assertEquals(s, BuildCompatibility.patchSettingsScript(s)) }

    @Test fun userPropertiesBlockIsReplacedNotDuplicated() {
        val props = BuildCompatibility.toolchainProperties("/data/jdk21")
        val once = GradleUserProperties.render("org.gradle.caching=true\n", props)
        val twice = GradleUserProperties.render(once, props.plus("org.gradle.java.installations.paths" to "/data/jdk17"))
        assertTrue("org.gradle.caching=true" in twice)
        assertEquals(1, Regex("installations.paths").findAll(twice).count())
        assertTrue("/data/jdk17" in twice && "/data/jdk21" !in twice)
        assertTrue("auto-download=false" in twice)
    }

    @Test fun everyInstalledJdkIsOffered() {
        val v = BuildCompatibility.toolchainProperties("/j/17", listOf("/j/21", "/j/17", "/j/25")).getValue("org.gradle.java.installations.paths")
        assertEquals("/j/17,/j/21,/j/25", v)
    }
}
