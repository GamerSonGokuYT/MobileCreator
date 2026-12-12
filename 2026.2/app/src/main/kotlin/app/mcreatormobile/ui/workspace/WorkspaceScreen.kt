package app.mcreatormobile.ui.workspace

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.mcreatormobile.R
import app.mcreatormobile.generators.GeneratorOrigin
import app.mcreatormobile.ui.common.AppTopBar
import app.mcreatormobile.ui.common.CollectEvents
import app.mcreatormobile.ui.common.WorkspaceForm
import app.mcreatormobile.workspace.BackupInfo
import java.text.DateFormat
import java.util.Date

@Composable
fun WorkspaceScreen(onBack: () -> Unit, vm: WorkspaceViewModel = viewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    CollectEvents(vm.events, snackbar)

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) vm.export(uri)
    }

    Scaffold(
        topBar = { AppTopBar(ui.meta?.name ?: "", onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (ui.loadError != null) {
                Text(
                    stringResource(R.string.error_generic, ui.loadError.orEmpty()),
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.error,
                )
                return@Column
            }
            val titles = listOf(R.string.tab_overview, R.string.tab_elements, R.string.tab_settings, R.string.tab_build, R.string.tab_backups)
            ScrollableTabRow(selectedTabIndex = tab, edgePadding = 0.dp) {
                titles.forEachIndexed { i, res ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(stringResource(res)) })
                }
            }
            when (tab) {
                0 -> Overview(vm, onExport = { exportLauncher.launch((ui.meta?.modId ?: "workspace") + ".zip") })
                1 -> app.mcreatormobile.ui.elements.ElementsTab()
                2 -> Column(Modifier.padding(16.dp).fillMaxSize()) {
                    WorkspaceForm(
                        draft = ui.draft, errors = ui.errors, generators = vm.generators,
                        onChange = vm::onChange, modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = vm::save, enabled = ui.dirty,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    ) { Text(stringResource(R.string.action_save)) }
                }
                3 -> BuildTab()
                else -> Backups(vm, ui.backups)
            }
        }
    }
}

@Composable
private fun Overview(vm: WorkspaceViewModel, onExport: () -> Unit) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val meta = ui.meta ?: return
    val gen = vm.generator(meta.generatorId)
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(meta.name, style = MaterialTheme.typography.titleMedium)
                Text("${stringResource(R.string.field_mod_id)}: ${meta.modId}")
                Text("${stringResource(R.string.field_version)}: ${meta.version}")
                Text("${stringResource(R.string.field_package)}: ${meta.packageName}")
                Text("${stringResource(R.string.field_license)}: ${meta.license}")
                if (meta.author.isNotBlank()) Text("${stringResource(R.string.field_author)}: ${meta.author}")
                if (meta.description.isNotBlank()) Text(meta.description, style = MaterialTheme.typography.bodySmall)
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.field_generator), style = MaterialTheme.typography.labelMedium)
                Text(gen?.displayName ?: meta.generatorId, style = MaterialTheme.typography.titleMedium)
                if (gen != null) {
                    if (gen.origin == GeneratorOrigin.COMMUNITY_PLUGIN) {
                        Text(stringResource(R.string.generator_community_note), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        OutlinedButton(onClick = onExport, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.action_export))
        }
    }
}

@Composable
private fun Backups(vm: WorkspaceViewModel, backups: List<BackupInfo>) {
    var restoreTarget by remember { mutableStateOf<BackupInfo?>(null) }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Button(onClick = vm::backup, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.action_backup))
            }
        }
        if (backups.isEmpty()) item { Text(stringResource(R.string.no_backups)) }
        items(backups, key = { it.file.name }) { b ->
            ListItem(
                headlineContent = { Text(fmt.format(Date(b.createdAt))) },
                supportingContent = { Text("${b.sizeBytes / 1024} KB") },
                trailingContent = {
                    TextButton(onClick = { restoreTarget = b }) { Text(stringResource(R.string.action_restore)) }
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            )
        }
    }
    restoreTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { restoreTarget = null },
            text = { Text(stringResource(R.string.restore_confirm)) },
            confirmButton = {
                TextButton(onClick = { vm.restore(target.file); restoreTarget = null }) {
                    Text(stringResource(R.string.action_restore))
                }
            },
            dismissButton = {
                TextButton(onClick = { restoreTarget = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}
