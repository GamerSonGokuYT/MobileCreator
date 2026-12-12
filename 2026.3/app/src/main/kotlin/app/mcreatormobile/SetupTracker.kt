package app.mcreatormobile

import app.mcreatormobile.gradle.ProgressEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** In-process view of setup progress; the background worker writes it, the UI reads it. */
class SetupTracker {
    private val _events = MutableStateFlow<Map<String, ProgressEvent>>(emptyMap())
    val events: StateFlow<Map<String, ProgressEvent>> = _events.asStateFlow()

    fun replaceAll(map: Map<String, ProgressEvent>) { _events.value = map }
    fun update(e: ProgressEvent) { _events.value = _events.value + (e.componentId to e) }
}
