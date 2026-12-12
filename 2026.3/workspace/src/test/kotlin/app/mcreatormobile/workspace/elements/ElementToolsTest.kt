package app.mcreatormobile.workspace.elements

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ElementToolsTest {
    private val els = listOf(
        ModElement("ruby", "item", mapOf("a" to "x")),
        ModElement("ruby_block", "block", mapOf("drop" to "CUSTOM:ruby", "other" to "ruby_block_x")),
        ModElement("tag1", "tag", mapOf("tagValues" to "minecraft:diamond\nCUSTOM:ruby\n#minecraft:logs")),
    )

    @Test fun findsWholeWordUsesOnly() {
        val u = ElementTools.findUses(els, "ruby")
        assertEquals(setOf(ElementTools.Use("ruby_block", "drop"), ElementTools.Use("tag1", "tagValues")), u.toSet())
    }

    @Test fun renameUpdatesReferencesAndTextures() {
        val (p, why) = ElementTools.planRename(els, "ruby", "gem") { listOf("ruby", "ruby_spawn_egg", "other") }
        assertNull(why); assertNotNull(p)
        assertEquals("gem", p.renamed.name)
        assertEquals("CUSTOM:gem", p.updated.first { it.name == "ruby_block" }.values["drop"])
        assertEquals("ruby_block_x", p.updated.first { it.name == "ruby_block" }.values["other"])
        assertTrue(p.updated.first { it.name == "tag1" }.values["tagValues"]!!.contains("CUSTOM:gem"))
        assertEquals(mapOf("ruby" to "gem", "ruby_spawn_egg" to "gem_spawn_egg"), p.textureMoves)
    }

    @Test fun badRenamesAndDuplicatesAreRefused() {
        assertNotNull(ElementTools.planRename(els, "ruby", "ruby_block") { emptyList() }.second)
        assertNotNull(ElementTools.planRename(els, "ruby", "Bad Name") { emptyList() }.second)
        assertNotNull(ElementTools.duplicate(els, "ruby", "tag1").second)
        assertEquals("ruby2", ElementTools.duplicate(els, "ruby", "ruby2").first!!.name)
    }
}
