package app.mcreatormobile.workspace.codegen.ftl

import freemarker.cache.FileTemplateLoader
import freemarker.cache.MultiTemplateLoader
import freemarker.core.Environment
import freemarker.template.Configuration
import freemarker.template.TemplateDirectiveBody
import freemarker.template.TemplateDirectiveModel
import freemarker.template.TemplateModel
import freemarker.template.TemplateExceptionHandler
import java.io.File
import java.io.StringWriter
import java.io.Writer

/** `<@javacompress>`: renders its body and drops lines that are empty after rendering. */
object JavaCompress : TemplateDirectiveModel {
    override fun execute(env: Environment, params: MutableMap<Any?, Any?>?, loopVars: Array<out TemplateModel>?, body: TemplateDirectiveBody?) {
        if (body == null) return
        val sw = StringWriter()
        body.render(sw)
        val text = sw.toString().lines().filter { it.isNotBlank() }.joinToString("\n")
        env.out.write(if (text.isEmpty()) "" else text + "\n")
    }
}

/**
 * Runs a generator plugin's own FreeMarker templates. [templateRoots] are searched in order; a generator
 * contributes its `templates` and `utils` folders (and those of the generators it imports). This mirrors how
 * the generators resolve includes such as `<#include "../procedures.java.ftl">` from `templates/item/...`.
 */
class TemplateEngine(templateRoots: List<File>) {
    private val cfg = Configuration(Configuration.VERSION_2_3_33).apply {
        templateLoader = MultiTemplateLoader(templateRoots.filter { it.isDirectory }.map { FileTemplateLoader(it) }.toTypedArray())
        objectWrapper = ReflectiveWrapper
        defaultEncoding = "UTF-8"
        // Generated source must not depend on the device language: 1561 and 0.5, never "1.561" or "0,5".
        locale = java.util.Locale.ROOT
        numberFormat = "computer"
        booleanFormat = "c"
        templateExceptionHandler = TemplateExceptionHandler.RETHROW_HANDLER
        // Plugin templates are untrusted: no `?new` (it can instantiate freemarker.template.utility.Execute and run
        // shell commands) and no `?api` (raw access to wrapped Java objects).
        newBuiltinClassResolver = freemarker.core.TemplateClassResolver.ALLOWS_NOTHING_RESOLVER
        setAPIBuiltinEnabled(false)
        logTemplateExceptions = false
        wrapUncheckedExceptions = true
        setSharedVariable("javacompress", JavaCompress)
    }

    companion object {
        private val cache = java.util.concurrent.ConcurrentHashMap<List<String>, TemplateEngine>()

        /**
         * One engine per set of template folders, kept for the life of the app: FreeMarker keeps the parsed templates inside it,
         * so the second generation pass and every later build skip parsing hundreds of templates again. Changed template files are picked up.
         */
        fun shared(roots: List<File>): TemplateEngine =
            cache.getOrPut(roots.filter { it.isDirectory }.map { it.absolutePath }) { TemplateEngine(roots) }

        fun clearShared() = cache.clear()
    }

    fun render(template: String, model: Map<String, Any?>): String {
        val out = StringWriter()
        render(template, model, out)
        return out.toString()
    }

    /** Renders template source that lives outside the template folders, with includes resolved from the template root. */
    fun renderSource(name: String, source: String, model: Map<String, Any?>): String {
        val out = StringWriter()
        freemarker.template.Template(name, source, cfg).process(HashMap<String, Any?>(model), out)
        return out.toString()
    }

    fun evaluateBoolean(expression: String, model: Map<String, Any?>): Boolean {
        val t = freemarker.template.Template("condition", "<#if $expression>true<#else>false</#if>", cfg)
        val out = StringWriter()
        t.process(HashMap(model), out)
        return out.toString().trim() == "true"
    }

    fun render(template: String, model: Map<String, Any?>, out: Writer) {
        val t = cfg.getTemplate(template)
        val data = HashMap<String, Any?>(model)
        t.process(data, out)
    }
}
