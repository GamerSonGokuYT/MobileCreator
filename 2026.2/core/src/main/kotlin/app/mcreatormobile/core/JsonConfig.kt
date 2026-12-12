package app.mcreatormobile.core

import kotlinx.serialization.json.Json

/** Single shared JSON configuration so every stored file uses the same format rules. */
object JsonConfig {
    val json: Json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
}
