package app.mcreatormobile.workspace.loot

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** How a Minecraft version writes loot tables. */
enum class LootFormat {
    /** Up to 1.20.4: `loot_tables` folder, enchantments named in item predicates. */
    LEGACY,
    /** 1.20.5 and 1.20.6: item components in predicates, still `loot_tables`. */
    COMPONENTS,
    /** 1.21 and newer (including 26.x): `loot_table` folder, data-driven enchantments. */
    MODERN;

    val folder get() = if (this == MODERN) "loot_table" else "loot_tables"

    companion object {
        fun of(minecraft: String): LootFormat {
            val p = minecraft.split('.').mapNotNull { it.toIntOrNull() }
            val a = p.getOrElse(0) { 1 }; val b = p.getOrElse(1) { 21 }; val c = p.getOrElse(2) { 0 }
            return when {
                a >= 26 -> MODERN
                b <= 19 -> LEGACY
                b == 20 -> if (c <= 4) LEGACY else COMPONENTS
                else -> MODERN
            }
        }
    }
}

class LootProblem(val message: String)

/** The finished file: where it goes inside `data/<namespace>/<folder>/` and its text. */
data class LootFile(val relativePath: String, val text: String)

/**
 * Writes loot tables in the JSON format of the selected Minecraft version and checks them first.
 * Nothing is written for a table that has problems; the problems are returned instead.
 */
class LootRenderer(private val modId: String, minecraft: String, private val ownItems: Set<String> = emptySet(), private val ownTables: Map<String, LootSpec> = emptyMap()) {
    val format = LootFormat.of(minecraft)

    private val idRegex = Regex("^[a-z0-9_.-]+:[a-z0-9_./-]+$")

    fun registryName(element: String): String =
        element.replace(Regex("([a-z0-9])([A-Z])"), "$1_$2").lowercase()

    /** `minecraft:stone` stays; a bare name of one of the mod's own elements becomes `modid:name`. */
    fun resolveId(raw: String): String {
        val t = raw.trim().removePrefix("#")
        if (':' in t) return t.lowercase()
        if (t in ownItems) return "$modId:${registryName(t)}"
        return t.lowercase()
    }

    fun problems(name: String, lootType: String, spec: LootSpec): List<LootProblem> {
        val out = ArrayList<LootProblem>()
        fun bad(m: String) { out += LootProblem(m) }
        if (spec.pools.isEmpty()) bad("Loot table has no pools.")
        spec.pools.forEachIndexed { pi, p ->
            val at = "Pool ${pi + 1}"
            if (p.rollsMin < 0 || p.rollsMax < p.rollsMin) bad("$at: rolls must be 0 or more and the minimum cannot exceed the maximum.")
            if (p.bonusMin < 0 || p.bonusMax < p.bonusMin) bad("$at: bonus rolls must be 0 or more and the minimum cannot exceed the maximum.")
            if (p.entries.isEmpty()) bad("$at has no entries.")
            checkKinds(at, p.conditions.map { it.type to it.params }, true, ::bad)
            p.entries.forEachIndexed { ei, e ->
                val ea = "$at, entry ${ei + 1}"
                if (e.type !in LootCatalog.entryTypes) bad("$ea: unknown entry type '${e.type}'.")
                if (e.weight < 1) bad("$ea: weight must be at least 1.")
                if (e.type != "empty") {
                    val id = resolveId(e.name)
                    if (e.name.isBlank()) bad("$ea: no ${if (e.type == "tag") "tag" else if (e.type == "loot_table") "loot table" else "item"} chosen.")
                    else if (!idRegex.matches(id)) bad("$ea: '${e.name}' is not a valid identifier (use something like minecraft:diamond or ${modId}:ruby).")
                }
                checkKinds(ea, e.conditions.map { it.type to it.params }, true, ::bad)
                checkKinds(ea, e.functions.map { it.type to it.params }, false, ::bad)
            }
        }
        // a table that refers to itself, directly or through other tables of this mod, never finishes
        val self = "$modId:${selfPath(lootType, name)}"
        if (reaches(self, spec, mutableSetOf(), self)) bad("Loot table refers to itself through its entries (a loop).")
        return out
    }

