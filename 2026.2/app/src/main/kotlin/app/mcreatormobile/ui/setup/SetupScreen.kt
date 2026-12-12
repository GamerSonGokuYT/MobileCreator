package app.mcreatormobile.ui.setup

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.mcreatormobile.R
import app.mcreatormobile.gradle.FailureKind
import app.mcreatormobile.gradle.Phase
import app.mcreatormobile.gradle.ProgressEvent
import app.mcreatormobile.gradle.SetupItem
import app.mcreatormobile.ui.common.AppTopBar

/**
 * @param firstRun true when shown as the mandatory first-launch gate (no back button, "Continue" appears
 * only when setup really finished); false when opened later from the home screen for management.
 */
@Composable
fun SetupScreen(firstRun: Boolean, onDone: () -> Unit, onBack: (() -> Unit)?, vm: SetupViewModel = viewModel()) {
    val events by vm.events.collectAsStateWithLifecycle()
    val running by vm.running.collectAsStateWithLifecycle()
    val complete by vm.complete.collectAsStateWithLifecycle()
    val ctx = LocalContext.current

    // Opening the screen resumes an unfinished setup automatically.
    LaunchedEffect(Unit) { if (!vm.complete.value) vm.start() }

    Scaffold(topBar = { AppTopBar(stringResource(if (firstRun) R.string.setup_title else R.string.build_environment), if (firstRun) null else onBack) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.legal_notice), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.runtime_dl_title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.runtime_dl_notice), style = MaterialTheme.typography.bodyMedium)
                vm.items.forEach { item ->
                    ItemCard(item, events[item.id], running, ctx, onRepair = { vm.repair(item) }, onRemove = { vm.remove(item) }, manage = !firstRun)
                }
            }
            if (!complete) {
                Text(stringResource(R.string.setup_warning), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                when {
                    running -> OutlinedButton(onClick = vm::cancel, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.action_cancel)) }
                    !complete -> Button(onClick = { vm.start(replace = true) }, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.action_retry))
                    }
                }
                if (complete && firstRun) Button(onClick = onDone, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.action_continue)) }
            }
        }
    }
}

@Composable
private fun ItemCard(
    item: SetupItem, e: ProgressEvent?, running: Boolean, ctx: android.content.Context,
    onRepair: () -> Unit, onRemove: () -> Unit, manage: Boolean,
) {
    val phase = e?.phase ?: Phase.WAITING
    val title = item.java?.let { stringResource(R.string.item_java_fmt, it) } ?: stringResource(R.string.item_gradle_fmt, item.gradle.orEmpty())
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            val label = when (phase) {
                Phase.WAITING -> R.string.phase_waiting
                Phase.DOWNLOADING -> R.string.phase_downloading
                Phase.VERIFYING, Phase.EXTRACTING -> R.string.phase_extracting
                Phase.CHECKING -> R.string.phase_checking
                Phase.DONE -> R.string.status_ready
                Phase.FAILED -> R.string.phase_failed
                Phase.UNAVAILABLE -> R.string.phase_unavailable
            }
            val color = when (phase) {
                Phase.DONE -> MaterialTheme.colorScheme.primary
                Phase.FAILED -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.onSurface
            }
            Text(stringResource(label), color = color, style = MaterialTheme.typography.labelLarge)

            if (phase == Phase.DOWNLOADING || phase == Phase.EXTRACTING || phase == Phase.CHECKING) {
                val total = e?.totalBytes ?: -1L
                if (total > 0) {
                    val frac = (e!!.doneBytes.toFloat() / total).coerceIn(0f, 1f)
                    LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                    Text(
                        "${(frac * 100).toInt()}% · " + stringResource(
                            R.string.size_progress_fmt,
                            Formatter.formatShortFileSize(ctx, e.doneBytes), Formatter.formatShortFileSize(ctx, total),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            val failure = e?.failure
            if (phase == Phase.FAILED && failure != null) {
                Text(stringResource(failureText(failure)), style = MaterialTheme.typography.bodySmall)
            }
            if (!e?.detail.isNullOrBlank() && (phase == Phase.FAILED || phase == Phase.UNAVAILABLE || phase == Phase.DONE)) {
                Text(e!!.detail, style = MaterialTheme.typography.bodySmall) // technical detail, intentionally not translated
            }
            if (manage && !running && phase != Phase.UNAVAILABLE) {
                Row {
                    TextButton(onClick = onRepair) { Text(stringResource(R.string.action_repair)) }
                    if (phase == Phase.DONE || phase == Phase.FAILED) TextButton(onClick = onRemove) { Text(stringResource(R.string.action_remove)) }
                }
            }
        }
    }
}

private fun failureText(k: FailureKind): Int = when (k) {
    FailureKind.NO_NETWORK -> R.string.failure_no_network
    FailureKind.DOWNLOAD -> R.string.failure_download
    FailureKind.STORAGE -> R.string.failure_storage
    FailureKind.CHECKSUM -> R.string.failure_checksum
    FailureKind.BROKEN_INSTALL -> R.string.failure_broken
    FailureKind.NOT_SUPPORTED, FailureKind.CANCELLED, FailureKind.OTHER -> R.string.failure_other
}
