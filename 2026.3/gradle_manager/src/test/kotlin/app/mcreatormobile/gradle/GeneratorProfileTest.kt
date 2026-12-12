package app.mcreatormobile.gradle

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GeneratorProfileTest {
    @Test fun profilesAreDetectedFromTheGeneratorId() {
        val cases = listOf(
            Triple("forge-1.18.2", 17, "7.6.4"), Triple("forge-1.19.2", 17, "7.6.4"), Triple("forge-1.19.4", 17, "7.6.4"), Triple("forge-1.20.1", 17, "8.8"),
            Triple("neoforge-1.21.1", 21, "8.14.3"), Triple("neoforge-1.21.8", 21, "8.14.3"), Triple("neoforge-26.1.2", 25, "9.7.0"), Triple("neoforge-26.2", 25, "9.7.0"),
            Triple("fabric-1.20.1", 17, "8.8"), Triple("fabric-1.21.11", 21, "8.14.3"), Triple("fabric-26.2", 25, "9.7.0"),
        )
        for ((id, java, gradle) in cases) {
            val p = GeneratorProfiles.detect(id)
            assertEquals(java, p.java, id); assertEquals(gradle, p.fallbackGradle, id)
            assertEquals(id.substringAfter('-'), p.minecraft, id)
        }
        assertEquals(ModLoader.FORGE, GeneratorProfiles.detect("forge-1.20.1").loader)
        assertEquals(ModLoader.NEOFORGE, GeneratorProfiles.detect("neoforge-1.21.1").loader)
        assertEquals(ModLoader.FABRIC, GeneratorProfiles.detect("fabric-26.1.2").loader)
        assertTrue(GeneratorProfiles.detect("forge-1.20.1").timeoutMs > GeneratorProfiles.detect("fabric-1.20.1").timeoutMs)
    }

    @Test fun profileDecidesGradleOnlyWhenTheGeneratorDeclaresNone() {
        val old = GeneratorProfiles.detect("forge-1.19.2")
        assertEquals("7.6.4", BuildCompatibility.resolve("1.19.2", null, null, old).gradle)
        assertEquals("7.4.2", BuildCompatibility.resolve("1.19.2", 17, "7.4.2", old).gradle)
        val r = BuildCompatibility.resolve("26.2", null, null, GeneratorProfiles.detect("fabric-26.2"))
        assertEquals(25, r.java); assertEquals("9.7.0", r.gradle)
        assertTrue(r.notes.any { it.startsWith("Profile:") })
    }
}
