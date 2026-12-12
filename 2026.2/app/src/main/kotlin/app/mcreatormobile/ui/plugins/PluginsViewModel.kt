package app.mcreatormobile.ui.plugins

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.mcreatormobile.MobileCreatorApp
import app.mcreatormobile.R
import app.mcreatormobile.plugins.CompatReport
import app.mcreatormobile.plugins.Compatibility
import app.mcreatormobile.plugins.PluginDoctor
import app.mcreatormobile.workspace.codegen.ftl.TemplateGenerator
import app.mcreatormobile.plugins.InstalledPlugin
import app.mcreatormobile.plugins.PluginReport
import app.mcreatormobile.ui.common.UiEvent
import app.mcreatormobile.ui.common.userMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

data class PendingPlugin(val report: PluginReport, val replacesVersion: String?)

class PluginsViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as MobileCreatorApp).container
    private val upload = File(app.cacheDir, "plugin-upload.zip")

    private val _plugins = MutableStateFlow<List<InstalledPlugin>>(emptyList())
    val plugins: StateFlow<List<InstalledPlugin>> = _plugins.asStateFlow()

    private val _pending = MutableStateFlow<PendingPlugin?>(null)
    val pending: StateFlow<PendingPlugin?> = _pending.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    /** Parse-only check of an installed plugin (nothing from it is run), see [PluginDoctor]. */
    private val doctor = PluginDoctor(c.plugins, TemplateGenerator.SUPPORTED_TYPES + setOf("item", "livingentity"))
    private val _report = MutableStateFlow<CompatReport?>(null)
    val report: StateFlow<CompatReport?> = _report.asStateFlow()
    private val _checking = MutableStateFlow<String?>(null)
    val checking: StateFlow<String?> = _checking.asStateFlow()

    fun check(id: String) {
        if (_checking.value != null) return
        _checking.value = id
        viewModelScope.launch(Dispatchers.IO) {
            try { _report.value = doctor.inspect(id) }
            catch (e: Throwable) { _events.tryEmit(UiEvent.Error(e.userMessage())) }
            finally { _checking.value = null }
        }
    }

    fun closeReport() { _report.value = null }

    init { refresh() }

    private fun io(block: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try { block() } catch (e: Exception) { _events.tryEmit(UiEvent.Error(e.userMessage())) }
        }
    }

    fun refresh() = io { _plugins.value = c.plugins.list() }

    /**
     * Installs every chosen ZIP straight away (generators are detected from the ZIP itself and appear in the workspace
     * generator list). Only a plugin that is incompatible or ships Java code waits for an explicit confirmation.
     */
    fun addAll(uris: List<Uri>) = io {
        val resolver = getApplication<Application>().contentResolver
        var installed = 0
        for (uri in uris) {
            val input = resolver.openInputStream(uri) ?: continue
            input.use { i -> upload.outputStream().use { o -> i.copyTo(o) } }
            val report = c.plugins.analyze(upload)
            if (report.compatibility == Compatibility.INCOMPATIBLE || report.hasJavaCode) {
                _pending.value = PendingPlugin(report, c.plugins.installedVersion(report.manifest.id))
                break
            }
            c.plugins.install(upload)
            upload.delete()
            installed++
        }
        c.refreshGenerators()
        _plugins.value = c.plugins.list()
        if (installed > 0) _events.tryEmit(UiEvent.Message(R.string.plugin_installed))
    }

    fun confirm() = io {
        c.plugins.install(upload)
        upload.delete()
        _pending.value = null
        c.refreshGenerators()
        _plugins.value = c.plugins.list()
        _events.tryEmit(UiEvent.Message(R.string.plugin_installed))
    }

    fun cancelPending() { _pending.value = null; upload.delete() }

    fun setEnabled(id: String, on: Boolean) = io {
        c.plugins.setEnabled(id, on)
        c.refreshGenerators()
        _plugins.value = c.plugins.list()
    }

    fun remove(id: String) = io {
        c.plugins.remove(id)
        c.refreshGenerators()
        _plugins.value = c.plugins.list()
    }
}
