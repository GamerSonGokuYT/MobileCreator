package app.mcreatormobile.workspace.codegen.ftl

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Plugin templates are untrusted input: they must not be able to run code, whatever FreeMarker feature they use. */
class TemplateSecurityTest {
    private val engine = TemplateEngine(listOf(Files.createTempDirectory("tpl").toFile()))

    private fun render(src: String, model: Map<String, Any?> = emptyMap()) = engine.renderSource("t.ftl", src, model)

    @Test fun newBuiltinCannotInstantiateAnything() {
        // The classic FreeMarker RCE: instantiate Execute and run a shell command.
        val e = assertFailsWith<Exception> { render("\${\"freemarker.template.utility.Execute\"?new()(\"id\")}") }
        assertTrue(generateSequence<Throwable>(e) { it.cause }.any { it.message.orEmpty().contains("resolv", true) || it.message.orEmpty().contains("not allowed", true) }, e.toString())
        assertFailsWith<Exception> { render("\${\"freemarker.template.utility.ObjectConstructor\"?new()(\"java.lang.ProcessBuilder\", \"id\")}") }
    }

    @Test fun apiBuiltinIsDisabled() {
        assertFailsWith<Exception> { render("\${e?api.getClass()}", mapOf("e" to MapEntry("a", "b"))) }
    }

    @Test fun reflectionEntryPointsOnModelObjectsAreRefused() {
        val m = mapOf("e" to MapEntry("a", "b"))
        assertFailsWith<Exception> { render("\${e.class}", m) }
        assertFailsWith<Exception> { render("\${e.getClass()}", m) }
        assertFailsWith<Exception> { render("\${e.class.classLoader}", m) }
    }

    @Test fun objectsOutsideTheDataModelAreRefused() {
        assertFailsWith<Exception> { render("\${d.time}", mapOf("d" to java.util.Date())) }
        assertFailsWith<Exception> { render("\${r.exec('id')}", mapOf("r" to Runtime.getRuntime())) }
    }

    @Test fun ordinaryTemplatesStillWork() {
        assertEquals("a=b", render("\${e.key}=\${e.value}", mapOf("e" to MapEntry("a", "b"))).trim())
        assertEquals("X", render("<#if s.startsWith('a')>X</#if>", mapOf("s" to "abc")).trim())
    }
}
