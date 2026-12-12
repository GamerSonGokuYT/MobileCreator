package app.mcreatormobile.workspace

import app.mcreatormobile.workspace.elements.ElementCatalog
import app.mcreatormobile.workspace.elements.ModElement
import app.mcreatormobile.workspace.procedures.ProcBlock
import app.mcreatormobile.workspace.procedures.ProcJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ProjectCheckerTest {
    private fun el(name: String, type: String, vararg v: Pair<String, String>): ModElement {
        val t = ElementCatalog.all.first { it.id == type }
        return ModElement(name, type, t.fields.associate { it.key to it.default } + v)
    }

    @Test fun textureSizesThatDoNotFitTheSlotAreWarned() {
        val items = listOf(el("ruby", "item"), el("ruby_block", "block"))
        fun warns(sizes: Map<String, Pair<Int, Int>>) = ProjectChecker.check(items, null, emptyMap(), sizes).filter { it.severity == Severity.WARNING }
        assertTrue(warns(mapOf("ruby" to (16 to 16), "ruby_block" to (32 to 32))).isEmpty(), "square multiples of 16 are fine")
        val bad = warns(mapOf("ruby" to (16 to 24)))
        assertTrue(bad.size == 1 && bad.single().element == "ruby", bad.toString())
    }

    @Test fun emptyModIsWarned() = assertEquals(Severity.WARNING, ProjectChecker.check(emptyList()).single().severity)

    @Test fun cleanProjectHasNoErrors() {
        val r = ProjectChecker.check(listOf(el("ruby", "item"), el("ruby_block", "block")), emptySet())
        assertTrue(r.none { it.severity == Severity.ERROR }, r.toString())
        assertTrue(r.any { it.severity == Severity.INFO && "placeholder" in it.message })
    }

    @Test fun missingProceduresAndElementsAreFound() {
        val r = ProjectChecker.check(listOf(el("ruby", "plant", "onRightClicked" to "nothing_here"), el("r2", "recipe", "recipeReturnStack" to "CUSTOM:ghost")))
        assertTrue(r.any { it.element == "ruby" && "does not exist" in it.message }, r.toString())
        assertTrue(r.any { it.element == "r2" && "ghost" in it.message }, r.toString())
    }

    @Test fun unsupportedTypesAreErrorsAndScriptsAreChecked() {
        val bad = listOf(ProcBlock("entity_set_health", inputs = mapOf("health" to ProcBlock("math_number", mapOf("NUM" to "5")))))
        val r = ProjectChecker.check(listOf(el("w", "fluid"), el("heal", "procedure", "dependencies" to "entity", "procedureBlocks" to ProcJson.write(bad))), null, mapOf("fluid" to "needs Minecraft source"))
        assertTrue(r.any { it.element == "w" && "not supported" in it.message }, r.toString())
        assertTrue(r.any { it.element == "heal" && "empty" in it.message }, r.toString())
        val damaged = ProjectChecker.check(listOf(el("x", "procedure", "procedureBlocks" to "{oops")))
        assertTrue(damaged.any { "damaged" in it.message })
    }

    @Test fun customSoundsMustExistAndArmorPiecesCountAsElements() {
        val ok = ProjectChecker.check(listOf(
            el("roar", "sound", "soundName" to "mob.big_roar"), el("beast", "mob", "livingSound" to "CUSTOM:mob.big_roar"),
            el("ruby_armor", "armor"), el("r3", "recipe", "recipeReturnStack" to "CUSTOM:ruby_armor_helmet"),
        ), emptySet())
        assertTrue(ok.none { it.severity == Severity.ERROR }, ok.toString())
        val bad = ProjectChecker.check(listOf(el("beast", "mob", "livingSound" to "CUSTOM:mob.nothing"), el("r4", "recipe", "recipeReturnStack" to "CUSTOM:ruby_armor_helmet")), emptySet())
        assertTrue(bad.any { it.element == "beast" && "mob.nothing" in it.message }, bad.toString())
        assertTrue(bad.any { it.element == "r4" && "ruby_armor_helmet" in it.message }, bad.toString())
    }
}
