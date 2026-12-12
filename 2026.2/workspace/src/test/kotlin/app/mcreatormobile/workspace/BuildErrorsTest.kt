package app.mcreatormobile.workspace

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BuildErrorsTest {
    @Test fun errorsAreTiedToTheirElements() {
        val log = """
            > Task :compileJava FAILED
            /build/src/main/java/net/x/block/RubyBlockBlock.java:12: error: cannot find symbol
            /build/src/main/java/net/x/block/RubyBlockBlock.java:12: error: cannot find symbol
            /build/src/main/java/net/x/world/dimension/RubyRealmPortalBlock.java:40: error: incompatible types: int cannot be converted to String
            /build/src/main/java/net/x/Other.java:3: error: ';' expected
        """.trimIndent()
        val r = BuildErrors.parse(log, listOf("ruby", "ruby_block", "ruby_realm"))
        assertEquals(3, r.size, r.toString())
        assertEquals("ruby_block", r[0].element)
        assertEquals("ruby_realm", r[1].element)
        assertTrue(r[2].element == null && r[2].line == 3)
    }
}
