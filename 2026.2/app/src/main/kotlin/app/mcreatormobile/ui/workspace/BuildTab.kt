package app.mcreatormobile.ui.workspace

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.mcreatormobile.R

@Composable
fun BuildTab(vm: BuildViewModel = viewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val skipped by vm.skipped.collectAsStateWithLifecycle()
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val copiedText = stringResource(R.string.build_log_copied)
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState())) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text(stringResource(R.string.build_tab_title), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.build_tab_description),
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp, bottom = 14.dp))
                Button(onClick = vm::build, enabled = !ui.running, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.build_start))
                }
                if (ui.running) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 14.dp)) {
                        CircularProgressIndicator()
                        Text(stringResource(R.string.build_running), modifier = Modifier.padding(start = 12.dp))
                    }
                }
                ui.messageRes?.let {
                    Text(
                        if (it == R.string.build_running || it == R.string.build_fail_nosources || it == R.string.build_fail_gradle_run ||
                            it == R.string.build_fail_timeout || it == R.string.build_fail_nojar
                        ) stringResource(it) else stringResource(it, ui.arg),
                        color = if (ui.success || ui.running) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 14.dp),
                    )
                }
            }
        }
        if (skipped.isNotEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.build_skipped_title, skipped.size), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.build_skipped_hint), style = MaterialTheme.typography.bodySmall)
                    skipped.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
        val errors = androidx.compose.runtime.remember(ui.log) { app.mcreatormobile.workspace.BuildErrors.parse(ui.log, vm.elementNames) }
        if (errors.isNotEmpty() && !ui.running) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.build_errors_title, errors.size), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.build_errors_hint), style = MaterialTheme.typography.bodySmall)
                    errors.forEach { Text("• ${it.element ?: it.file}: ${it.message} (${it.file}:${it.line})", style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
        if (ui.log.isNotBlank()) {
            Card(modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.build_log), style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            clipboard.setText(AnnotatedString(ui.log))
                            android.widget.Toast.makeText(context, copiedText, android.widget.Toast.LENGTH_SHORT).show()
                        }) { Text(stringResource(R.string.build_copy_log)) }
                    }
                    // Live console: fixed height, follows the newest line while the build runs.
                    val consoleScroll = rememberScrollState()
                    androidx.compose.runtime.LaunchedEffect(ui.log, ui.running) {
                        if (ui.running) consoleScroll.scrollTo(consoleScroll.maxValue)
                    }
                    SelectionContainer {
                        Text(ui.log, style = MaterialTheme.typography.bodySmall,
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                            modifier = Modifier.padding(top = 8.dp)
                                .then(if (ui.running) Modifier.fillMaxWidth().heightIn(max = 360.dp) else Modifier.heightIn(max = 480.dp))
                                .verticalScroll(consoleScroll))
                    }
                }
            }
        }
    }
}
