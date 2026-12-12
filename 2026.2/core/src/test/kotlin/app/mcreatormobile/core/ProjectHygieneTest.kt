package app.mcreatormobile.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/** Checks the repository files that publishing depends on. Skipped (fails loudly) when the project root cannot be found. */
class ProjectHygieneTest {
    private val root: File = listOf(System.getenv("MC_PROJECT_ROOT"), "..", ".").filterNotNull().map(::File).first { File(it, "settings.gradle.kts").isFile }
    private fun text(p: String) = File(root, p).readText()

    @Test fun applicationClassIsRenamedEverywhere() {
        assertTrue(File(root, "app/src/main/kotlin/app/mcreatormobile/MobileCreatorApp.kt").isFile)
        assertTrue(!File(root, "app/src/main/kotlin/app/mcreatormobile/MCreatorApp.kt").exists())
        assertTrue(text("app/src/main/AndroidManifest.xml").contains("android:name=\".MobileCreatorApp\""))
        assertTrue(text("settings.gradle.kts").contains("rootProject.name = \"MobileCreator\""))
        root.walkTopDown().filter { it.extension == "kt" && !it.path.contains("/build/") && it.name != "ProjectHygieneTest.kt" }.forEach { assertTrue(!Regex("\\bMCreatorApp\\b").containsMatchIn(it.readText()), it.path) }
    }

    @Test fun legalNoticeExistsInEnglishAndTurkish() {
        assertTrue(text("app/src/main/res/values/strings.xml").contains("not affiliated with, endorsed by, or associated with Pylo or the official MCreator project. Minecraft is a trademark of Mojang Studios."))
        assertTrue(text("app/src/main/res/values-tr/strings.xml").contains("Pylo veya resmi MCreator projesi ile hiçbir bağlantısı yoktur."))
        assertTrue(text("README.md").lines().take(8).joinToString("\n").contains("Pylo"))
    }

    @Test fun licensesAreDeclaredAndAssetsDocumented() {
        assertTrue(text("LICENSE").contains("AFL-3.0") && text("LICENSE").contains("External Deployment") && text("LICENSE").contains("Lawrence Rosen"))
        assertTrue(text("LICENSES/GPL-3.0.txt").contains("Version 3, 29 June 2007"))
        assertTrue(text("LICENSES/MIT.txt").startsWith("MIT License"))
        val a = text("ASSETS_LICENSE.md")
        listOf("texture_pack.zip", "generator-1.21.1.zip", "generator-26.1.x.zip", "MIT", "GPL-3.0", "AFL-3.0").forEach { assertTrue(a.contains(it), it) }
        assertTrue(File(root, "THIRD_PARTY_NOTICES.md").isFile)
    }

    @Test fun fdroidMetadataAndGitignore() {
        for (l in listOf("en-US", "tr-TR")) {
            assertTrue(text("fastlane/metadata/android/$l/title.txt").trim() == "Mobile Creator")
            assertTrue(text("fastlane/metadata/android/$l/short_description.txt").trim().length in 10..80)
            assertTrue(text("fastlane/metadata/android/$l/full_description.txt").length > 500)
        }
        val g = text(".gitignore").lines()
        listOf("local.properties", "*.jks", "*.keystore", ".gradle/", "**/build/", "!gradle/wrapper/gradle-wrapper.jar").forEach { assertTrue(it in g, it) }
        assertTrue(File(root, "gradle/wrapper/gradle-wrapper.jar").isFile)
    }

    @Test fun exportFolderIsMobileCreator() {
        assertTrue(text("app/src/main/kotlin/app/mcreatormobile/ui/workspace/BuildViewModel.kt").let { it.contains("/MobileCreator/\" + modFolder") && it.contains("ExportNames.modFolder") })
    }

    /** Secrets can exist in a developer's own checkout (local.properties, a signing key); what matters is that git ignores them. */
    @Test fun secretFilesAreIgnoredByGit() {
        val g = text(".gitignore").lines()
        listOf("local.properties", "*.jks", "*.keystore", "*.p12", "keystore.properties", ".env").forEach { assertTrue(it in g, it) }
    }

    @Test fun versionIs2026_2() {
        val g = text("app/build.gradle.kts")
        assertTrue(g.contains("versionName = \"2026.2\""))
        assertTrue(Regex("versionCode = (\\d+)").find(g)!!.groupValues[1].toInt() >= 2)
    }
}
