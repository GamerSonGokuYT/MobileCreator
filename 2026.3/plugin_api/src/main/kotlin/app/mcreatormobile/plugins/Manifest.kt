package app.mcreatormobile.plugins

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

class InvalidPluginException(message: String) : Exception(message)

/** MCreator plugin.json (documented fields: id, minversion, weight, info{name,description,author}). */
data class PluginManifest(
    val id: String,
    val name: String,
    val description: String,
    val author: String,
    val version: String,
    /** Numeric MCreator version, e.g. 2026200000 for 2026.2 (format observed in the wiki example 2020200000 = 2020.2). */
    val minVersion: Long?,
    /** Present in newer plugin.json files: explicit list like ["2026.2"]. */
    val supportedVersions: List<String>,
    val weight: Int,
    /** True when plugin.json declares a Java plugin class (desktop code). */
    val declaresJava: Boolean,
    /** Ids of plugins that must be installed for this one to load (`"dependencies": ["other_plugin"]`). */
    val dependencies: List<String> = emptyList(),
    /** Fully qualified class named by `"javaplugin"`. Never loaded by this app. */
    val javaPlugin: String? = null,
    val credits: String = "",
    /** `info.updateJSONURL`; shown only, never fetched automatically. */
    val updateUrl: String? = null,
    val pluginPageId: Long? = null,
) {
    companion object {
        private val idRegex = Regex("^[A-Za-z0-9][A-Za-z0-9_.\\-]{0,63}$")

        fun parse(text: String): PluginManifest {
            val root = try {
                Json.parseToJsonElement(text).jsonObject
            } catch (e: Exception) {
                throw InvalidPluginException("plugin.json is not valid JSON: ${e.message}")
            }
            val id = root.str("id") ?: throw InvalidPluginException("plugin.json has no \"id\"")
            if (!idRegex.matches(id)) throw InvalidPluginException("Unsafe plugin id: $id")
            val info = root["info"] as? JsonObject
            val versions = (root["supportedversions"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                ?.map { normalizeVersion(it) }
                .orEmpty()
            val version = root.str("version") ?: info?.str("version") ?: "unknown"
            return PluginManifest(
                id = id,
                name = info?.str("name") ?: id,
                description = info?.str("description").orEmpty(),
                author = info?.str("author") ?: info?.str("authors").orEmpty(),
                version = version,
                minVersion = (root["minversion"] as? JsonPrimitive)?.let { it.longOrNull ?: it.contentOrNull?.toLongOrNull() },
                supportedVersions = versions,
                weight = (root["weight"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull() ?: 0,
                declaresJava = root.containsKey("javaplugin"),
                dependencies = (root["dependencies"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }
                    ?.filter { it.isNotEmpty() }?.distinct().orEmpty(),
                javaPlugin = root.str("javaplugin"),
                credits = info?.str("credits").orEmpty(),
                updateUrl = info?.str("updateJSONURL"),
                pluginPageId = (info?.get("pluginPageID") as? JsonPrimitive)?.let { it.longOrNull ?: it.contentOrNull?.toLongOrNull() },
            )
        }

        /**
         * Real plugin.json files list MCreator versions as integers such as 2026002 (= 2026.2, year * 1000 + minor).
         * Plain "2026.2"-style strings are kept as they are.
         */
        fun normalizeVersion(raw: String): String {
            val n = raw.toLongOrNull() ?: return raw
            if (n in 1_000_000L..9_999_999L) return "${n / 1000}.${n % 1000}"
            return raw
        }

        private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    }
}

enum class Compatibility { DECLARED_COMPATIBLE, NOT_DECLARED, INCOMPATIBLE }

object MCreatorVersion {
    const val TARGET = "2026.3"
    const val TARGET_NUMERIC = 2026300000L

    /** The previous minor version. A plugin that only declares it is not rejected, but it is not declared compatible either. */
    const val PREVIOUS = "2026.2"

    /** Based only on what plugin.json states; it is not a guarantee that the plugin works here. */
    fun check(m: PluginManifest): Compatibility = when {
        m.supportedVersions.isNotEmpty() ->
            when {
                m.supportedVersions.any { it == TARGET || it.startsWith("$TARGET.") } -> Compatibility.DECLARED_COMPATIBLE
                // MCreator 2026.3 changed the generator format slightly (template variable "types", base types in the element YAML),
                // so a plugin written only for 2026.2 may work, but nothing says it does: shown as "compatibility unknown", still installable.
                m.supportedVersions.any { it == PREVIOUS || it.startsWith("$PREVIOUS.") } -> Compatibility.NOT_DECLARED
                else -> Compatibility.INCOMPATIBLE
            }
        m.minVersion != null -> if (m.minVersion <= TARGET_NUMERIC) Compatibility.DECLARED_COMPATIBLE else Compatibility.INCOMPATIBLE
        else -> Compatibility.NOT_DECLARED
    }
}
