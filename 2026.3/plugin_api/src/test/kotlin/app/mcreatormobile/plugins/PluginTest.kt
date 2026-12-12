package app.mcreatormobile.plugins

import app.mcreatormobile.generators.GeneratorRegistry
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PluginTest {
    private fun zip(vararg files: Pair<String, String>): File {
        val f = Files.createTempFile("plugin", ".zip").toFile()
        ZipOutputStream(f.outputStream()).use { z -> for ((n, c) in files) { z.putNextEntry(ZipEntry(n)); z.write(c.toByteArray()); z.closeEntry() } }
        return f
    }

    private fun mgr() = PluginManager(Files.createTempDirectory("plugins").toFile())

    private val pluginJson = """{"id":"neo_gen","minversion":2026200000,"weight":5,"info":{"name":"NeoForge 1.21.8 Generator","description":"d","author":"A","version":"1.0"}}"""

    private fun genZip(pluginJsonText: String = pluginJson, prefix: String = "") = zip(
        prefix + "plugin.json" to pluginJsonText,
        prefix + "neoforge-1.21.8/generator.yaml" to "name: NeoForge 1.21.8  # comment\nstatus: stable\nbasefeatures:\n  - a\n",
        prefix + "neoforge-1.21.8/templates/x.ftl" to "x",
        prefix + "procedures/p.json" to "{}",
    )

    @Test fun parsesManifestAndCompatibility() {
        val m = PluginManifest.parse(pluginJson)
        assertEquals("neo_gen", m.id); assertEquals("A", m.author); assertEquals("1.0", m.version)
        assertEquals(Compatibility.DECLARED_COMPATIBLE, MCreatorVersion.check(m))
        assertEquals(Compatibility.INCOMPATIBLE, MCreatorVersion.check(PluginManifest.parse("""{"id":"x","minversion":2027100000}""")))
        assertEquals(Compatibility.NOT_DECLARED, MCreatorVersion.check(PluginManifest.parse("""{"id":"x"}""")))
        assertEquals(Compatibility.DECLARED_COMPATIBLE, MCreatorVersion.check(PluginManifest.parse("""{"id":"x","supportedversions":["2025.3","2026.3"]}""")))
        // only the previous minor version declared: not rejected, but not declared compatible either
        assertEquals(Compatibility.NOT_DECLARED, MCreatorVersion.check(PluginManifest.parse("""{"id":"x","supportedversions":["2025.3","2026.2"]}""")))
        assertEquals(Compatibility.DECLARED_COMPATIBLE, MCreatorVersion.check(PluginManifest.parse("""{"id":"x","supportedversions":[2026003]}""")))
        assertEquals(Compatibility.INCOMPATIBLE, MCreatorVersion.check(PluginManifest.parse("""{"id":"x","supportedversions":["2025.3"]}""")))
    }

    @Test fun rejectsBadManifests() {
        assertFailsWith<InvalidPluginException> { PluginManifest.parse("nope") }
        assertFailsWith<InvalidPluginException> { PluginManifest.parse("{}") }
        assertFailsWith<InvalidPluginException> { PluginManifest.parse("""{"id":"../evil"}""") }
    }

    @Test fun analyzesGeneratorPluginAtRootAndInTopFolder() {
        for (prefix in listOf("", "neo_gen/")) {
            val r = mgr().analyze(genZip(prefix = prefix))
            assertEquals("neoforge-1.21.8", r.generators.single().folder)
            assertEquals("NeoForge 1.21.8", r.generators.single().topLevel["name"])
            assertEquals(1, r.procedureFiles)
            assertFalse(r.hasJavaCode)
            assertEquals(prefix, r.rootPrefix)
        }
    }

    @Test fun flagsJavaCodeAndRejectsMissingManifestAndTraversal() {
        val r = mgr().analyze(zip("plugin.json" to pluginJson, "lib/x.jar" to "j"))
        assertTrue(r.hasJavaCode); assertTrue(r.issues.isNotEmpty())
        assertFailsWith<PluginInstallException> { mgr().analyze(zip("readme.txt" to "x")) }
        assertFailsWith<PluginInstallException> { mgr().analyze(zip("plugin.json" to pluginJson, "../evil.txt" to "x")) }
        val notZip = Files.createTempFile("x", ".zip").toFile().apply { writeText("not a zip") }
        assertFailsWith<PluginInstallException> { mgr().analyze(notZip) }
    }

    @Test fun installListDisableRemoveAndUpdate() {
        val m = mgr()
        m.install(genZip())
        val p = m.list().single()
        assertTrue(p.enabled); assertEquals("neo_gen", p.id); assertEquals("neoforge-1.21.8", p.generators.single().folder)
        assertTrue(File(m.generatorDir("neo_gen", "neoforge-1.21.8"), "templates/x.ftl").isFile)
        m.setEnabled("neo_gen", false)
        assertFalse(m.list().single().enabled)
        assertTrue(m.enabledGeneratorDescriptors().isEmpty())
        m.install(genZip(pluginJson.replace("\"1.0\"", "\"2.0\"")))          // update keeps disabled state
        assertEquals("2.0", m.installedVersion("neo_gen")); assertFalse(m.list().single().enabled)
        m.setEnabled("neo_gen", true)
        assertEquals(1, m.enabledGeneratorDescriptors().size)
        m.remove("neo_gen")
        assertTrue(m.list().isEmpty())
    }

    @Test fun incompatiblePluginIsRefused() {
        val m = mgr()
        assertFailsWith<PluginInstallException> { m.install(genZip(pluginJson.replace("2026200000", "2027100000"))) }
        assertTrue(m.list().isEmpty())
    }

    @Test fun generatorBecomesRegistryEntryWithoutGuessing() {
        val m = mgr(); m.install(genZip())
        val d = m.enabledGeneratorDescriptors().single()
        assertEquals("neoforge-1.21.8", d.id); assertEquals("1.21.8", d.minecraftVersion); assertEquals(21, d.javaVersion)
        assertNull(d.gradleVersion); assertNull(d.loaderVersion)
        val reg = GeneratorRegistry.builtIn()
        reg.setPluginGenerators(listOf(d.copy(id = "fabric-1.21.4", displayName = "Fabric 1.21.4")))
        assertTrue(reg.find("fabric-1.21.4") != null && reg.find("neoforge-26.1.2") != null)
        reg.setPluginGenerators(listOf(d.copy(id = "neoforge-1.21.1", displayName = "Fake")))   // cannot override a built-in id
        assertEquals("NeoForge 1.21.1", reg.require("neoforge-1.21.1").displayName)
        reg.setPluginGenerators(listOf(d))                                     // 1.21.8 is no longer built in; the plugin's own entry is used when installed
        assertEquals("neoforge-1.21.8", reg.require("neoforge-1.21.8").id)
        reg.setPluginGenerators(emptyList()); assertNull(reg.find("fabric-1.21.4"))
    }

    @Test fun javaRequirementTable() {
        assertEquals(8, GeneratorMapper.javaFor("1.12.2")); assertEquals(17, GeneratorMapper.javaFor("1.20.1"))
        assertEquals(21, GeneratorMapper.javaFor("1.20.6")); assertEquals(21, GeneratorMapper.javaFor("1.21.4"))
        assertEquals(25, GeneratorMapper.javaFor("26.1.2")); assertNull(GeneratorMapper.javaFor("abc"))
    }

    @Test fun unreadableGeneratorNameIsReported() {
        val issues = ArrayList<String>()
        val d = GeneratorMapper.toDescriptor(GeneratorDefinition("mystery", emptyMap()), PluginManifest.parse(pluginJson), issues)
        assertNull(d); assertEquals(1, issues.size)
    }

    @Test fun yamlTopLevelParsing() {
        val m = GeneratorYaml.parseTopLevel("name: \"X Y\"\n# c\nstatus: dev # note\nnested:\n  a: 1\n- item\n")
        assertEquals(mapOf("name" to "X Y", "status" to "dev"), m)
    }

    @Test fun numericSupportedVersionsAndRealGeneratorLayout() {
        val m = PluginManifest.parse("""{"id":"g","supportedversions":[2026002]}""")
        assertEquals(listOf("2026.2"), m.supportedVersions)
        assertEquals(Compatibility.NOT_DECLARED, MCreatorVersion.check(m))
        assertEquals(Compatibility.INCOMPATIBLE, MCreatorVersion.check(PluginManifest.parse("""{"id":"g","supportedversions":[2025003]}""")))
        val z = zip(
            "plugin.json" to """{"id":"g","supportedversions":[2026002],"info":{"name":"G"}}""",
            "neoforge-26.2/generator.yaml" to "name: NeoForge for @minecraft (@buildfileversion)\nbuildfileversion: 26.2.0.59\nimport:\n  - datapack-26.2.x\n",
            "neoforge-26.2/workspacebase/build.gradle" to "plugins {\n    id 'java'\n    id 'net.neoforged.moddev' version '2.0.143'\n}\njava.toolchain.languageVersion = JavaLanguageVersion.of(25)\n",
            "neoforge-26.2/workspacebase/gradle/wrapper/gradle-wrapper.properties" to "distributionUrl=https\\://services.gradle.org/distributions/gradle-9.6.1-bin.zip\n",
            "datapack-26.2.x/generator.yaml" to "name: Datapack\n",
        )
        val r = mgr().analyze(z)
        val gens = r.generators.mapNotNull { GeneratorMapper.toDescriptor(it, r.manifest, ArrayList()) }
        val d = gens.single()
        assertEquals("neoforge-26.2", d.id)
        assertEquals("NeoForge for 26.2 (26.2.0.59)", d.displayName)
        assertEquals(25, d.javaVersion); assertEquals("9.6.1", d.gradleVersion)
        assertEquals("net.neoforged.moddev", d.gradlePlugin); assertEquals("2.0.143", d.gradlePluginVersion)
        assertEquals("26.2.0.59", d.loaderVersion)
    }
}