    private fun checkKinds(at: String, list: List<Pair<String, Map<String, String>>>, condition: Boolean, bad: (String) -> Unit) {
        list.forEach { (t, ps) ->
            val kind = if (condition) LootCatalog.condition(t) else LootCatalog.function(t)
            if (kind == null) { bad("$at: unknown ${if (condition) "condition" else "function"} '$t'."); return@forEach }
            kind.params.forEach { pr ->
                val v = ps[pr.key] ?: pr.default
                if (pr.options.isNotEmpty()) { if (v !in pr.options) bad("$at: ${kind.id}.${pr.key} must be one of ${pr.options.joinToString()}.") }
                else if (!pr.text) {
                    val d = v.toDoubleOrNull()
                    if (d == null) bad("$at: ${kind.id}.${pr.key} must be a number.")
                    else if ((pr.min != null && d < pr.min) || (pr.max != null && d > pr.max)) bad("$at: ${kind.id}.${pr.key} must be between ${pr.min} and ${pr.max}.")
                } else if (v.isBlank() || !idRegex.matches(resolveId(v))) bad("$at: ${kind.id}.${pr.key} needs an identifier like minecraft:diamond_pickaxe.")
            }
            if ((t == "set_count" || t == "looting_bonus" || t == "set_damage") && (ps["min"]?.toDoubleOrNull() ?: 0.0) > (ps["max"]?.toDoubleOrNull() ?: 0.0)) bad("$at: $t minimum cannot exceed its maximum.")
        }
    }

    private fun reaches(target: String, spec: LootSpec, seen: MutableSet<String>, from: String): Boolean {
        for (p in spec.pools) for (e in p.entries) {
            if (e.type != "loot_table") continue
            val id = resolveId(e.name)
            if (id == target) return true
            if (!seen.add(id)) continue
            val next = ownTables.entries.firstOrNull { (k, _) -> id == "$modId:${k}" }?.value ?: continue
            if (reaches(target, next, seen, id)) return true
        }
        return false
    }

    /** Path of a table inside the folder: block tables go under `blocks/`, entity tables under `entities/`, and so on. */
    fun selfPath(lootType: String, name: String): String {
        val n = registryName(name)
        return when (lootType) {
            "Block" -> "blocks/$n"; "Entity" -> "entities/$n"; "Chest" -> "chests/$n"; "Fishing" -> "gameplay/fishing/$n"
            else -> n
        }
    }

    fun render(name: String, lootType: String, spec: LootSpec): Pair<LootFile?, List<LootProblem>> {
        val probs = problems(name, lootType, spec)
        if (probs.isNotEmpty()) return null to probs
        val typeId = "minecraft:" + when (lootType) { "Block" -> "block"; "Entity" -> "entity"; "Chest" -> "chest"; "Fishing" -> "fishing"; "Gift" -> "gift"; "Barter" -> "barter"; else -> "generic" }
        val root = buildJsonObject {
            put("type", typeId)
            put("pools", buildJsonArray { spec.pools.forEach { add(pool(it)) } })
        }
        val text = PRETTY.encodeToString(JsonElement.serializer(), root) + "\n"
        return LootFile("data/$modId/${format.folder}/${selfPath(lootType, name)}.json", text) to emptyList()
    }

    private fun num(d: Double): JsonPrimitive = if (d == Math.rint(d) && Math.abs(d) < 1e9) JsonPrimitive(d.toLong()) else JsonPrimitive(d)
    private fun range(min: Double, max: Double): JsonElement =
        if (min == max) num(min) else buildJsonObject { put("type", "minecraft:uniform"); put("min", num(min)); put("max", num(max)) }

    private fun pool(p: LootPool) = buildJsonObject {
        put("rolls", range(p.rollsMin.toDouble(), p.rollsMax.toDouble()))
        if (p.bonusMin != 0 || p.bonusMax != 0) put("bonus_rolls", range(p.bonusMin.toDouble(), p.bonusMax.toDouble()))
        if (p.conditions.isNotEmpty()) put("conditions", buildJsonArray { p.conditions.forEach { add(condition(it)) } })
        put("entries", buildJsonArray { p.entries.forEach { add(entry(it)) } })
    }

    private fun entry(e: LootEntry) = buildJsonObject {
        put("type", "minecraft:" + e.type)
        val id = resolveId(e.name)
        when (e.type) {
            "item" -> put("name", id)
            "tag" -> { put("name", id); put("expand", true) }
            "loot_table" -> put(if (format == LootFormat.MODERN) "value" else "name", id)
        }
        if (e.weight != 1) put("weight", e.weight)
        if (e.quality != 0) put("quality", e.quality)
        if (e.conditions.isNotEmpty()) put("conditions", buildJsonArray { e.conditions.forEach { add(condition(it)) } })
        if (e.functions.isNotEmpty()) put("functions", buildJsonArray { e.functions.forEach { add(function(it)) } })
    }

    private fun d(m: Map<String, String>, k: String, default: String) = (m[k] ?: default).toDouble()

    private fun enchantPredicate(enchant: String) = buildJsonObject {
        if (format == LootFormat.LEGACY) {
            put("enchantments", buildJsonArray { add(buildJsonObject { put("enchantment", enchant); put("levels", buildJsonObject { put("min", 1) }) }) })
        } else {
            put("predicates", buildJsonObject {
                put("minecraft:enchantments", buildJsonArray { add(buildJsonObject { put("enchantments", enchant); put("levels", buildJsonObject { put("min", 1) }) }) })
            })
        }
    }

