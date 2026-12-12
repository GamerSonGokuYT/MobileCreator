package app.mcreatormobile.ui.workspace

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.mcreatormobile.MobileCreatorApp
import app.mcreatormobile.core.ErrorCode
import app.mcreatormobile.core.Field
import app.mcreatormobile.core.Validation
import app.mcreatormobile.core.ValidationException
import app.mcreatormobile.ui.common.UiEvent
import app.mcreatormobile.ui.common.userMessage
import app.mcreatormobile.workspace.WorkspaceDraft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class NewWorkspaceViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as MobileCreatorApp).container
    val generators = c.generators.all

    private val _draft = MutableStateFlow(
        WorkspaceDraft(
            generatorId = c.settings.settings.value.defaultGeneratorId
                .takeIf { c.generators.find(it) != null } ?: generators.first().id,
        ),
    )
    val draft: StateFlow<WorkspaceDraft> = _draft.asStateFlow()

    private val _errors = MutableStateFlow<Map<Field, ErrorCode>>(emptyMap())
    val errors: StateFlow<Map<Field, ErrorCode>> = _errors.asStateFlow()

    private val _created = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val created: SharedFlow<String> = _created.asSharedFlow()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private var modIdTouched = false
    private var packageTouched = false

    fun onChange(new: WorkspaceDraft) {
        val old = _draft.value
        if (new.modId != old.modId) modIdTouched = true
        if (new.packageName != old.packageName) packageTouched = true
        var d = new
        if (new.name != old.name && !modIdTouched) d = d.copy(modId = Validation.suggestModId(new.name))
        if (!packageTouched && d.modId != old.modId) {
            d = d.copy(packageName = if (d.modId.isEmpty()) "" else "com.example.${d.modId}")
        }
        _draft.value = d
        if (_errors.value.isNotEmpty()) _errors.value = emptyMap()
    }

    fun create() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val meta = c.workspaces.create(_draft.value)
                _created.emit(meta.id)
            } catch (e: ValidationException) {
                _errors.value = e.errors
            } catch (e: Exception) {
                _events.tryEmit(UiEvent.Error(e.userMessage()))
            }
        }
    }
}
