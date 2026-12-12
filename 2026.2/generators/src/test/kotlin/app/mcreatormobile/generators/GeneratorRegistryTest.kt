package app.mcreatormobile.generators

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class GeneratorRegistryTest {
    @Test fun builtInHasBothTargetsWithIndependentConfig() {
        val r = GeneratorRegistry.builtIn()
        val a = r.require("neoforge-26.1.2")
        val b = r.require("neoforge-1.21.1")
        assertEquals(GeneratorOrigin.OFFICIAL_BUILTIN, a.origin)
        assertEquals(GeneratorOrigin.OFFICIAL_BUILTIN, b.origin)
        assertEquals(25, a.javaVersion)
        assertEquals(21, b.javaVersion)
        assertNull(r.find("nope"))
        assertEquals("neoforge-1.21.1", r.require("neoforge-1.21.8").id)
        assertNotNull(r.find("neoforge-1.21.1"))
    }
}
