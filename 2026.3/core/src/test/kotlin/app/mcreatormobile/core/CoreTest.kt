package app.mcreatormobile.core

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CoreTest {
    @Test fun modIdRules() {
        assertTrue(Validation.isValidModId("my_mod"))
        assertFalse(Validation.isValidModId("My_Mod"))
        assertFalse(Validation.isValidModId("1mod"))
        assertFalse(Validation.isValidModId("minecraft"))
        assertFalse(Validation.isValidModId("a"))
    }

    @Test fun packageRules() {
        assertTrue(Validation.isValidPackage("com.example.mymod"))
        assertFalse(Validation.isValidPackage("mymod"))
        assertFalse(Validation.isValidPackage("com.class.x"))
        assertFalse(Validation.isValidPackage("Com.Example"))
    }

    @Test fun suggestModId() {
        assertEquals("my_cool_mod", Validation.suggestModId("My Cool Mod!"))
        assertEquals("mod_123", Validation.suggestModId("123"))
        assertEquals("", Validation.suggestModId("!!!"))
    }

    @Test fun atomicRecoveryFromCorruptFile() {
        val dir = Files.createTempDirectory("af").toFile()
        val f = dir.resolve("x.txt")
        AtomicFiles.writeText(f, "1")
        AtomicFiles.writeText(f, "2")           // .bak now holds "1"
        f.writeText("")                          // simulate corruption
        val v = AtomicFiles.readWithRecovery(f) { it.also { s -> require(s.isNotEmpty()) } }
        assertEquals("1", v)
        assertEquals("1", f.readText())
    }

    @Test fun settingsPersistAndSurviveCorruption() {
        val dir = Files.createTempDirectory("st").toFile()
        val file = dir.resolve("settings.json")
        val store = SettingsStore(file)
        store.update { it.copy(themeMode = ThemeMode.AMOLED, languageTag = "tr") }
        store.update { it.copy(autoSave = false) }
        assertEquals(ThemeMode.AMOLED, SettingsStore(file).settings.value.themeMode)
        file.writeText("{broken")
        val reloaded = SettingsStore(file).settings.value
        assertEquals("tr", reloaded.languageTag)   // recovered from .bak
    }
}
