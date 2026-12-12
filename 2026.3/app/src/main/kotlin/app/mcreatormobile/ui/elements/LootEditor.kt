package app.mcreatormobile.ui.elements

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.mcreatormobile.workspace.loot.LootCatalog
import app.mcreatormobile.workspace.loot.LootCondition
import app.mcreatormobile.workspace.loot.LootEntry
import app.mcreatormobile.workspace.loot.LootFunction
import app.mcreatormobile.workspace.loot.LootKind
import app.mcreatormobile.workspace.loot.LootPool
import app.mcreatormobile.workspace.loot.LootSpec

@Composable
private fun lt(key: String): String {
    val ctx = LocalContext.current
    val id = ctx.resources.getIdentifier(key, "string", ctx.resources.getResourcePackageName(app.mcreatormobile.R.string.app_name))
    return if (id != 0) ctx.getString(id) else key.removePrefix("el_loot_")
}

/**
 * Visual loot table editor: pools, entries, conditions and functions are picked from lists, so no JSON is written by hand.
 * [value] is the stored text; an element from an earlier version (no text yet) opens with its old single pool.
 */
@Composable
fun LootEditor(value: String, legacy: Map<String, String>, onChange: (String) -> Unit) {
    var spec by remember { mutableStateOf(LootSpec.parse(value) ?: if (value.isBlank()) LootSpec.fromLegacy(legacy) else LootSpec()) }
    fun update(next: LootSpec) { spec = next; onChange(next.toJsonText()) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        spec.pools.forEachIndexed { pi, pool ->
            PoolCard(pi, pool, onChange = { p -> update(spec.copy(pools = spec.pools.toMutableList().also { it[pi] = p })) },
                onRemove = { update(spec.copy(pools = spec.pools.toMutableList().also { it.removeAt(pi) })) })
        }
        OutlinedButton(onClick = { update(spec.copy(pools = spec.pools + LootPool(entries = listOf(LootEntry(name = "minecraft:stone"))))) }, modifier = Modifier.fillMaxWidth()) {
            Text(lt("el_loot_add_pool"))
        }
    }
}

@Composable
private fun PoolCard(index: Int, pool: LootPool, onChange: (LootPool) -> Unit, onRemove: () -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(lt("el_loot_pool") + " " + (index + 1), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                TextButton(onClick = onRemove) { Text(lt("el_loot_remove")) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IntField(lt("el_loot_rolls_min"), pool.rollsMin, Modifier.weight(1f)) { onChange(pool.copy(rollsMin = it)) }
                IntField(lt("el_loot_rolls_max"), pool.rollsMax, Modifier.weight(1f)) { onChange(pool.copy(rollsMax = it)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IntField(lt("el_loot_bonus_min"), pool.bonusMin, Modifier.weight(1f)) { onChange(pool.copy(bonusMin = it)) }
                IntField(lt("el_loot_bonus_max"), pool.bonusMax, Modifier.weight(1f)) { onChange(pool.copy(bonusMax = it)) }
            }
            KindList(lt("el_loot_conditions"), lt("el_loot_add_condition"), "el_loot_cond_", LootCatalog.conditions,
                pool.conditions.map { it.type to it.params }) { l -> onChange(pool.copy(conditions = l.map { LootCondition(it.first, it.second) })) }
            Text(lt("el_loot_entries"), style = MaterialTheme.typography.labelLarge)
            pool.entries.forEachIndexed { ei, e ->
                EntryCard(ei, e, onChange = { n -> onChange(pool.copy(entries = pool.entries.toMutableList().also { it[ei] = n })) },
                    onRemove = { onChange(pool.copy(entries = pool.entries.toMutableList().also { it.removeAt(ei) })) })
            }
            OutlinedButton(onClick = { onChange(pool.copy(entries = pool.entries + LootEntry(name = "minecraft:stone"))) }, modifier = Modifier.fillMaxWidth()) {
                Text(lt("el_loot_add_entry"))
            }
        }
    }
}

@Composable
private fun EntryCard(index: Int, e: LootEntry, onChange: (LootEntry) -> Unit, onRemove: () -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("#" + (index + 1), style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = onRemove) { Text(lt("el_loot_remove")) }
            }
            Picker(lt("el_loot_entry_type"), e.type, LootCatalog.entryTypes, { lt("el_loot_entry_$it") }) { onChange(e.copy(type = it)) }
            if (e.type != "empty") {
                OutlinedTextField(value = e.name, onValueChange = { onChange(e.copy(name = it.trim())) }, singleLine = true,
                    label = { Text(lt("el_loot_name")) }, modifier = Modifier.fillMaxWidth())
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IntField(lt("el_loot_weight"), e.weight, Modifier.weight(1f)) { onChange(e.copy(weight = it)) }
                IntField(lt("el_loot_quality"), e.quality, Modifier.weight(1f)) { onChange(e.copy(quality = it)) }
            }
            if (e.type != "empty") {
                KindList(lt("el_loot_conditions"), lt("el_loot_add_condition"), "el_loot_cond_", LootCatalog.conditions,
                    e.conditions.map { it.type to it.params }) { l -> onChange(e.copy(conditions = l.map { LootCondition(it.first, it.second) })) }
                KindList(lt("el_loot_functions"), lt("el_loot_add_function"), "el_loot_fn_", LootCatalog.functions,
                    e.functions.map { it.type to it.params }) { l -> onChange(e.copy(functions = l.map { LootFunction(it.first, it.second) })) }
            }
        }
    }
}

