package app.mcreatormobile.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File

@Serializable
enum class ThemeMode { SYSTEM, LIGHT, DARK, AMOLED }

/** Every field here is wired to real behaviour in the app. Do not add settings that do nothing. */
@Serializable
data class AppSettings(
    val schemaVersion: Int = 1,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** ARGB colour. */
    val accentColor: Long = 0xFF4CAF50L,
    /** Colour theme id (see ui/theme/Themes.kt). "classic" uses [accentColor]; the others bring their own palette. */
    val themeId: String = "classic",
    /** BCP-47 tag, or empty for "follow the system language" (falls back to English). */
    val languageTag: String = "",
    val autoSave: Boolean = true,
    val autoBackup: Boolean = true,
    /** Gradle daemon heap in MiB. Android still controls the app process heap separately. */
    val gradleHeapMb: Int = 2048,
    /** Maximum Gradle worker processes. Mobile default is deliberately conservative. */
    val gradleWorkers: Int = 1,
    /** Per Gradle invocation timeout in minutes. */
    val buildTimeoutMinutes: Int = 45,
    val detailedBuildLogs: Boolean = true,
    val animationsEnabled: Boolean = true,
    val defaultGeneratorId: String = DEFAULT_GENERATOR_ID,
    /** Persisted SAF tree URI for JAR export; null means Download/MobileCreator. */
    val exportTreeUri: String? = null,
) {
    companion object {
        const val DEFAULT_GENERATOR_ID = "neoforge-26.1.2"
    }
}

class SettingsStore(private val file: File) {
    private val state = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = state.asStateFlow()

    @Synchronized
    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(state.value)
        if (next == state.value) return
        AtomicFiles.writeText(file, JsonConfig.json.encodeToString(next)) { text ->
            runCatching { JsonConfig.json.decodeFromString<AppSettings>(text) }.isSuccess
        }
        state.value = next
    }

    private fun load(): AppSettings = try {
        if (!file.exists()) AppSettings()
        else AtomicFiles.readWithRecovery(file) { JsonConfig.json.decodeFromString<AppSettings>(it) }
    } catch (_: Exception) {
        AppSettings()
    }
}