    private fun silk() = buildJsonObject {
        put("condition", "minecraft:match_tool"); put("predicate", enchantPredicate("minecraft:silk_touch"))
    }

    private fun condition(c: LootCondition): JsonObject {
        val ps = c.params
        return when (c.type) {
            "survives_explosion" -> buildJsonObject { put("condition", "minecraft:survives_explosion") }
            "random_chance" -> buildJsonObject { put("condition", "minecraft:random_chance"); put("chance", num(d(ps, "chance", "0.5"))) }
            "killed_by_player" -> buildJsonObject { put("condition", "minecraft:killed_by_player") }
            "silk_touch" -> silk()
            "no_silk_touch" -> buildJsonObject { put("condition", "minecraft:inverted"); put("term", silk()) }
            "match_tool" -> buildJsonObject {
                put("condition", "minecraft:match_tool")
                put("predicate", buildJsonObject { put("items", buildJsonArray { add(JsonPrimitive(resolveId(ps["item"] ?: ""))) }) })
            }
            "random_chance_looting" -> if (format == LootFormat.MODERN) buildJsonObject {
                put("condition", "minecraft:random_chance_with_enchanted_bonus")
                put("enchantment", "minecraft:looting")
                put("unenchanted_chance", num(d(ps, "chance", "0.1")))
                put("enchanted_chance", buildJsonObject { put("type", "minecraft:linear"); put("base", num(d(ps, "chance", "0.1") + d(ps, "perLevel", "0.05"))); put("per_level_above_first", num(d(ps, "perLevel", "0.05"))) })
            } else buildJsonObject {
                put("condition", "minecraft:random_chance_with_looting"); put("chance", num(d(ps, "chance", "0.1"))); put("looting_multiplier", num(d(ps, "perLevel", "0.05")))
            }
            "table_bonus_fortune" -> buildJsonObject {
                put("condition", "minecraft:table_bonus"); put("enchantment", "minecraft:fortune")
                put("chances", buildJsonArray { listOf("chance0", "chance1", "chance2", "chance3").forEach { add(num(d(ps, it, "0.1"))) } })
            }
            "raining" -> buildJsonObject { put("condition", "minecraft:weather_check"); put("raining", true) }
            else -> error("unknown loot condition ${c.type}")
        }
    }

    private fun function(f: LootFunction): JsonObject {
        val ps = f.params
        return when (f.type) {
            "set_count" -> buildJsonObject { put("function", "minecraft:set_count"); put("count", range(d(ps, "min", "1"), d(ps, "max", "1"))) }
            "explosion_decay" -> buildJsonObject { put("function", "minecraft:explosion_decay") }
            "fortune_bonus" -> buildJsonObject {
                put("function", "minecraft:apply_bonus"); put("enchantment", "minecraft:fortune")
                val formula = ps["formula"] ?: "ore_drops"
                put("formula", "minecraft:$formula")
                when (formula) {
                    "uniform_bonus_count" -> put("parameters", buildJsonObject { put("bonusMultiplier", num(d(ps, "bonusMultiplier", "1"))) })
                    "binomial_with_bonus_count" -> put("parameters", buildJsonObject { put("extra", num(d(ps, "extra", "1"))); put("probability", num(d(ps, "probability", "0.5"))) })
                }
            }
            "looting_bonus" -> if (format == LootFormat.MODERN) buildJsonObject {
                put("function", "minecraft:enchanted_count_increase"); put("enchantment", "minecraft:looting")
                put("count", range(d(ps, "min", "0"), d(ps, "max", "1")))
                if (d(ps, "limit", "0") > 0) put("limit", num(d(ps, "limit", "0")))
            } else buildJsonObject {
                put("function", "minecraft:looting_enchant"); put("count", range(d(ps, "min", "0"), d(ps, "max", "1")))
                if (d(ps, "limit", "0") > 0) put("limit", num(d(ps, "limit", "0")))
            }
            "furnace_smelt" -> buildJsonObject { put("function", "minecraft:furnace_smelt") }
            "set_damage" -> buildJsonObject { put("function", "minecraft:set_damage"); put("damage", range(d(ps, "min", "0.5"), d(ps, "max", "1.0"))) }
            "limit_count" -> buildJsonObject { put("function", "minecraft:limit_count"); put("limit", buildJsonObject { put("max", num(d(ps, "max", "64"))) }) }
            else -> error("unknown loot function ${f.type}")
        }
    }

    companion object {
        private val PRETTY = Json { prettyPrint = true; prettyPrintIndent = "  " }
    }
}
