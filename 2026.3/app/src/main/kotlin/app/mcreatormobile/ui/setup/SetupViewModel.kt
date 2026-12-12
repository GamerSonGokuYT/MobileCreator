package app.mcreatormobile.ui.setup

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import app.mcreatormobile.MobileCreatorApp
import app.mcreatormobile.SetupWorker
import app.mcreatormobile.gradle.ProgressEvent
import app.mcreatormobile.gradle.SetupItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class SetupViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as MobileCreatorApp).container
    val items: List<SetupItem> = c.setup.items
    val events: StateFlow<Map<String, ProgressEvent>> = c.tracker.events

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val _complete = MutableStateFlow(c.runtimeLayout.setupComplete.isFile)
    val complete: StateFlow<Boolean> = _complete.asStateFlow()

    private val observer = androidx.lifecycle.Observer<List<WorkInfo>> { infos ->
        _running.value = infos.any { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED }
        _complete.value = c.runtimeLayout.setupComplete.isFile
    }

    init {
        // Re-inspect the disk (this really runs the installed runtimes) so the UI never shows stale "ready".
        viewModelScope.launch(Dispatchers.IO) {
            if (c.tracker.events.value.isEmpty()) c.tracker.replaceAll(c.setup.status())
        }
        WorkManager.getInstance(app).getWorkInfosForUniqueWorkLiveData(SetupWorker.UNIQUE_NAME).observeForever(observer)
    }

    /** Starts (or resumes) setup. Safe to call repeatedly. */
    fun start(replace: Boolean = false) = SetupWorker.enqueue(getApplication(), replace)

    fun cancel() = SetupWorker.cancel(getApplication())

    fun remove(item: SetupItem) = io {
        item.java?.let { c.java.remove(it) }
        item.gradle?.let { c.gradle.remove(it) }
        c.runtimeLayout.setupComplete.delete()
        c.tracker.replaceAll(c.setup.status())
        _complete.value = false
    }

    fun repair(item: SetupItem) = io {
        c.runtimeLayout.setupComplete.delete()
        _complete.value = false
        val listener = app.mcreatormobile.gradle.ProgressListener { c.tracker.update(it) }
        try {
            item.java?.let { c.java.repair(it, listener) }
            item.gradle?.let { c.gradle.repair(it, listener) }
        } catch (_: Exception) { /* the failure is already published through the progress listener */ }
        c.tracker.replaceAll(c.setup.status())
        if (c.setup.isComplete()) { c.runtimeLayout.setupComplete.writeText("ok"); _complete.value = true }
    }

    private fun io(block: () -> Unit) { viewModelScope.launch(Dispatchers.IO) { block() } }

    override fun onCleared() {
        WorkManager.getInstance(getApplication<Application>()).getWorkInfosForUniqueWorkLiveData(SetupWorker.UNIQUE_NAME).removeObserver(observer)
    }
}
