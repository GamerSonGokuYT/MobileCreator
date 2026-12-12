package app.mcreatormobile.ui.home

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.mcreatormobile.MobileCreatorApp
import app.mcreatormobile.R
import app.mcreatormobile.ui.common.UiEvent
import app.mcreatormobile.ui.common.userMessage
import app.mcreatormobile.workspace.WorkspaceEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class HomeViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as MobileCreatorApp).container
    private val resolver get() = getApplication<Application>().contentResolver

    private val _items = MutableStateFlow<List<WorkspaceEntry>>(emptyList())
    val items: StateFlow<List<WorkspaceEntry>> = _items.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    fun generatorName(id: String): String = c.generators.find(id)?.displayName ?: id

    private fun io(block: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try { block() } catch (e: Exception) { _events.tryEmit(UiEvent.Error(e.userMessage())) }
        }
    }

    fun refresh() = io { _items.value = c.workspaces.list() }

    fun delete(id: String) = io { c.workspaces.delete(id); _items.value = c.workspaces.list() }

    fun duplicate(id: String, newName: String) = io {
        c.workspaces.duplicate(id, newName); _items.value = c.workspaces.list()
    }

    fun backup(id: String) = io {
        c.workspaces.backup(id); _events.tryEmit(UiEvent.Message(R.string.backup_created))
    }

    fun export(id: String, uri: Uri) = io {
        val out = resolver.openOutputStream(uri, "wt") ?: error("Cannot open destination")
        out.use { c.workspaces.exportTo(id, it) }
        _events.tryEmit(UiEvent.Message(R.string.export_done))
    }

    fun import(uri: Uri) = io {
        val input = resolver.openInputStream(uri) ?: error("Cannot open file")
        input.use { c.workspaces.importFrom(it) }
        _items.value = c.workspaces.list()
        _events.tryEmit(UiEvent.Message(R.string.import_done))
    }
}
