package app.mcreatormobile.workspace.loot

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LootTest {
    private val spec = LootSpec(listOf(
        LootPool(1, 3, 0, 1,
            listOf(LootCondition("survives_explosion"), LootCondition("no_silk_touch")),
            listOf(
                LootEntry("item", "minecraft:diamond", 3, 0, listOf(LootCondition("random_chance", mapOf("chance" to "0.25"))),
                    listOf(LootFunction("set_count", mapOf("min" to "1", "max" to "2")), LootFunction("fortune_bonus"), LootFunction("looting_bonus", mapOf("min" to "0", "max" to "1", "limit" to "3")))),
                LootEntry("loot_table", "minecraft:chests/simple_dungeon"),
                LootEntry("empty", "", 5),
            )),
    ))

    private fun render(mc: String, type: String = "Entity", s: LootSpec = spec) = LootRenderer("ruby_mod", mc).render("RubyDrop", type, s)

    @Test fun specSurvivesStorage() {
        val back = assertNotNull(LootSpec.parse(spec.toJsonText()))
        assertEquals(spec, back)
        assertNull(LootSpec.parse("not json"))
    }

    @Test fun formatsFollowTheMinecraftVersion() {
        assertEquals(LootFormat.LEGACY, LootFormat.of("1.20.1"))
        assertEquals(LootFormat.COMPONENTS, LootFormat.of("1.20.6"))
        assertEquals(LootFormat.MODERN, LootFormat.of("1.21.1"))
        assertEquals(LootFormat.MODERN, LootFormat.of("26.1.2"))
        assertEquals("data/ruby_mod/loot_tables/entities/ruby_drop.json", render("1.20.1").first!!.relativePath)
        assertEquals("data/ruby_mod/loot_table/entities/ruby_drop.json", render("1.21.1").first!!.relativePath)
    }

    @Test fun legacyAndModernDifferWhereMinecraftDiffers() {
        val old = Json.parseToJsonElement(render("1.20.1").first!!.text).jsonObject
        val new = Json.parseToJsonElement(render("1.21.1").first!!.text).jsonObject
        assertEquals("minecraft:entity", new["type"]!!.jsonPrimitive.content)
        val oldText = old.toString(); val newText = new.toString()
        assertTrue("minecraft:looting_enchant" in oldText && "enchanted_count_increase" !in oldText)
        assertTrue("minecraft:enchanted_count_increase" in newText && "looting_enchant" !in newText)
        assertTrue("\"enchantments\":[{\"enchantment\":\"minecraft:silk_touch\"" in oldText, oldText)
        assertTrue("minecraft:enchantments" in newText && "minecraft:enchantments" !in oldText)
        assertTrue("\"name\":\"minecraft:chests/simple_dungeon\"" in oldText && "\"value\":\"minecraft:chests/simple_dungeon\"" in newText)
        val pool = new["pools"]!!.jsonArray[0].jsonObject
        assertEquals("minecraft:uniform", pool["rolls"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals(3, pool["entries"]!!.jsonArray.size)
    }

    @Test fun problemsAreReportedAndNothingIsWritten() {
        fun probs(s: LootSpec) = LootRenderer("ruby_mod", "1.21.1").render("T", "Block", s).second.map { it.message }
        assertTrue(probs(LootSpec()).any { "no pools" in it })
        assertTrue(probs(LootSpec(listOf(LootPool(rollsMin = 3, rollsMax = 1, entries = listOf(LootEntry(name = "minecraft:stone")))))).any { "rolls" in it })
        assertTrue(probs(LootSpec(listOf(LootPool(entries = listOf(LootEntry(name = "Not Valid!")))))).any { "valid identifier" in it })
        assertTrue(probs(LootSpec(listOf(LootPool(entries = listOf(LootEntry(name = "minecraft:stone", weight = 0)))))).any { "weight" in it })
        assertTrue(probs(LootSpec(listOf(LootPool(entries = listOf(LootEntry(name = "minecraft:stone", conditions = listOf(LootCondition("random_chance", mapOf("chance" to "2"))))))))).any { "between" in it })
        assertTrue(probs(LootSpec(listOf(LootPool(entries = listOf(LootEntry(name = "minecraft:stone", functions = listOf(LootFunction("set_count", mapOf("min" to "5", "max" to "2"))))))))).any { "minimum" in it })
        assertTrue(probs(LootSpec(listOf(LootPool(entries = listOf(LootEntry(name = "minecraft:stone", functions = listOf(LootFunction("teleport")))))))).any { "unknown function" in it })
        assertNull(LootRenderer("ruby_mod", "1.21.1").render("T", "Block", LootSpec()).first)
    }

    @Test fun loopsBetweenOwnTablesAreRejected() {
        val a = LootSpec(listOf(LootPool(entries = listOf(LootEntry("loot_table", "ruby_mod:blocks/b")))))
        val b = LootSpec(listOf(LootPool(entries = listOf(LootEntry("loot_table", "ruby_mod:blocks/a")))))
        val r = LootRenderer("ruby_mod", "1.21.1", ownTables = mapOf("blocks/a" to a, "blocks/b" to b))
        assertTrue(r.render("A", "Block", a).second.any { "loop" in it.message })
        val fine = LootSpec(listOf(LootPool(entries = listOf(LootEntry("item", "minecraft:stone")))))
        assertTrue(LootRenderer("ruby_mod", "1.21.1", ownTables = mapOf("blocks/a" to a, "blocks/b" to fine)).render("A", "Block", a).second.isEmpty())
    }

    @Test fun ownItemsGetTheModNamespace() {
        val r = LootRenderer("ruby_mod", "1.21.1", ownItems = setOf("RubyGem"))
        val s = LootSpec(listOf(LootPool(entries = listOf(LootEntry(name = "RubyGem")))))
        assertTrue("\"ruby_mod:ruby_gem\"" in r.render("X", "Chest", s).first!!.text)
    }

    @Test fun oldSingleTablesOpenInTheEditor() {
        val s = LootSpec.fromLegacy(mapOf("minrolls" to "2", "maxrolls" to "4", "entries" to "ruby 3 1 2\nminecraft:stick", "silkTouch" to "requires", "explosionDecay" to "true", "affectedByFortune" to "true"))
        assertEquals(1, s.pools.size)
        assertEquals(2, s.pools[0].rollsMin); assertEquals(4, s.pools[0].rollsMax)
        assertEquals(listOf("silk_touch"), s.pools[0].conditions.map { it.type })
        assertEquals(2, s.pools[0].entries.size)
        assertEquals(3, s.pools[0].entries[0].weight)
        assertEquals(listOf("set_count", "fortune_bonus", "explosion_decay"), s.pools[0].entries[0].functions.map { it.type })
    }
}
