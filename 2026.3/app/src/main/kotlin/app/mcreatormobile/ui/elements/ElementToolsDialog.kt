package app.mcreatormobile.ui.elements

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.mcreatormobile.R

/** Where an element is used, rename it (references and textures follow) and duplicate it. */
@Composable
fun ElementToolsDialog(vm: ElementsViewModel, name: String, onClose: () -> Unit) {
    val uses = remember(name) { vm.uses(name) }
    var newName by remember { mutableStateOf(name) }
    var error by remember { mutableStateOf<String?>(null) }
    fun done(r: String?) { if (r == null) onClose() else error = r }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.tool_title, name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.tool_uses), style = MaterialTheme.typography.titleSmall)
                if (uses.isEmpty()) Text(stringResource(R.string.tool_no_uses), style = MaterialTheme.typography.bodySmall)
                else uses.take(30).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                OutlinedTextField(value = newName, onValueChange = { newName = it; error = null }, label = { Text(stringResource(R.string.tool_new_name)) }, singleLine = true)
                error?.let { Text(stringResource(R.string.tool_error, it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            Column {
                TextButton(onClick = { vm.renameElement(name, newName.trim(), ::done) }) { Text(stringResource(R.string.tool_rename)) }
                TextButton(onClick = { vm.duplicateElement(name, newName.trim(), ::done) }) { Text(stringResource(R.string.tool_duplicate)) }
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.action_cancel)) } },
    )
}