/** A list of conditions or functions: each shows its settings; new ones are added from a menu. */
@Composable
private fun KindList(title: String, addLabel: String, prefix: String, kinds: List<LootKind>, items: List<Pair<String, Map<String, String>>>, onChange: (List<Pair<String, Map<String, String>>>) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        items.forEachIndexed { i, (type, params) ->
            val kind = kinds.firstOrNull { it.id == type }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(lt(prefix + type), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { onChange(items.toMutableList().also { it.removeAt(i) }) }) { Text("✕") }
                }
                kind?.params?.forEach { pr ->
                    val cur = params[pr.key] ?: pr.default
                    val putValue = { v: String -> onChange(items.toMutableList().also { it[i] = type to (params + (pr.key to v)) }) }
                    if (pr.options.isNotEmpty()) Picker(lt("el_loot_p_" + pr.key), cur, pr.options, { it }) { putValue(it) }
                    else OutlinedTextField(value = cur, onValueChange = { putValue(it.trim()) }, singleLine = true, label = { Text(lt("el_loot_p_" + pr.key)) },
                        keyboardOptions = KeyboardOptions(keyboardType = if (pr.text) KeyboardType.Text else KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                }
            }
        }
        Picker(addLabel, "", kinds.map { it.id }, { lt(prefix + it) }, showCurrent = false) { id ->
            val kind = kinds.first { it.id == id }
            onChange(items + (id to kind.params.associate { it.key to it.default }))
        }
    }
}

@Composable
private fun IntField(label: String, value: Int, modifier: Modifier, onValue: (Int) -> Unit) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    OutlinedTextField(value = text, onValueChange = { t -> text = t; t.trim().toIntOrNull()?.let(onValue) }, singleLine = true,
        label = { Text(label) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = modifier)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Picker(label: String, current: String, options: List<String>, show: @Composable (String) -> String, showCurrent: Boolean = true, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }) {
        OutlinedTextField(
            value = if (showCurrent && current.isNotEmpty()) show(current) else "", onValueChange = {}, readOnly = true, singleLine = true,
            label = { Text(label) }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = open) },
            modifier = Modifier.menuAnchor().fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { o -> DropdownMenuItem(text = { Text(show(o)) }, onClick = { onPick(o); open = false }) }
        }
    }
}
