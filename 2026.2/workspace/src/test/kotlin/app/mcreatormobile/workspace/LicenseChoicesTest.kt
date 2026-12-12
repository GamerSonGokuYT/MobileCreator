package app.mcreatormobile.workspace

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LicenseChoicesTest {
    @Test fun choicesAreUniqueAndIncludeTheCommonOnes() {
        assertEquals(LicenseChoices.all.size, LicenseChoices.all.toSet().size)
        listOf("MIT", "AFL-3.0", "GPL-3.0", "All Rights Reserved").forEach { assertTrue(it in LicenseChoices.all, it) }
        assertTrue(LicenseChoices.all.none { it.contains('"') || it.contains('\n') })
    }
}
