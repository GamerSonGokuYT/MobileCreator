package app.mcreatormobile.workspace.elements

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TierPresetsTest {
    @Test fun diamondPickaxe() {
        val p = TierPresets.tool("DIAMOND", "Pickaxe")
        assertEquals("1561", p["usageCount"])
        assertEquals("8.0", p["efficiency"])
        assertEquals("4.0", p["damageVsEntity"])
        assertEquals("1.2", p["attackSpeed"])
    }

    @Test fun customAndUnknownTypesChangeNothing() {
        assertTrue(TierPresets.tool("CUSTOM", "Pickaxe").isEmpty())
        assertTrue(TierPresets.armor("CUSTOM").isEmpty())
        // a shield has no vanilla base damage: only tier stats are suggested
        assertTrue("damageVsEntity" !in TierPresets.tool("IRON", "Shield"))
    }

    @Test fun netheriteArmor() {
        val p = TierPresets.armor("NETHERITE")
        assertEquals("8", p["damageValueBody"]); assertEquals("3.0", p["toughness"]); assertEquals("0.1", p["knockbackResistance"])
    }

    @Test fun catalogDefaultsMatchIronAndPresetsAreValid() {
        val s = ElementStore(java.nio.file.Files.createTempDirectory("t").toFile())
        for (type in listOf(ElementTypes.find("tool")!!, ElementTypes.find("armor")!!)) {
            val tiers = type.fields.first { it.key == "tier" }.options
            assertTrue("CUSTOM" in tiers && "NETHERITE" in tiers)
            for (t in tiers) {
                val base = s.blank("x1", type)
                val v = base.values + ("tier" to t) + TierPresets.forElement(type.id, base.values + ("tier" to t))
                assertTrue(s.validate(base.copy(values = v), true).isEmpty(), "$type $t")
            }
        }
        val tool = s.blank("x1", ElementTypes.find("tool")!!).values
        assertEquals(TierPresets.tool("IRON", tool["toolType"]!!)["usageCount"], tool["usageCount"])
        assertEquals(TierPresets.armor("IRON")["damageValueBody"], ElementTypes.find("armor")!!.fields.first { it.key == "damageValueBody" }.default)
        assertTrue(ElementTypes.all.all { t -> t.fields.all { it.group.isNotEmpty() } })
    }
}

class ElementKindsTest {
    @Test fun everyCatalogTypeHasAKindAndIdsAreUnique() {
        val kinds = ElementKinds.all
        assertEquals(kinds.size, kinds.map { it.id }.toSet().size)
        for (t in ElementTypes.all) assertTrue(kinds.any { it.catalogType == t.id }, t.id)
        assertTrue(kinds.all { it.category in ElementKinds.categories })
        assertTrue(ElementKinds.categories.all { ElementKinds.byCategory(it).isNotEmpty() })
        assertEquals(KindStatus.READY, ElementKinds.find("tool")!!.status)
        assertEquals(KindStatus.READY, ElementKinds.find("mob")!!.status)
        assertEquals(KindStatus.READY, ElementKinds.find("biome")!!.status)
        assertTrue(ElementKinds.all.none { it.status == KindStatus.STORED_ONLY })
    }

    @Test fun conditionalFieldsAreHiddenAndSkippedByValidation() {
        val recipe = ElementTypes.find("recipe")!!
        val slot = recipe.fields.first { it.key == "slot0" }
        assertTrue(slot.isVisible(mapOf("recipeType" to "Crafting")))
        assertTrue(!slot.isVisible(mapOf("recipeType" to "Smelting")))
        val smithing = recipe.fields.first { it.key == "smithingBase" }
        assertTrue(smithing.isVisible(mapOf("recipeType" to "Smithing")) && !smithing.isVisible(mapOf("recipeType" to "Crafting")))
        val loot = ElementTypes.find("loottable")!!
        val st = ElementStore(java.nio.file.Files.createTempDirectory("els").toFile())
        assertEquals(emptyMap(), st.validate(st.blank("loot_x", loot).let { it.copy(values = it.values + ("entries" to "ruby 3 1 2")) }, true))
        assertEquals(ElementError.BAD_FORMAT, st.validate(st.blank("loot_x", loot).let { it.copy(values = it.values + ("entries" to "ruby three")) }, true)["entries"])
        assertEquals(ElementError.BAD_FORMAT, st.validate(st.blank("loot_x", loot).let { it.copy(values = it.values + ("entries" to "TAG:minecraft:logs")) }, true)["entries"])
        for (id in listOf("recipe", "damagetype", "gamerule", "painting", "enchantment", "function", "loottable", "potion", "itemextension", "tab")) assertEquals(KindStatus.READY, ElementKinds.find(id)!!.status, id)
    }
}
