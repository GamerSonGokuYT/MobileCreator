package app.mcreatormobile.ui.workspace

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.mcreatormobile.R
import app.mcreatormobile.ui.common.AppTopBar
import app.mcreatormobile.ui.common.CollectEvents
import app.mcreatormobile.ui.common.WorkspaceForm

@Composable
fun NewWorkspaceScreen(onBack: () -> Unit, onCreated: (String) -> Unit, vm: NewWorkspaceViewModel = viewModel()) {
    val draft by vm.draft.collectAsStateWithLifecycle()
    val errors by vm.errors.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(Unit) { vm.created.collect { onCreated(it) } }
    CollectEvents(vm.events, snackbar)

    Scaffold(
        topBar = { AppTopBar(stringResource(R.string.action_new_workspace), onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        Column(Modifier.padding(pad).padding(16.dp).fillMaxSize()) {
            WorkspaceForm(
                draft = draft, errors = errors, generators = vm.generators, onChange = vm::onChange,
                modifier = Modifier.weight(1f),
            )
            Button(onClick = vm::create, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(stringResource(R.string.action_create))
            }
        }
    }
}
