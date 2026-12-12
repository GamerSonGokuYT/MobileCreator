package app.mcreatormobile.workspace.loot

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** A condition or function of a loot table: [type] is one of [LootCatalog]'s ids, [params] its settings (as text). */
data class LootCondition(val type: String, val params: Map<String, String> = emptyMap())
data class LootFunction(val type: String, val params: Map<String, String> = emptyMap())

/** One thing a pool can drop: an item, a tag, another loot table, or nothing. */
data class LootEntry(
    val type: String = "item",
    val name: String = "",
    val weight: Int = 1,
    val quality: Int = 0,
    val conditions: List<LootCondition> = emptyList(),
    val functions: List<LootFunction> = emptyList(),
)

data class LootPool(
    val rollsMin: Int = 1, val rollsMax: Int = 1,
    val bonusMin: Int = 0, val bonusMax: Int = 0,
    val conditions: List<LootCondition> = emptyList(),
    val entries: List<LootEntry> = emptyList(),
)

/** What the visual editor edits and what is stored in the element (`lootSpec`, as JSON text). */
data class LootSpec(val pools: List<LootPool> = emptyList()) {
    fun toJsonText(): String = Json.encodeToString(JsonElement.serializer(), toJson())

    fun toJson(): JsonObject = buildJsonObject {
        put("pools", buildJsonArray {
            pools.forEach { p ->
                add(buildJsonObject {
                    put("rollsMin", p.rollsMin); put("rollsMax", p.rollsMax); put("bonusMin", p.bonusMin); put("bonusMax", p.bonusMax)
                    put("conditions", conds(p.conditions.map { it.type to it.params }))
                    put("entries", buildJsonArray {
                        p.entries.forEach { e ->
                            add(buildJsonObject {
                                put("type", e.type); put("name", e.name); put("weight", e.weight); put("quality", e.quality)
                                put("conditions", conds(e.conditions.map { it.type to it.params }))
                                put("functions", conds(e.functions.map { it.type to it.params }))
                            })
                        }
                    })
                })
            }
        })
    }

    private fun conds(list: List<Pair<String, Map<String, String>>>): JsonArray = buildJsonArray {
        list.forEach { (t, ps) -> add(buildJsonObject { put("type", t); put("params", buildJsonObject { ps.forEach { (k, v) -> put(k, v) } }) }) }
    }

    companion object {
        /** Parses stored text; returns null when it is not a valid loot spec (the caller reports that, nothing is guessed). */
        fun parse(text: String): LootSpec? = try {
            val root = Json.parseToJsonElement(text).jsonObject
            LootSpec(root["pools"]?.jsonArray.orEmpty().map { pe ->
                val p = pe.jsonObject
                LootPool(
                    p.int("rollsMin", 1), p.int("rollsMax", 1), p.int("bonusMin", 0), p.int("bonusMax", 0),
                    p["conditions"].conds { t, ps -> LootCondition(t, ps) },
                    p["entries"]?.jsonArray.orEmpty().map { ee ->
                        val e = ee.jsonObject
                        LootEntry(e.str("type", "item"), e.str("name", ""), e.int("weight", 1), e.int("quality", 0),
                            e["conditions"].conds { t, ps -> LootCondition(t, ps) }, e["functions"].conds { t, ps -> LootFunction(t, ps) })
                    },
                )
            })
        } catch (e: Exception) { null }

        private fun JsonObject.int(k: String, d: Int) = this[k]?.jsonPrimitive?.intOrNull ?: d
        private fun JsonObject.str(k: String, d: String) = this[k]?.jsonPrimitive?.contentOrNull ?: d
        private fun <T> JsonElement?.conds(make: (String, Map<String, String>) -> T): List<T> =
            this?.jsonArray.orEmpty().map { c ->
                val o = c.jsonObject
                make(o.str("type", ""), o["params"]?.jsonObject.orEmpty().mapValues { it.value.jsonPrimitive.content })
            }

        /** Builds a spec from the single-pool fields of earlier versions, so old loot tables open in the editor unchanged. */
        fun fromLegacy(v: Map<String, String>): LootSpec {
            val min = v["minrolls"]?.toIntOrNull() ?: 1
            val max = v["maxrolls"]?.toIntOrNull() ?: min
            val bMin = v["minbonusrolls"]?.toIntOrNull() ?: 0
            val bMax = v["maxbonusrolls"]?.toIntOrNull() ?: bMin
            val silk = v["silkTouch"]
            val decay = v["explosionDecay"] == "true"
            val fortune = v["affectedByFortune"] == "true"
            val entries = (v["entries"] ?: "").lines().filter { it.isNotBlank() }.map { line ->
                val t = line.trim().split(Regex("\\s+"))
                val lo = t.getOrNull(2)?.toIntOrNull() ?: 1
                val hi = t.getOrNull(3)?.toIntOrNull() ?: lo
                val fns = ArrayList<LootFunction>()
                fns += LootFunction("set_count", mapOf("min" to lo.toString(), "max" to hi.toString()))
                if (fortune) fns += LootFunction("fortune_bonus", mapOf("formula" to "ore_drops"))
                if (decay) fns += LootFunction("explosion_decay")
                LootEntry("item", t[0], t.getOrNull(1)?.toIntOrNull() ?: 1, 0, emptyList(), fns)
            }
            val conds = ArrayList<LootCondition>()
            if (silk == "requires") conds += LootCondition("silk_touch") else if (silk == "forbids") conds += LootCondition("no_silk_touch")
            return LootSpec(listOf(LootPool(min, max, bMin, bMax, conds, entries)))
        }
    }
}

