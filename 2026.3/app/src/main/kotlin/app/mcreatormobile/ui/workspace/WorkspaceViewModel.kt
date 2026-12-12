package app.mcreatormobile.ui.workspace

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import app.mcreatormobile.MobileCreatorApp
import app.mcreatormobile.R
import app.mcreatormobile.core.ErrorCode
import app.mcreatormobile.core.Field
import app.mcreatormobile.core.ValidationException
import app.mcreatormobile.generators.GeneratorDescriptor
import app.mcreatormobile.ui.common.UiEvent
import app.mcreatormobile.ui.common.userMessage
import app.mcreatormobile.workspace.BackupInfo
import app.mcreatormobile.workspace.WorkspaceDraft
import app.mcreatormobile.workspace.WorkspaceMeta
import app.mcreatormobile.workspace.toDraft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

data class WorkspaceUi(
    val meta: WorkspaceMeta? = null,
    val draft: WorkspaceDraft = WorkspaceDraft(),
    val errors: Map<Field, ErrorCode> = emptyMap(),
    val backups: List<BackupInfo> = emptyList(),
    val dirty: Boolean = false,
    val loadError: String? = null,
)

class WorkspaceViewModel(app: Application, handle: SavedStateHandle) : AndroidViewModel(app) {
    private val c = (app as MobileCreatorApp).container
    private val resolver get() = getApplication<Application>().contentResolver
    val id: String = checkNotNull(handle["id"])
    val generators: List<GeneratorDescriptor> = c.generators.all

    private val _ui = MutableStateFlow(WorkspaceUi())
    val ui: StateFlow<WorkspaceUi> = _ui.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private var autosaveJob: Job? = null

    init { load() }

    fun generator(id: String): GeneratorDescriptor? = c.generators.find(id)

    private fun load() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val meta = c.workspaces.load(id)
                if (c.settings.settings.value.autoBackup) autoBackupIfDue()
                _ui.value = WorkspaceUi(meta = meta, draft = meta.toDraft(), backups = c.workspaces.listBackups(id))
            } catch (e: Exception) {
                _ui.value = WorkspaceUi(loadError = e.userMessage())
            }
        }
    }

    /** Daily automatic backup: runs when the workspace is opened and the newest backup is >24h old. */
    private fun autoBackupIfDue() {
        val newest = c.workspaces.listBackups(id).firstOrNull()?.createdAt ?: 0L
        if (System.currentTimeMillis() - newest > 24L * 60 * 60 * 1000) c.workspaces.backup(id)
    }

    fun onChange(draft: WorkspaceDraft) {
        _ui.value = _ui.value.copy(draft = draft, dirty = true, errors = emptyMap())
        if (c.settings.settings.value.autoSave) {
            autosaveJob?.cancel()
            autosaveJob = viewModelScope.launch {
                delay(800)
                withIO { saveNow() }
            }
        }
    }

    fun save() {
        autosaveJob?.cancel()
        viewModelScope.launch(Dispatchers.IO) { saveNow() }
    }

    private suspend fun <T> withIO(block: () -> T): T = kotlinx.coroutines.withContext(Dispatchers.IO) { block() }

    private fun saveNow() {
        val draft = _ui.value.draft
        try {
            val oldGenerator = _ui.value.meta?.generatorId
            val meta = c.workspaces.update(id, draft)
            _ui.value = _ui.value.copy(meta = meta, dirty = _ui.value.draft != draft, errors = emptyMap())
            if (oldGenerator != null && oldGenerator != meta.generatorId) {
                // a backup of the old state was made by the manager; elements are kept, options the new generator ignores are flagged in the editor
                _ui.value = _ui.value.copy(backups = c.workspaces.listBackups(id))
                _events.tryEmit(UiEvent.Message(R.string.migration_done))
            }
        } catch (e: ValidationException) {
            _ui.value = _ui.value.copy(errors = e.errors)
        } catch (e: Exception) {
            _events.tryEmit(UiEvent.Error(e.userMessage()))
        }
    }

    fun backup() = io {
        c.workspaces.backup(id)
        _ui.value = _ui.value.copy(backups = c.workspaces.listBackups(id))
        _events.tryEmit(UiEvent.Message(R.string.backup_created))
    }

    fun restore(file: File) = io {
        c.workspaces.restore(id, file)
        val meta = c.workspaces.load(id)
        _ui.value = WorkspaceUi(meta = meta, draft = meta.toDraft(), backups = c.workspaces.listBackups(id))
    }

    fun export(uri: Uri) = io {
        val out = resolver.openOutputStream(uri, "wt") ?: error("Cannot open destination")
        out.use { c.workspaces.exportTo(id, it) }
        _events.tryEmit(UiEvent.Message(R.string.export_done))
    }

    private fun io(block: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try { block() } catch (e: Exception) { _events.tryEmit(UiEvent.Error(e.userMessage())) }
        }
    }

    override fun onCleared() {
        // Flush pending edits so closing the screen never loses typed changes (when auto-save is on).
        val state = _ui.value
        if (state.dirty && state.meta != null && c.settings.settings.value.autoSave) {
            try { c.workspaces.update(id, state.draft) } catch (_: Exception) { }
        }
    }
}
