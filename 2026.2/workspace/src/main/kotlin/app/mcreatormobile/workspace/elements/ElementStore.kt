package app.mcreatormobile.workspace.elements

import app.mcreatormobile.core.AtomicFiles
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File

data class ModElement(val name: String, val typeId: String, val values: Map<String, String>)

enum class ElementError { REQUIRED, INVALID_NAME, NOT_NUMBER, OUT_OF_RANGE, BAD_FORMAT, DUPLICATE, UNKNOWN_TYPE }

class ElementValidationException(val errors: Map<String, ElementError>) : Exception("Invalid element: $errors")

data class ElementEntry(val fileName: String, val element: ModElement?, val error: String?)

/**
 * Stores the mod elements of one workspace as `elements/<name>.json` (crash-safe, with `.bak` recovery).
 * An element's file name is its registry name, so names are lowercase and valid Minecraft identifiers.
 * Values are kept as text and checked against the [ElementTypes] spec.
 */
class ElementStore(private val dir: File) {
    companion object {
        private val nameRegex = Regex("^[a-z][a-z0-9_]{0,63}$")
        const val SCHEMA = 1
        fun isValidName(n: String) = nameRegex.matches(n)
    }

    private fun file(name: String): File {
        require(isValidName(name)) { "Invalid element name" }
        return File(dir, "$name.json")
    }

    fun validate(e: ModElement, creating: Boolean): Map<String, ElementError> {
        val errors = linkedMapOf<String, ElementError>()
        if (e.name.isBlank()) errors["name"] = ElementError.REQUIRED
        else if (!isValidName(e.name)) errors["name"] = ElementError.INVALID_NAME
        else if (creating && file(e.name).exists()) errors["name"] = ElementError.DUPLICATE
        val type = ElementTypes.find(e.typeId)
        if (type == null) { errors["type"] = ElementError.UNKNOWN_TYPE; return errors }
        val effective = type.fields.associate { it.key to (e.values[it.key] ?: it.default) }
        for (f in type.fields) {
            if (!f.isVisible(effective)) continue
            val v = e.values[f.key] ?: f.default
            when (f.kind) {
                FieldKind.TEXT -> f.linePattern?.let { p ->
                    val re = Regex(p)
                    if (v.lines().any { it.isNotBlank() && !re.matches(it.trim()) }) errors[f.key] = ElementError.BAD_FORMAT
                }
                FieldKind.CHOICE -> if (v !in f.options) errors[f.key] = ElementError.OUT_OF_RANGE
                FieldKind.BOOL -> if (v != "true" && v != "false") errors[f.key] = ElementError.NOT_NUMBER
                FieldKind.INT, FieldKind.DECIMAL -> {
                    val n = if (f.kind == FieldKind.INT) v.trim().toLongOrNull()?.toDouble() else v.trim().toDoubleOrNull()
                    if (n == null || n.isNaN() || n.isInfinite()) errors[f.key] = ElementError.NOT_NUMBER
                    else if ((f.min != null && n < f.min) || (f.max != null && n > f.max)) errors[f.key] = ElementError.OUT_OF_RANGE
                }
            }
        }

        // Cross-field checks catch values that are individually valid but would make invalid game data.
        fun value(key: String) = effective[key].orEmpty()
        fun int(key: String) = value(key).toIntOrNull()
        fun required(vararg keys: String) {
            keys.filter { value(it).isBlank() }.forEach { errors[it] = ElementError.REQUIRED }
        }
        when (e.typeId) {
            // A fresh recipe is empty on purpose; its ingredients are checked when it is saved from the editor.
            "recipe" -> if (!creating) when (value("recipeType")) {
                "Crafting" -> {
                    if ((0..8).none { value("slot$it").isNotBlank() }) errors["slot0"] = ElementError.REQUIRED
                    required("recipeReturnStack")
                }
                "Smelting", "Blasting", "Smoking", "Campfire cooking", "Stone cutting" ->
                    required("smeltingInputStack", "smeltingReturnStack")
                "Smithing" -> required("smithingBase", "smithingAddition", "smeltingReturnStack")
            }
            "loottable" -> {
                // the visual editor's text must be readable; its contents are checked in full when the mod is built
                if (value("lootSpec").isNotBlank() && app.mcreatormobile.workspace.loot.LootSpec.parse(value("lootSpec")) == null) errors["lootSpec"] = ElementError.BAD_FORMAT
                val min = int("minrolls"); val max = int("maxrolls")
                if (min != null && max != null && min > max) errors["maxrolls"] = ElementError.OUT_OF_RANGE
                val minBonus = int("minbonusrolls"); val maxBonus = int("maxbonusrolls")
                if (minBonus != null && maxBonus != null && minBonus > maxBonus) errors["maxbonusrolls"] = ElementError.OUT_OF_RANGE
                value("entries").lineSequence().forEachIndexed { index, line ->
                    if (line.isBlank()) return@forEachIndexed
                    val parts = line.trim().split(Regex("\\s+"))
                    val weight = parts.getOrNull(1)?.toIntOrNull() ?: 1
                    val minCount = parts.getOrNull(2)?.toIntOrNull() ?: 1
                    val maxCount = parts.getOrNull(3)?.toIntOrNull() ?: minCount
                    if (parts.size !in 1..4 || parts.firstOrNull().isNullOrBlank()) errors["entries"] = ElementError.BAD_FORMAT
                    else if (weight < 1 || minCount < 0 || maxCount < minCount) errors["entries"] = ElementError.OUT_OF_RANGE
                }
            }
            "mob" -> {
                val min = int("minNumberOfMobsPerGroup"); val max = int("maxNumberOfMobsPerGroup")
                if (min != null && max != null && min > max) errors["maxNumberOfMobsPerGroup"] = ElementError.OUT_OF_RANGE
            }
            "armor" -> if (listOf("enableHelmet", "enableBody", "enableLeggings", "enableBoots").none { value(it) == "true" }) {
                errors["enableHelmet"] = ElementError.REQUIRED
            }
            "itemextension" -> if ((value("enableFuel") == "true" || (value("compostLayerChance").toDoubleOrNull() ?: 0.0) > 0.0) && value("item").isBlank()) {
                errors["item"] = ElementError.REQUIRED
            }
            "potion" -> value("effects").lineSequence().forEach { line ->
                if (line.isBlank()) return@forEach
                val parts = line.trim().split(Regex("\\s+"))
                val duration = parts.getOrNull(1)?.toIntOrNull()
                val amplifier = parts.getOrNull(2)?.toIntOrNull()
                if (duration != null && duration < 1 || amplifier != null && amplifier < 0) errors["effects"] = ElementError.OUT_OF_RANGE
            }
        }
        return errors
    }

