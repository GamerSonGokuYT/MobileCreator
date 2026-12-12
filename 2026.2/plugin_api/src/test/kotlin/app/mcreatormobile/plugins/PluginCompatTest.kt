package app.mcreatormobile.plugins

import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PluginCompatTest {
    private fun zip(vararg files: Pair<String, String>): File {
        val f = Files.createTempFile("plugin", ".zip").toFile()
        ZipOutputStream(f.outputStream()).use { z -> for ((n, c) in files) { z.putNextEntry(ZipEntry(n)); z.write(c.toByteArray()); z.closeEntry() } }
        return f
    }
    private fun zipDir(dir: File): File {
        val f = Files.createTempFile("plugin", ".zip").toFile()
        ZipOutputStream(f.outputStream()).use { z ->
            dir.walkTopDown().filter { it.isFile }.forEach { z.putNextEntry(ZipEntry(it.relativeTo(dir).path.replace('\\', '/'))); z.write(it.readBytes()); z.closeEntry() }
        }
        return f
    }
    private fun mgr() = PluginManager(Files.createTempDirectory("plugins").toFile())
    private fun codes(r: CompatReport) = r.findings.map { it.code }

    private fun genYaml(imports: List<String> = emptyList()) = "name: Test @minecraft\nbuildfileversion: 1.0\n" +
        (if (imports.isNotEmpty()) "import:\n" + imports.joinToString("") { "  - $it\n" } else "")

    private fun plugin(id: String, extraJson: String = "", vararg files: Pair<String, String>) =
        zip("plugin.json" to """{"id":"$id","supportedversions":[2026002],"info":{"name":"$id"}$extraJson}""", *files)

    @Test fun manifestReadsDependenciesJavaPluginAndInfo() {
        val m = PluginManifest.parse("""{"id":"x","dependencies":["a","b"],"javaplugin":"pkg.Main","info":{"name":"X","credits":"c","updateJSONURL":"https://e/u.json","pluginPageID":42}}""")
        assertEquals(listOf("a", "b"), m.dependencies); assertEquals("pkg.Main", m.javaPlugin)
        assertEquals("c", m.credits); assertEquals("https://e/u.json", m.updateUrl); assertEquals(42L, m.pluginPageId)
        assertTrue(PluginManifest.parse("""{"id":"y"}""").dependencies.isEmpty())
    }

    @Test fun importListIsReadWithExcludes() {
        val yaml = "name: F\nimport:\n  - datapack-1\n  - neoforge-1:\n    exclude:\n      - procedures\n      - triggers\n\ngradle:\n  x: y\n"
        assertEquals(listOf("datapack-1", "neoforge-1"), GeneratorYaml.imports(yaml))
        assertEquals(emptyList(), GeneratorYaml.imports("name: F\n"))
    }

    @Test fun pluginWithMissingDependencyStaysInactiveUntilItIsInstalled() {
        val m = mgr()
        val gen = arrayOf("neoforge-1.21.8/generator.yaml" to genYaml(), "neoforge-1.21.8/templates/a.ftl" to "x")
        val report = run { m.analyze(plugin("child", ""","dependencies":["base"]""", *gen)) }
        assertTrue("DEPENDENCY_MISSING" in report.findings.map { it.code })
        m.install(plugin("child", ""","dependencies":["base"]""", *gen))
        assertEquals(listOf("base"), m.list().single().missingDependencies)
        assertFalse(m.list().single().active)
        assertTrue(m.enabledGeneratorDescriptors().isEmpty())
        m.install(plugin("base"))
        assertTrue(m.list().all { it.active }, m.list().toString())
        assertEquals(1, m.enabledGeneratorDescriptors().size)
        m.setEnabled("base", false) // child now lacks an active dependency again
        assertFalse(m.list().first { it.id == "child" }.active)
        assertTrue(m.enabledGeneratorDescriptors().isEmpty())
    }

    @Test fun dependencyChainsAndMcreatorBuiltinsResolve() {
        val m = mgr()
        m.install(plugin("a", ""","dependencies":["b","core"]"""))
        m.install(plugin("b", ""","dependencies":["c"]"""))
        assertTrue(m.list().none { it.active })
        m.install(plugin("c"))
        assertTrue(m.list().all { it.active })
    }

    @Test fun javaPluginsAreReportedAndNeverLoaded() {
        val m = mgr()
        val z = plugin("jp", ""","javaplugin":"com.x.Main"""", "lib/x.jar" to "not really a jar")
        val r = m.analyze(z)
        assertTrue(r.hasJavaCode); assertTrue("JAVA_PLUGIN" in r.findings.map { it.code }); assertTrue("JAVA_CODE" in r.findings.map { it.code })
        m.install(z)
        val doc = PluginDoctor(m).inspect("jp")
        assertTrue("JAVA_PLUGIN" in codes(doc) && "JAVA_CODE" in codes(doc))
        assertTrue(doc.usable) // reported, not blocking: data files remain usable
    }

    @Test fun incompatibleVersionIsABlocker() {
        val r = mgr().analyze(zip("plugin.json" to """{"id":"old","supportedversions":[2024001],"info":{"name":"o"}}"""))
        assertEquals(Severity.BLOCKER, r.findings.first { it.code == "VERSION_INCOMPATIBLE" }.severity)
    }

    @Test fun doctorChecksImportsTemplatesAndUnsupportedApis() {
        val m = mgr()
        m.install(plugin("g", "",
            "neoforge-1.21.8/generator.yaml" to genYaml(listOf("datapack-1.21.8")),
            "neoforge-1.21.8/templates/ok.java.ftl" to "class \${name} {}",
            "neoforge-1.21.8/templates/bad.java.ftl" to "<#if x>unclosed",
            "neoforge-1.21.8/templates/evil.java.ftl" to "\${\"freemarker.template.utility.Execute\"?new()(\"id\")}",
            "neoforge-1.21.8/item.definition.yaml" to "templates: []\n",
            "neoforge-1.21.8/boss.definition.yaml" to "templates: []\n",
            "ui/panel.json" to "{}", "procedures/p.json" to "{}"))
        val r = PluginDoctor(m, setOf("item")).inspect("g")
        val c = codes(r)
        assertTrue("IMPORT_MISSING" in c, c.toString()); assertFalse(r.usable)
        assertTrue("TEMPLATE_SYNTAX" in c, c.toString())
        assertTrue("TEMPLATE_API_UNSUPPORTED" in c, c.toString())
        assertTrue("NO_WORKSPACEBASE" in c)
        assertTrue(r.findings.first { it.code == "ELEMENTS_UNSUPPORTED" }.message.contains("boss"))
        assertTrue(r.findings.first { it.code == "FOLDERS_UNUSED" }.message.let { "ui" in it && "procedures" in it })

        m.install(plugin("dp", "", "datapack-1.21.8/generator.yaml" to "name: dp\n", "datapack-1.21.8/templates/a.ftl" to "x"))
        val r2 = PluginDoctor(m, setOf("item")).inspect("g")
        assertFalse("IMPORT_MISSING" in codes(r2), codes(r2).toString())
    }

    @Test fun cleanGeneratorProducesNoWarnings() {
        val m = mgr()
        m.install(plugin("clean", "",
            "forge-1.20.1/generator.yaml" to genYaml(),
            "forge-1.20.1/templates/a.ftl" to "<#list items as i>\${i}</#list>",
            "forge-1.20.1/workspacebase/build.gradle" to "plugins { id 'net.minecraftforge.gradle' version '6.0.+' }\njava { toolchain.languageVersion = JavaLanguageVersion.of(17) }\n",
            "forge-1.20.1/workspacebase/gradle/wrapper/gradle-wrapper.properties" to "distributionUrl=https\\://services.gradle.org/distributions/gradle-8.8-bin.zip\n"))
        val r = PluginDoctor(m).inspect("clean")
        assertTrue(r.usable); assertTrue(r.findings.none { it.severity != Severity.INFO }, r.findings.toString())
        assertTrue("TEMPLATES_OK" in codes(r))
    }

    /** With real MCreator generator plugins (set MCREATOR_SAMPLE_PLUGINS to the folder that holds them). */
    @Test fun realGeneratorPluginsIfProvided() {
        val dir = System.getenv("MCREATOR_SAMPLE_PLUGINS")?.let(::File)?.takeIf { it.isDirectory } ?: return
        val m = mgr()
        val fabric = dir.listFiles { f -> f.name.startsWith("generator-fabric") }!!.single()
        val core = dir.listFiles { f -> f.name == "generator-26.1.x" }!!.single()
        m.install(zipDir(fabric))
        val alone = PluginDoctor(m, setOf("item", "block")).inspect("generator-fabric-26.1.2")
        assertTrue("IMPORT_MISSING" in codes(alone), alone.findings.toString()) // needs neoforge-26.1.2 + datapack from the 26.1.x plugin
        m.install(zipDir(core))
        val full = PluginDoctor(m, setOf("item", "block")).inspect("generator-fabric-26.1.2")
        assertFalse("IMPORT_MISSING" in codes(full), full.findings.toString())
        assertTrue(full.findings.none { it.code == "NO_TEMPLATES" }, full.findings.toString())
        println(full.findings.filter { it.severity != Severity.INFO }.joinToString("\n") { "${it.severity} ${it.code}: ${it.message.take(400)}" })
        println(full.findings.joinToString("\n") { "${it.severity} ${it.code}: ${it.message.take(200)}" })
    }

    /** Every real Java-Edition generator plugin installed together: nothing blocks, nothing is refused by the sandbox. */
    @Test fun allRealJavaGeneratorPluginsTogetherHaveNoBlockers() {
        val dir = System.getenv("MCREATOR_SAMPLE_PLUGINS")?.let(::File)?.takeIf { it.isDirectory } ?: return
        val m = mgr()
        val javaEdition = dir.listFiles { f -> f.isDirectory && f.name.startsWith("generator-") && !f.name.startsWith("generator-addon") }!!.sortedBy { it.name }
        javaEdition.forEach { m.install(zipDir(it)) }
        assertEquals(javaEdition.size, m.list().size)
        for (p in m.list()) {
            val r = PluginDoctor(m, setOf("item", "block")).inspect(p.id)
            println("== ${p.id} active=${p.active} usable=${r.usable} " + r.findings.groupBy { it.severity }.mapValues { it.value.size })
            assertTrue(r.usable, "${p.id}: ${r.blockers}")
            assertTrue(r.findings.none { it.code in setOf("TEMPLATE_API_UNSUPPORTED", "TEMPLATE_SYNTAX", "JAVA_CODE") }, "${p.id}: ${r.findings.filter { it.severity != Severity.INFO }}")
        }
    }
}
