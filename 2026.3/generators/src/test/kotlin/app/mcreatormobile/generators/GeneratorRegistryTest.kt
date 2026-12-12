package app.mcreatormobile.generators

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class GeneratorRegistryTest {
    @Test fun builtInHasBothTargetsWithIndependentConfig() {
        val r = GeneratorRegistry.builtIn()
        val a = r.require("neoforge-26.3")
        val b = r.require("neoforge-1.21.1")
        assertEquals(GeneratorOrigin.OFFICIAL_BUILTIN, a.origin)
        assertEquals(GeneratorOrigin.OFFICIAL_BUILTIN, b.origin)
        assertEquals(25, a.javaVersion)
        assertEquals(21, b.javaVersion)
        assertNull(r.find("nope"))
        assertEquals("neoforge-1.21.1", r.require("neoforge-1.21.8").id)
        assertNotNull(r.find("neoforge-1.21.1"))
        // the removed 26.1.2 generator is not offered; a workspace that used it moves to 26.3
        assertEquals("neoforge-26.3", r.require("neoforge-26.1.2").id)
    }

    @Test fun neoForge263IsSeparateAndConfiguredFromThePlugin() {
        val r = GeneratorRegistry.builtIn()
        val c = r.require("neoforge-26.3")
        assertEquals("26.3", c.minecraftVersion)
        assertEquals(25, c.javaVersion)
        assertEquals("9.8.2", c.gradleVersion)
        assertEquals("26.3.0.99", c.loaderVersion)
        assertEquals(setOf("neoforge-26.3", "neoforge-1.21.1"), r.all.map { it.id }.toSet())
    }
}