    /** New element filled with the defaults of [type]. */
    fun blank(name: String, type: ElementType) = ModElement(name, type.id, type.fields.associate { it.key to it.default })

    fun create(e: ModElement): ModElement = write(e, creating = true)

    fun update(e: ModElement): ModElement {
        if (!file(e.name).exists()) throw NoSuchElementException("Element not found: ${e.name}")
        return write(e, creating = false)
    }

    private fun write(e: ModElement, creating: Boolean): ModElement {
        val errors = validate(e, creating)
        if (errors.isNotEmpty()) throw ElementValidationException(errors)
        val type = ElementTypes.find(e.typeId)!!
        val clean = e.copy(values = type.fields.associate { it.key to (e.values[it.key] ?: it.default).trim() })
        val json = buildJsonObject {
            put("schemaVersion", SCHEMA)
            put("type", clean.typeId)
            put("name", clean.name)
            put("values", buildJsonObject { clean.values.forEach { (k, v) -> put(k, v) } })
        }
        AtomicFiles.writeText(file(e.name), Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), json)) { runCatching { parse(it) }.isSuccess }
        return clean
    }

    private fun parse(text: String): ModElement {
        val o = Json.parseToJsonElement(text).jsonObject
        val name = o["name"]!!.jsonPrimitive.content
        val type = o["type"]!!.jsonPrimitive.content
        val values = (o["values"] as? JsonObject)?.mapValues { (it.value as? JsonPrimitive)?.contentOrNull.orEmpty() }.orEmpty()
        require(isValidName(name)) { "Bad element name in file" }
        return ModElement(name, type, values)
    }

    fun get(name: String): ModElement = AtomicFiles.readWithRecovery(file(name), ::parse)

    fun list(): List<ElementEntry> =
        dir.listFiles { f -> f.isFile && f.extension == "json" && !f.name.startsWith(".") }.orEmpty().sortedBy { it.name }.map { f ->
            try {
                ElementEntry(f.name, AtomicFiles.readWithRecovery(f, ::parse), null)
            } catch (ex: Exception) {
                ElementEntry(f.name, null, ex.message ?: ex::class.java.simpleName)
            }
        }

    fun delete(name: String) {
        file(name).delete()
        File(dir, "$name.json.bak").delete()
    }
}
