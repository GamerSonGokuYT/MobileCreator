package app.mcreatormobile.workspace.elements

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ElementStoreTest {
    private fun store() = ElementStore(Files.createTempDirectory("el").toFile().resolve("elements"))

    @Test fun createReadUpdateDelete() {
        val s = store()
        val e = s.blank("ruby", ElementTypes.ITEM).let { it.copy(values = it.values + ("displayName" to "Ruby") + ("maxStackSize" to "16")) }
        s.create(e)
        assertEquals("16", s.get("ruby").values["maxStackSize"])
        s.update(s.get("ruby").let { it.copy(values = it.values + ("durability" to "250")) })
        assertEquals("250", s.list().single().element!!.values["durability"])
        s.delete("ruby")
        assertTrue(s.list().isEmpty())
    }

    @Test fun validation() {
        val s = store()
        val ok = s.blank("ruby_block", ElementTypes.BLOCK)
        s.create(ok)
        assertEquals(ElementError.DUPLICATE, assertFailsWith<ElementValidationException> { s.create(ok) }.errors["name"])
        val bad = ok.copy(name = "Bad Name", values = ok.values + ("lightLevel" to "16") + ("hardness" to "abc") + ("requiresTool" to "maybe"))
        val errors = s.validate(bad, creating = true)
        assertEquals(ElementError.INVALID_NAME, errors["name"])
        assertEquals(ElementError.OUT_OF_RANGE, errors["lightLevel"])
        assertEquals(ElementError.NOT_NUMBER, errors["hardness"])
        assertEquals(ElementError.NOT_NUMBER, errors["requiresTool"])
        assertEquals(ElementError.UNKNOWN_TYPE, s.validate(ModElement("x1", "dragon", emptyMap()), true)["type"])
        assertEquals(ElementError.OUT_OF_RANGE, s.validate(s.blank("a1", ElementTypes.ITEM).let { it.copy(values = it.values + ("maxStackSize" to "0")) }, true)["maxStackSize"])
    }

    @Test fun pathLikeNamesAreRejected() {
        val s = store()
        assertFailsWith<ElementValidationException> { s.create(ModElement("../evil", "item", emptyMap())) }
        assertFailsWith<IllegalArgumentException> { s.get("../evil") }
    }

    @Test fun brokenFileWithoutBackupIsReportedNotLost() {
        val dir = Files.createTempDirectory("el").toFile().resolve("elements").apply { mkdirs() }
        dir.resolve("broken.json").writeText("{ nope")
        val s = ElementStore(dir)
        s.create(s.blank("fine", ElementTypes.ITEM))
        val list = s.list()
        assertEquals(2, list.size)
        assertNull(list.first { it.fileName == "broken.json" }.element)
        assertTrue(dir.resolve("broken.json").exists())
    }

    @Test fun recoversFromBakWhenMainIsCorrupt() {
        val dir = Files.createTempDirectory("el").toFile().resolve("elements")
        val s = ElementStore(dir)
        s.create(s.blank("gem", ElementTypes.ITEM))
        s.update(s.get("gem").let { it.copy(values = it.values + ("durability" to "5")) })   // creates .bak
        dir.resolve("gem.json").writeText("")
        assertEquals("0", s.get("gem").values["durability"])                                  // old healthy version
    }

    @Test fun everyCatalogTypeHasValidDefaultsAndUniqueKeys() {
        val s = store()
        assertTrue(ElementTypes.all.map { it.id }.containsAll(listOf("item", "food", "tool", "armor", "block", "mob")))
        for (t in ElementTypes.all) {
            assertEquals(t.fields.size, t.fields.map { it.key }.toSet().size, t.id)
            val base = s.blank("test_${t.id}", t)
            val e = if (t.id == "recipe") base.copy(values = base.values + mapOf("slot0" to "minecraft:stone", "recipeReturnStack" to "minecraft:stick")) else base
            assertTrue(s.validate(e, creating = true).isEmpty(), "${t.id}: ${s.validate(e, creating = true)}")
            for (f in t.fields.filter { it.kind == FieldKind.CHOICE }) assertTrue(f.default in f.options, "${t.id}.${f.key}")
        }
    }


    @Test fun oneCharacterRegistryNamesAreValid() {
        val s = store()
        assertTrue(ElementStore.isValidName("x"))
        s.create(s.blank("x", ElementTypes.ITEM))
        assertEquals("x", s.get("x").name)
    }

    @Test fun crossFieldRecipeLootAndMobValidation() {
        val s = store()
        val recipe = s.blank("recipe_x", ElementCatalog.RECIPE).copy(values = ElementCatalog.RECIPE.fields.associate { it.key to it.default } +
            mapOf("slot0" to "minecraft:stone", "recipeReturnStack" to "minecraft:stick"))
        assertTrue(s.validate(recipe, true).isEmpty())
        val invalidRecipe = recipe.copy(values = recipe.values - "recipeReturnStack")
        assertEquals(ElementError.REQUIRED, s.validate(invalidRecipe, false)["recipeReturnStack"])
        assertTrue(s.validate(s.blank("fresh", ElementCatalog.RECIPE), true).isEmpty()) // a fresh recipe can be created empty and filled in the editor

        val loot = s.blank("loot_x", ElementCatalog.LOOTTABLE)
        val invalidLoot = loot.copy(values = loot.values + mapOf("minrolls" to "4", "maxrolls" to "2", "entries" to "minecraft:stone 0 5 2"))
        val lootErrors = s.validate(invalidLoot, true)
        assertEquals(ElementError.OUT_OF_RANGE, lootErrors["maxrolls"])
        assertEquals(ElementError.OUT_OF_RANGE, lootErrors["entries"])

        val mob = s.blank("mob_x", ElementCatalog.MOB).copy(values = s.blank("mob_x", ElementCatalog.MOB).values +
            mapOf("minNumberOfMobsPerGroup" to "8", "maxNumberOfMobsPerGroup" to "2"))
        assertEquals(ElementError.OUT_OF_RANGE, s.validate(mob, true)["maxNumberOfMobsPerGroup"])
    }

    @Test fun choiceFieldsRejectUnknownValues() {
        val s = store()
        val e = s.blank("sword_x", ElementCatalogTool)
        assertEquals(ElementError.OUT_OF_RANGE, s.validate(e.copy(values = e.values + ("toolType" to "Banana")), creating = true)["toolType"])
        assertTrue(s.validate(e.copy(values = e.values + ("toolType" to "Sword")), creating = true).isEmpty())
    }

    @Test fun mobGroupFieldsAreInRange() {
        val s = store()
        val e = s.blank("slime_x", ElementCatalog.MOB)
        assertEquals(ElementError.OUT_OF_RANGE, s.validate(e.copy(values = e.values + ("health" to "0")), creating = true)["health"])
    }

    private val ElementCatalogTool get() = ElementCatalog.TOOL
}
