package app.mcreatormobile.gradle

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class ProjectMaterializerTest {
    /** Loading the object compiles its regexes, so this also catches patterns Android's ICU engine rejects. */
    @Test fun substitutesPlaceholdersInBuildFiles() {
        val base = tempDir("base"); val out = tempDir("proj")
        File(base, "gradle.properties").writeText("mod_id=\${mod_id}\nname=\${mod_name}\nkeep=\${unknown}\n")
        File(base, "src").mkdirs()
        File(base, "src/readme.txt").writeText("\${mod_id} stays literal")
        ProjectMaterializer.materialize(base, out, mapOf("mod_id" to "ruby", "mod_name" to "Ruby Mod"))
        assertEquals("mod_id=ruby\nname=Ruby Mod\nkeep=\${unknown}\n", File(out, "gradle.properties").readText())
        assertEquals("\${mod_id} stays literal", File(out, "src/readme.txt").readText())
    }
}
