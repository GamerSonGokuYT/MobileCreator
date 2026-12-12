package app.mcreatormobile.ui.settings

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import app.mcreatormobile.MobileCreatorApp
import app.mcreatormobile.applyLanguage
import app.mcreatormobile.core.AppSettings
import app.mcreatormobile.core.ThemeMode
import kotlinx.coroutines.flow.StateFlow

class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as MobileCreatorApp).container
    val settings: StateFlow<AppSettings> = c.settings.settings
    val generators = c.generators.all
    val totalRamMb: Int get() = c.systemInfo().totalRamMb.toInt()
    val recommendedHeapMb: Int get() = app.mcreatormobile.gradle.MemoryBudget.recommendedHeap(totalRamMb)

    fun setTheme(mode: ThemeMode) = c.settings.update { it.copy(themeMode = mode) }
    fun setAccent(color: Long) = c.settings.update { it.copy(accentColor = color) }
    fun setThemeId(id: String) = c.settings.update { it.copy(themeId = id) }
    fun setAutoSave(on: Boolean) = c.settings.update { it.copy(autoSave = on) }
    fun setAutoBackup(on: Boolean) = c.settings.update { it.copy(autoBackup = on) }
    fun setGradleHeap(mb: Int) = c.settings.update { it.copy(gradleHeapMb = mb.coerceIn(app.mcreatormobile.gradle.MemoryBudget.MIN_HEAP_MB, app.mcreatormobile.gradle.MemoryBudget.MAX_HEAP_MB)) }
    fun setGradleWorkers(count: Int) = c.settings.update { it.copy(gradleWorkers = count.coerceIn(1, 4)) }
    fun setBuildTimeout(minutes: Int) = c.settings.update { it.copy(buildTimeoutMinutes = minutes.coerceIn(15, 90)) }
    fun setDetailedLogs(on: Boolean) = c.settings.update { it.copy(detailedBuildLogs = on) }
    fun setAnimations(on: Boolean) = c.settings.update { it.copy(animationsEnabled = on) }
    fun setDefaultGenerator(id: String) = c.settings.update { it.copy(defaultGeneratorId = id) }

    fun setLanguage(tag: String) {
        c.settings.update { it.copy(languageTag = tag) }
        applyLanguage(tag)
    }

    /** Persists read/write access to the chosen folder so it survives restarts. */
    fun setExportFolder(uri: Uri) {
        val resolver = getApplication<Application>().contentResolver
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        resolver.takePersistableUriPermission(uri, flags)
        c.settings.settings.value.exportTreeUri?.let { old ->
            if (old != uri.toString()) runCatching {
                resolver.releasePersistableUriPermission(Uri.parse(old), flags)
            }
        }
        c.settings.update { it.copy(exportTreeUri = uri.toString()) }
    }

    fun resetExportFolder() {
        val resolver = getApplication<Application>().contentResolver
        c.settings.settings.value.exportTreeUri?.let { old ->
            runCatching {
                resolver.releasePersistableUriPermission(
                    Uri.parse(old), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
        }
        c.settings.update { it.copy(exportTreeUri = null) }
    }
}
