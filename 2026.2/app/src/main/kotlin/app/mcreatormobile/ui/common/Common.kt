package app.mcreatormobile.ui.common

import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.mcreatormobile.R
import app.mcreatormobile.core.ErrorCode
import app.mcreatormobile.core.Field
import app.mcreatormobile.generators.GeneratorDescriptor
import app.mcreatormobile.generators.GeneratorOrigin
import app.mcreatormobile.workspace.WorkspaceDraft
import kotlinx.coroutines.flow.Flow

sealed interface UiEvent {
    data class Message(@StringRes val res: Int) : UiEvent
    data class Error(val text: String) : UiEvent
}

fun Throwable.userMessage(): String = message ?: this::class.java.simpleName

@StringRes
fun ErrorCode.resId(): Int = when (this) {
    ErrorCode.REQUIRED, ErrorCode.UNKNOWN_GENERATOR -> R.string.error_required
    ErrorCode.INVALID_MOD_ID -> R.string.error_mod_id
    ErrorCode.INVALID_PACKAGE -> R.string.error_package
}

@Composable
fun CollectEvents(events: Flow<UiEvent>, host: SnackbarHostState) {
    val ctx = LocalContext.current
    LaunchedEffect(events) {
        events.collect { e ->
            val text = when (e) {
                is UiEvent.Message -> ctx.getString(e.res)
                is UiEvent.Error -> ctx.getString(R.string.error_generic, e.text)
            }
            host.showSnackbar(text)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppTopBar(title: String, onBack: (() -> Unit)?, actions: @Composable RowScope.() -> Unit = {}) {
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                }
            }
        },
        actions = actions,
    )
}

@Composable
private fun FormField(
    @StringRes label: Int,
    value: String,
    error: ErrorCode?,
    singleLine: Boolean = true,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label)) },
        isError = error != null,
        supportingText = error?.let { { Text(stringResource(it.resId())) } },
        singleLine = singleLine,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** The editable workspace fields, shared by "new workspace" and the workspace settings tab. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceForm(
    draft: WorkspaceDraft,
    errors: Map<Field, ErrorCode>,
    generators: List<GeneratorDescriptor>,
    onChange: (WorkspaceDraft) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FormField(R.string.field_name, draft.name, errors[Field.NAME]) { onChange(draft.copy(name = it)) }
        FormField(R.string.field_mod_id, draft.modId, errors[Field.MOD_ID]) { onChange(draft.copy(modId = it)) }
        FormField(R.string.field_author, draft.author, null) { onChange(draft.copy(author = it)) }
        FormField(R.string.field_description, draft.description, null, singleLine = false) {
            onChange(draft.copy(description = it))
        }
        FormField(R.string.field_version, draft.version, errors[Field.VERSION]) { onChange(draft.copy(version = it)) }
        FormField(R.string.field_package, draft.packageName, errors[Field.PACKAGE]) {
            onChange(draft.copy(packageName = it))
        }
        LicenseField(draft.license) { onChange(draft.copy(license = it)) }

        var expanded by remember { mutableStateOf(false) }
        val selected = generators.firstOrNull { it.id == draft.generatorId }
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
            OutlinedTextField(
                value = selected?.displayName ?: draft.generatorId,
                onValueChange = {},
                readOnly = true,
                label = { Text(stringResource(R.string.field_generator)) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                modifier = Modifier.menuAnchor().fillMaxWidth(),
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                generators.forEach { g ->
                    DropdownMenuItem(
                        text = { Text(g.displayName) },
                        onClick = { onChange(draft.copy(generatorId = g.id)); expanded = false },
                    )
                }
            }
        }
        if (selected?.origin == GeneratorOrigin.COMMUNITY_PLUGIN) {
            Text(
                stringResource(R.string.generator_community_note),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

/** The license text box with a button next to it that lists the common licenses to pick from (the text can still be typed). */
@Composable
private fun LicenseField(value: String, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = value, onValueChange = onChange, singleLine = true,
            label = { Text(stringResource(R.string.field_license)) }, modifier = Modifier.weight(1f),
        )
        OutlinedButton(onClick = { open = true }) { Text(stringResource(R.string.license_pick)) }
    }
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(stringResource(R.string.license_pick_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                app.mcreatormobile.workspace.LicenseChoices.choices.forEach { c ->
                    TextButton(onClick = { onChange(c.id); open = false }, modifier = Modifier.fillMaxWidth()) {
                        val line = if (c.id == c.fullName) c.id else c.id + " \u2014 " + c.fullName
                        Text(if (c.id == value) "\u2713 " + line else line, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.action_cancel)) } },
    )
}