/** A parameter of a condition/function: how the editor shows it and how it is checked. */
data class LootParam(val key: String, val default: String, val min: Double? = null, val max: Double? = null, val options: List<String> = emptyList(), val text: Boolean = false)
data class LootKind(val id: String, val params: List<LootParam> = emptyList())

/** Everything a loot table can use. The editor offers exactly these, and the renderer supports exactly these. */
object LootCatalog {
    val conditions = listOf(
        LootKind("survives_explosion"),
        LootKind("random_chance", listOf(LootParam("chance", "0.5", 0.0, 1.0))),
        LootKind("killed_by_player"),
        LootKind("silk_touch"),
        LootKind("no_silk_touch"),
        LootKind("match_tool", listOf(LootParam("item", "minecraft:diamond_pickaxe", text = true))),
        LootKind("random_chance_looting", listOf(LootParam("chance", "0.1", 0.0, 1.0), LootParam("perLevel", "0.05", 0.0, 1.0))),
        LootKind("table_bonus_fortune", listOf(LootParam("chance0", "0.1", 0.0, 1.0), LootParam("chance1", "0.14", 0.0, 1.0), LootParam("chance2", "0.25", 0.0, 1.0), LootParam("chance3", "1.0", 0.0, 1.0))),
        LootKind("raining"),
    )
    val functions = listOf(
        LootKind("set_count", listOf(LootParam("min", "1", 0.0, 64.0), LootParam("max", "1", 0.0, 64.0))),
        LootKind("explosion_decay"),
        LootKind("fortune_bonus", listOf(LootParam("formula", "ore_drops", options = listOf("ore_drops", "uniform_bonus_count", "binomial_with_bonus_count")),
            LootParam("bonusMultiplier", "1", 1.0, 10.0), LootParam("extra", "1", 0.0, 10.0), LootParam("probability", "0.5", 0.0, 1.0))),
        LootKind("looting_bonus", listOf(LootParam("min", "0", 0.0, 64.0), LootParam("max", "1", 0.0, 64.0), LootParam("limit", "0", 0.0, 64.0))),
        LootKind("furnace_smelt"),
        LootKind("set_damage", listOf(LootParam("min", "0.5", 0.0, 1.0), LootParam("max", "1.0", 0.0, 1.0))),
        LootKind("limit_count", listOf(LootParam("max", "64", 1.0, 64.0))),
    )
    val entryTypes = listOf("item", "tag", "loot_table", "empty")
    val tableTypes = listOf("Block", "Entity", "Chest", "Fishing", "Generic", "Gift", "Barter")
    fun condition(id: String) = conditions.firstOrNull { it.id == id }
    fun function(id: String) = functions.firstOrNull { it.id == id }
}
