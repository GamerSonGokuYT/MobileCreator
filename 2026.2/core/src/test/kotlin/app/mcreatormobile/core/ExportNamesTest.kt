package app.mcreatormobile.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ExportNamesTest {
    @Test fun keepsReadableNames() { assertEquals("My Cool Mod", ExportNames.modFolder("My Cool Mod", "coolmod")) }
    @Test fun removesPathCharacters() {
        val n = ExportNames.modFolder("../a/b:c*?", "x")
        assertTrue('/' !in n && ':' !in n && '*' !in n && !n.startsWith("."), n)
    }
    @Test fun fallsBackToModIdAndLimitsLength() {
        assertEquals("coolmod", ExportNames.modFolder("  ...  ", "coolmod"))
        assertEquals("mod", ExportNames.modFolder("", ""))
        assertTrue(ExportNames.modFolder("x".repeat(300), "id").length <= 64)
        assertEquals("Türkçe Mod", ExportNames.modFolder("Türkçe Mod", "id"))
    }
}
