package app.mcreatormobile.ui.plugins

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.mcreatormobile.R
import app.mcreatormobile.plugins.CompatReport
import app.mcreatormobile.plugins.Compatibility
import app.mcreatormobile.plugins.Finding
import app.mcreatormobile.plugins.Severity
import app.mcreatormobile.plugins.InstalledPlugin
import app.mcreatormobile.ui.common.AppTopBar
import app.mcreatormobile.ui.common.CollectEvents

private val ZIP_TYPES = arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")

@Composable
fun PluginsScreen(onBack: () -> Unit, vm: PluginsViewModel = viewModel()) {
    val plugins by vm.plugins.collectAsStateWithLifecycle()
    val pending by vm.pending.collectAsStateWithLifecycle()
    val report by vm.report.collectAsStateWithLifecycle()
    val checking by vm.checking.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var removeTarget by remember { mutableStateOf<InstalledPlugin?>(null) }
    CollectEvents(vm.events, snackbar)

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if (uris.isNotEmpty()) vm.addAll(uris) }

    Scaffold(
        topBar = { AppTopBar(stringResource(R.string.plugins), onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        LazyColumn(
            Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Button(onClick = { picker.launch(ZIP_TYPES) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.plugin_add))
                }
            }
            if (plugins.isEmpty()) item { Text(stringResource(R.string.plugin_none)) }
            items(plugins, key = { it.id }) { p ->
                PluginCard(p, checking = checking == p.id, onToggle = { vm.setEnabled(p.id, it) }, onCheck = { vm.check(p.id) }, onRemove = { removeTarget = p })
            }
        }
    }

    pending?.let { pp ->
        val m = pp.report.manifest
        AlertDialog(
            onDismissRequest = vm::cancelPending,
            title = { Text(stringResource(R.string.plugin_install_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(m.name, style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.plugin_by_fmt, m.author.ifBlank { "?" }, m.version))
                    if (m.description.isNotBlank()) Text(m.description, style = MaterialTheme.typography.bodySmall)
                    Text(compatText(pp.report.compatibility), style = MaterialTheme.typography.bodyMedium)
                    if (pp.report.hasJavaCode) Text(stringResource(R.string.plugin_has_java), color = MaterialTheme.colorScheme.error)
                    if (pp.report.generators.isEmpty()) Text(stringResource(R.string.plugin_no_generator))
                    else Text(stringResource(R.string.plugin_generators_fmt, pp.report.generators.joinToString { it.topLevel["name"] ?: it.folder }))
                    pp.replacesVersion?.let { Text(stringResource(R.string.plugin_replaces_fmt, it)) }
                    FindingList(pp.report.findings.filter { it.severity != Severity.INFO || pp.report.findings.size <= 4 })
                }
            },
            confirmButton = {
                TextButton(onClick = vm::confirm, enabled = pp.report.compatibility != Compatibility.INCOMPATIBLE) {
                    Text(stringResource(R.string.action_install))
                }
            },
            dismissButton = { TextButton(onClick = vm::cancelPending) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    report?.let { r -> ReportDialog(r, onClose = vm::closeReport) }

    removeTarget?.let { t ->
        AlertDialog(
            onDismissRequest = { removeTarget = null },
            text = { Text(stringResource(R.string.delete_confirm, t.manifest?.name ?: t.id)) },
            confirmButton = { TextButton(onClick = { vm.remove(t.id); removeTarget = null }) { Text(stringResource(R.string.action_delete)) } },
            dismissButton = { TextButton(onClick = { removeTarget = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
private fun compatText(c: Compatibility): String = stringResource(
    when (c) {
        Compatibility.DECLARED_COMPATIBLE -> R.string.plugin_compat_ok
        Compatibility.NOT_DECLARED -> R.string.plugin_compat_unknown
        Compatibility.INCOMPATIBLE -> R.string.plugin_compat_no
    },
)

@Composable
private fun PluginCard(p: InstalledPlugin, checking: Boolean, onToggle: (Boolean) -> Unit, onCheck: () -> Unit, onRemove: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val m = p.manifest
            Text(m?.name ?: p.id, style = MaterialTheme.typography.titleMedium)
            if (m != null) {
                Text(stringResource(R.string.plugin_by_fmt, m.author.ifBlank { "?" }, m.version), style = MaterialTheme.typography.bodySmall)
                if (m.description.isNotBlank()) Text(m.description, style = MaterialTheme.typography.bodySmall)
                p.compatibility?.let { Text(compatText(it), style = MaterialTheme.typography.bodySmall) }
                if (p.missingDependencies.isNotEmpty()) {
                    Text(stringResource(R.string.plugin_inactive_fmt, p.missingDependencies.joinToString()), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (p.generators.isNotEmpty()) {
                    Text(stringResource(R.string.plugin_generators_fmt, p.generators.joinToString { it.topLevel["name"] ?: it.folder }), style = MaterialTheme.typography.bodySmall)
                }
            } else {
                Text(p.error.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                if (m != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = p.enabled, onCheckedChange = onToggle, enabled = p.compatibility != Compatibility.INCOMPATIBLE)
                        Text(stringResource(R.string.plugin_enabled), Modifier.padding(start = 8.dp))
                    }
                }
                Row {
                    if (m != null) TextButton(onClick = onCheck, enabled = !checking) {
                        Text(stringResource(if (checking) R.string.plugin_checking else R.string.plugin_check))
                    }
                    TextButton(onClick = onRemove) { Text(stringResource(R.string.action_delete)) }
                }
            }
        }
    }
}

@Composable
private fun ReportDialog(report: CompatReport, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.plugin_report)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (report.usable && report.findings.none { it.severity == Severity.WARNING }) Text(stringResource(R.string.plugin_report_clean))
                FindingList(report.findings)
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.action_close)) } },
    )
}

/** Blockers first, then warnings, then notes. The text is the engine's technical wording (file and generator names). */
@Composable
private fun FindingList(findings: List<Finding>) {
    findings.sortedByDescending { it.severity.ordinal }.forEach { f ->
        val (mark, color) = when (f.severity) {
            Severity.BLOCKER -> "⛔" to MaterialTheme.colorScheme.error
            Severity.WARNING -> "⚠" to MaterialTheme.colorScheme.tertiary
            Severity.INFO -> "ℹ" to MaterialTheme.colorScheme.onSurfaceVariant
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(mark, color = color)
            Text(f.message, style = MaterialTheme.typography.bodySmall, color = color)
        }
    }
}
