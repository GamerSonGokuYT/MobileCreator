package app.mcreatormobile.ui.elements

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.mcreatormobile.workspace.procedures.BlockDef
import app.mcreatormobile.workspace.procedures.ProcBlock
import app.mcreatormobile.workspace.procedures.ProcBlockDefs
import app.mcreatormobile.workspace.procedures.ProcContext
import app.mcreatormobile.workspace.procedures.ProcJson
import app.mcreatormobile.workspace.procedures.ProcedureValidator

@Composable
private fun pt(key: String): String {
    val ctx = LocalContext.current
    val id = ctx.resources.getIdentifier(key, "string", ctx.resources.getResourcePackageName(app.mcreatormobile.R.string.app_name))
    return if (id != 0) ctx.getString(id) else key.removePrefix("el_proc_")
}

private fun nice(type: String) = type.replace('_', ' ')

/**
 * Visual procedure editor: blocks are picked from a searchable list and plugged into each other; a problem list under it
 * is the same check that runs before code is generated, so what it accepts is what gets written.
 * [value] is the stored JSON text (empty = no blocks).
 */
@Composable
fun ProcedureEditor(value: String, dependencies: Set<String>, returnType: String, onChange: (String) -> Unit) {
    var blocks by remember { mutableStateOf(runCatching { if (value.isBlank()) emptyList() else ProcJson.parse(value) }.getOrDefault(emptyList())) }
    fun update(next: List<ProcBlock>) { blocks = next; onChange(if (next.isEmpty()) "" else ProcJson.write(next)) }
    val issues = remember(blocks, dependencies, returnType) {
        if (blocks.isEmpty()) emptyList()
        else ProcedureValidator.validate(blocks, ProcContext(dependencies, returnType.takeIf { it in setOf("number", "logic", "string", "itemstack") }, emptyMap(), "", { true }, null))
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(pt("el_proc_hint"), style = MaterialTheme.typography.bodySmall)
        if (blocks.isEmpty()) Text(pt("el_proc_empty"), style = MaterialTheme.typography.bodyMedium)
        StatementList(blocks, ::update)
        if (blocks.isNotEmpty()) TextButton(onClick = { update(emptyList()) }) { Text(pt("el_proc_clear")) }
        if (blocks.isNotEmpty()) {
            if (issues.isEmpty()) Text(pt("el_proc_ok"), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
            else {
                Text(pt("el_proc_problems"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
                issues.take(12).forEach { i ->
                    Text((if (i.error) "• " else "◦ ") + i.where.substringAfterLast(" > ") + ": " + i.message,
                        style = MaterialTheme.typography.bodySmall, color = if (i.error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (issues.size > 12) Text("+${issues.size - 12}", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun StatementList(blocks: List<ProcBlock>, onChange: (List<ProcBlock>) -> Unit) {
    var adding by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        blocks.forEachIndexed { i, b ->
            BlockCard(b, onChange = { nb -> onChange(blocks.toMutableList().also { it[i] = nb }) }, onRemove = { onChange(blocks.toMutableList().also { it.removeAt(i) }) },
                onUp = if (i > 0) ({ onChange(blocks.toMutableList().also { val t = it.removeAt(i); it.add(i - 1, t) }) }) else null,
                onDown = if (i < blocks.size - 1) ({ onChange(blocks.toMutableList().also { val t = it.removeAt(i); it.add(i + 1, t) }) }) else null)
        }
        OutlinedButton(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) { Text(pt("el_proc_add_statement")) }
    }
    if (adding) BlockPicker(ProcBlockDefs.statementBlocks(), onPick = { onChange(blocks + ProcBlockDefs.blank(it.type)); adding = false }, onClose = { adding = false })
}

@Composable
private fun BlockCard(b: ProcBlock, onChange: (ProcBlock) -> Unit, onRemove: () -> Unit, onUp: (() -> Unit)? = null, onDown: (() -> Unit)? = null) {
    val def = ProcBlockDefs.get(b.type)
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(nice(b.type), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                if (onUp != null) TextButton(onClick = onUp) { Text("▲") }
                if (onDown != null) TextButton(onClick = onDown) { Text("▼") }
                TextButton(onClick = onRemove) { Text(pt("el_proc_remove")) }
            }
            if (def == null) return@Column
            def.fields.forEach { f ->
                val cur = b.fields[f].orEmpty()
                val options = def.options[f]
                if (options != null) FieldPicker(f, cur, options) { onChange(b.copy(fields = b.fields + (f to it))) }
                else OutlinedTextField(value = cur, onValueChange = { onChange(b.copy(fields = b.fields + (f to it))) }, singleLine = true, label = { Text(f) }, modifier = Modifier.fillMaxWidth())
            }
            def.inputs.forEach { (name, check) ->
                var picking by remember { mutableStateOf(false) }
                val child = b.inputs[name]
                Text(name + if (name in def.optional) " (optional)" else "", style = MaterialTheme.typography.labelMedium)
                if (child == null) OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) { Text(pt("el_proc_add_value") + " · " + check.replace("/", " | ")) }
                else Column(Modifier.padding(start = 8.dp)) {
                    BlockCard(child, onChange = { nc -> onChange(b.copy(inputs = b.inputs + (name to nc))) }, onRemove = { onChange(b.copy(inputs = b.inputs - name)) })
                }
                if (picking) BlockPicker(ProcBlockDefs.valueBlocksFor(check), onPick = { onChange(b.copy(inputs = b.inputs + (name to ProcBlockDefs.blank(it.type)))); picking = false }, onClose = { picking = false })
            }
            def.statements.forEach { name ->
                Text(name, style = MaterialTheme.typography.labelMedium)
                Column(Modifier.padding(start = 8.dp)) {
                    StatementList(b.statements[name].orEmpty()) { l -> onChange(b.copy(statements = b.statements + (name to l))) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FieldPicker(label: String, current: String, options: List<String>, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }) {
        OutlinedTextField(value = current, onValueChange = {}, readOnly = true, singleLine = true, label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = open) }, modifier = Modifier.menuAnchor().fillMaxWidth())
        ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { o -> DropdownMenuItem(text = { Text(o) }, onClick = { onPick(o); open = false }) }
        }
    }
}

@Composable
private fun BlockPicker(defs: List<BlockDef>, onPick: (BlockDef) -> Unit, onClose: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val shown = remember(query, defs) { defs.filter { query.isBlank() || nice(it.type).contains(query.trim(), ignoreCase = true) || it.category.contains(query.trim(), ignoreCase = true) }.take(80) }
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text(pt("el_proc_close")) } },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = query, onValueChange = { query = it }, singleLine = true, label = { Text(pt("el_proc_search")) }, modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(shown, key = { it.type }) { d ->
                        Column(Modifier.fillMaxWidth().clickable { onPick(d) }.padding(vertical = 8.dp)) {
                            Text(nice(d.type), style = MaterialTheme.typography.bodyMedium)
                            Text(d.category, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
    )
}
