package app.mcreatormobile.ui.elements

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.mcreatormobile.R
import app.mcreatormobile.workspace.codegen.PlaceholderPng
import app.mcreatormobile.workspace.elements.ElementError
import app.mcreatormobile.workspace.elements.ElementKind
import app.mcreatormobile.workspace.elements.ElementKinds
import app.mcreatormobile.workspace.elements.KindStatus
import app.mcreatormobile.workspace.elements.ElementTypes
import app.mcreatormobile.workspace.elements.FieldKind
import app.mcreatormobile.workspace.elements.FieldSpec
import app.mcreatormobile.workspace.elements.ModElement
import app.mcreatormobile.workspace.elements.TierPresets
import app.mcreatormobile.workspace.textures.TextureSlot
import app.mcreatormobile.workspace.textures.TextureSlots

/** Resolves a label key from the element specs to its localized string; falls back to the key itself. */
@Composable
private fun label(key: String): String {
    val ctx = LocalContext.current
    val id = ctx.resources.getIdentifier(key, "string", ctx.resources.getResourcePackageName(app.mcreatormobile.R.string.app_name))
    return if (id != 0) ctx.getString(id) else key
}

/** Display text of a CHOICE option (`opt_<value>`); unknown options are shown as written. */
@Composable
private fun optionLabel(option: String): String {
    val ctx = LocalContext.current
    val key = "opt_" + option.lowercase().replace(' ', '_').replace('-', '_')
    val id = ctx.resources.getIdentifier(key, "string", ctx.resources.getResourcePackageName(app.mcreatormobile.R.string.app_name))
    return if (id != 0) ctx.getString(id) else option
}

@Composable
private fun errorText(e: ElementError): String = stringResource(
    when (e) {
        ElementError.REQUIRED, ElementError.UNKNOWN_TYPE -> R.string.error_required
        ElementError.INVALID_NAME -> R.string.error_element_name
        ElementError.NOT_NUMBER -> R.string.error_number
        ElementError.OUT_OF_RANGE -> R.string.error_range
        ElementError.BAD_FORMAT -> R.string.error_format
        ElementError.DUPLICATE -> R.string.error_duplicate
    },
)

private fun swatch(name: String): Color = Color(0xFF000000.toInt() or (PlaceholderPng.colorFor(name) and 0xFFFFFF))

/** Compact fallback badge; the dedicated pixel-art texture editor is available from the texture slots. */
@Composable
private fun Badge(name: String, size: Int = 44) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(swatch(name)), contentAlignment = Alignment.Center) {
        Text(name.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun ElementsTab(vm: ElementsViewModel = viewModel()) {
    val items by vm.items.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ModElement?>(null) }
    var deleteTarget by remember { mutableStateOf<String?>(null) }
    var toolsTarget by remember { mutableStateOf<String?>(null) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var batchBusy by remember { mutableStateOf(false) }
    val batchPicker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        batchBusy = true
        scope.launch {
            val read = withContext(Dispatchers.Default) {
                uris.map { u ->
                    val name = ctx.contentResolver.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                        ?: u.lastPathSegment.orEmpty()
                    name.removeSuffix(".png").removeSuffix(".PNG") to decode(ctx, u)
                }
            }
            val ok = read.mapNotNull { (n, d) -> (d as? Decoded.Ok)?.let { n to it.raster } }
            val unreadable = read.size - ok.size
            vm.importTextures(ok) { imported, skipped ->
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    batchBusy = false
                    Toast.makeText(ctx, ctx.getString(if (imported == 0) R.string.tex_batch_none else R.string.tex_batch_result, imported, skipped + unreadable), Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text(stringResource(R.string.elements_notice), style = MaterialTheme.typography.bodySmall) }
        item { Button(onClick = { creating = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.element_add)) } }
        item {
            androidx.compose.material3.OutlinedButton(onClick = { batchPicker.launch(arrayOf("image/png")) }, enabled = !batchBusy, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.tex_batch_btn)) }
            Text(stringResource(R.string.tex_batch_hint), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        }
        if (items.isEmpty()) item { Text(stringResource(R.string.element_none)) }
        items(items, key = { it.fileName }) { entry ->
            val el = entry.element
            val name = el?.name ?: entry.fileName.removeSuffix(".json")
            Card(
                Modifier.fillMaxWidth().clickable(enabled = el != null) { editing = el },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Badge(name)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(name, style = MaterialTheme.typography.titleMedium)
                        if (el != null) {
                            val type = ElementTypes.find(el.typeId)
                            val tier = el.values["tier"]
                            Text(
                                label(type?.labelKey ?: el.typeId) + if (tier != null) " · " + optionLabel(tier) else "",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        } else Text(entry.error.orEmpty(), color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = { toolsTarget = name }) { Text(stringResource(R.string.tool_button)) }
                    TextButton(onClick = { deleteTarget = name }) { Text(stringResource(R.string.action_delete)) }
                }
            }
        }
    }

    if (creating) NewElementDialog(vm, onClose = { creating = false }, onCreated = { creating = false; editing = it })
    editing?.let { el -> EditElementDialog(vm, el, onClose = { editing = null }) }
    toolsTarget?.let { name -> ElementToolsDialog(vm, name) { toolsTarget = null } }
    deleteTarget?.let { name ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            text = { Text(stringResource(R.string.delete_confirm, name)) },
            confirmButton = { TextButton(onClick = { vm.delete(name); deleteTarget = null }) { Text(stringResource(R.string.action_delete)) } },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

/** Step 1: pick a kind of element on a full-screen, searchable, categorised list. Step 2: name it. */
@Composable
private fun NewElementDialog(vm: ElementsViewModel, onClose: () -> Unit, onCreated: (ModElement) -> Unit) {
    val definitions by vm.definitions.collectAsStateWithLifecycle()
    var chosen by remember { mutableStateOf<ElementKind?>(null) }
    val kind = chosen
    if (kind == null) ElementPicker(definitions, onPick = { chosen = it }, onClose = onClose)
    else NameElementDialog(vm, kind, onBack = { chosen = null }, onCreated = onCreated)
}

private fun supportedBy(kind: ElementKind, definitions: Set<String>?) = definitions == null || kind.definition in definitions
private fun pickable(kind: ElementKind, definitions: Set<String>?) = kind.catalogType != null && supportedBy(kind, definitions)

@Composable
private fun statusText(kind: ElementKind, definitions: Set<String>?): String = stringResource(
    when {
        kind.catalogType == null -> R.string.picker_soon
        !supportedBy(kind, definitions) -> R.string.picker_unsupported
        kind.status == KindStatus.READY -> R.string.picker_ready
        else -> R.string.picker_stored
    },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ElementPicker(definitions: Set<String>?, onPick: (ElementKind) -> Unit, onClose: () -> Unit) {
    var query by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text(stringResource(R.string.picker_title)) },
                        navigationIcon = { TextButton(onClick = onClose) { Text(stringResource(R.string.action_cancel)) } },
                    )
                },
            ) { pad ->
                Column(Modifier.fillMaxSize().padding(top = pad.calculateTopPadding())) {
                    OutlinedTextField(
                        value = query, onValueChange = { query = it }, singleLine = true,
                        label = { Text(stringResource(R.string.picker_search)) },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                    val q = query.trim().lowercase()
                    // Resolve texts once so search can match what the user actually sees.
                    val ctx = LocalContext.current
                    fun text(key: String): String = ctx.resources.getIdentifier(key, "string", ctx.resources.getResourcePackageName(app.mcreatormobile.R.string.app_name)).let { if (it != 0) ctx.getString(it) else key }
                    val sections = ElementKinds.categories.map { cat ->
                        cat to ElementKinds.byCategory(cat).filter { k ->
                            q.isEmpty() || text(k.labelKey).lowercase().contains(q) || text(k.descKey).lowercase().contains(q)
                        }
                    }.filter { it.second.isNotEmpty() }
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (sections.isEmpty()) item { Text(stringResource(R.string.picker_none)) }
                        sections.forEach { (cat, kinds) ->
                            item(key = "h_$cat") {
                                Text(label("cat_$cat"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
                            }
                            items(kinds.chunked(2), key = { row -> "r_" + row.first().id }) { row ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    row.forEach { k -> KindCard(k, definitions, Modifier.weight(1f)) { onPick(k) } }
                                    if (row.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KindCard(kind: ElementKind, definitions: Set<String>?, modifier: Modifier, onClick: () -> Unit) {
    val enabled = pickable(kind, definitions)
    val ready = enabled && kind.status == KindStatus.READY
    OutlinedCard(
        onClick = onClick, enabled = enabled, modifier = modifier.fillMaxWidth(),
        border = BorderStroke(if (ready) 2.dp else 1.dp, if (ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(12.dp).fillMaxWidth().alpha(if (enabled) 1f else 0.55f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Badge(kind.id, size = 32)
                Text(label(kind.labelKey), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 10.dp))
            }
            Text(label(kind.descKey), style = MaterialTheme.typography.bodySmall)
            Text(
                statusText(kind, definitions), style = MaterialTheme.typography.labelSmall,
                color = if (ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun NameElementDialog(vm: ElementsViewModel, kind: ElementKind, onBack: () -> Unit, onCreated: (ModElement) -> Unit) {
    var name by remember { mutableStateOf("") }
    var errors by remember { mutableStateOf<Map<String, ElementError>>(emptyMap()) }
    AlertDialog(
        onDismissRequest = onBack,
        title = { Text(stringResource(R.string.picker_name_title, label(kind.labelKey))) },
        text = {
            OutlinedTextField(
                value = name, onValueChange = { name = it.lowercase(); errors = emptyMap() },
                label = { Text(stringResource(R.string.el_name)) }, singleLine = true,
                isError = errors["name"] != null, supportingText = errors["name"]?.let { { Text(errorText(it)) } },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = {
                val el = vm.blank(name.trim(), kind.catalogType ?: return@TextButton)
                vm.save(el, creating = true) { errs -> if (errs.isEmpty()) onCreated(el) else errors = errs }
            }) { Text(stringResource(R.string.action_create)) }
        },
        dismissButton = { TextButton(onClick = onBack) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditElementDialog(vm: ElementsViewModel, initial: ModElement, onClose: () -> Unit) {
    val type = ElementTypes.find(initial.typeId)
    var values by remember(initial) { mutableStateOf(initial.values) }
    var errors by remember { mutableStateOf<Map<String, ElementError>>(emptyMap()) }
    val drawn by vm.drawn.collectAsStateWithLifecycle()
    val itemEntries by vm.items.collectAsStateWithLifecycle()
    val vanillaItems by vm.vanillaItems.collectAsStateWithLifecycle()
    val texRev by vm.rev.collectAsStateWithLifecycle()
    val genId by vm.generatorId.collectAsStateWithLifecycle()
    var drawing by remember { mutableStateOf<TextureSlot?>(null) }
    var picking by remember { mutableStateOf<TextureSlot?>(null) }
    var drawing3d by remember { mutableStateOf<TextureSlot?>(null) }

    fun set(f: FieldSpec, v: String) {
        var next = values + (f.key to v)
        // Picking a tier (or the tool type) fills in the vanilla stats; CUSTOM keeps whatever is typed.
        if (f.key == "tier" || (f.key == "toolType" && initial.typeId == "tool")) {
            val preset = TierPresets.forElement(initial.typeId, next)
            next = next + preset
            errors = errors - preset.keys
        }
        errors = errors - f.key
        values = next
    }

    drawing3d?.let { slot ->
        val start = remember(slot.key) { vm.loadTexture(slot.key) }
        Mob3DEditorDialog(initial = start, onSave = { vm.saveTexture(slot.key, it) }, onClose = { drawing3d = null })
    }

    picking?.let { slot ->
        TexturePickerDialog(onPick = { vm.saveTexture(slot.key, it); picking = null }, onClose = { picking = null })
    }

    drawing?.let { slot ->
        TextureEditorDialog(
            slot = slot, initial = vm.loadTexture(slot.key), hasSaved = slot.key in drawn,
            onSave = { vm.saveTexture(slot.key, it) }, onRemove = { vm.removeTexture(slot.key) }, onClose = { drawing = null },
        )
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Badge(initial.name, size = 36)
                                Column(Modifier.padding(start = 12.dp)) {
                                    Text(initial.name, style = MaterialTheme.typography.titleMedium)
                                    Text(label(type?.labelKey ?: initial.typeId), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        },
                        navigationIcon = { TextButton(onClick = onClose) { Text(stringResource(R.string.action_cancel)) } },
                        actions = {
                            Button(
                                onClick = { vm.save(initial.copy(values = values), creating = false) { errs -> if (errs.isEmpty()) onClose() else errors = errs } },
                                modifier = Modifier.padding(end = 8.dp),
                            ) { Text(stringResource(R.string.action_save)) }
                        },
                    )
                },
            ) { pad ->
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding() + 8.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val slotList = TextureSlots.forElement(initial.copy(values = values))
                    if (slotList.isNotEmpty()) item(key = "textures") {
                        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(stringResource(R.string.tex_section), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                HorizontalDivider()
                                TextureSection(slotList, drawn, texRev, vm::loadTexture, onPick = { picking = it }, onEdit3D = { drawing3d = it }) { drawing = it }
                            }
                        }
                    }
                    val l1 = slotList.firstOrNull { it.labelKey == "tex_armor_layer1" }; val l2 = slotList.firstOrNull { it.labelKey == "tex_armor_layer2" }
                    if (initial.typeId == "armor" && l1 != null && l2 != null) item(key = "armor_layers") {
                        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                            Column(Modifier.padding(16.dp)) {
                                ArmorLayerSection(l1, l2, drawn, texRev, vm::loadTexture, onSave = { k, r -> vm.saveTexture(k, r) }, onRemove = { vm.removeTexture(it) }, onEdit = { drawing = it })
                            }
                        }
                    }
                    // the loot editor replaces the single-pool fields of earlier versions; their values are imported into it
                    val legacyLoot = setOf("minrolls", "maxrolls", "minbonusrolls", "maxbonusrolls", "entries", "silkTouch", "explosionDecay", "affectedByFortune")
                    val groups = type?.fields?.filter { it.isVisible(values) && !(initial.typeId == "loottable" && it.key in legacyLoot) }?.groupBy { it.group }.orEmpty()
                    groups.forEach { (group, fields) ->
                        item(key = group) {
                            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(label("grp_$group"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                    HorizontalDivider()
                                    fields.forEach { f ->
                                        if (initial.typeId == "recipe" && f.key in RECIPE_BOARD_KEYS) {
                                            if (f.key == fields.first { it.key in RECIPE_BOARD_KEYS }.key) {
                                                val own = itemEntries.mapNotNull { it.element }.flatMap { e -> if (e.typeId in setOf("item", "food", "tool", "block")) listOf(e.name) else app.mcreatormobile.workspace.elements.ArmorPieces.of(e) }
                                                RecipeBoard(values, own, vanillaItems) { k, v -> type?.fields?.firstOrNull { it.key == k }?.let { spec -> set(spec, v) } }
                                                if (errors.keys.any { it in RECIPE_BOARD_KEYS })
                                                    Text(stringResource(R.string.recipe_missing), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                            }
                                        } else if (initial.typeId == "loottable" && f.key == "lootSpec") {
                                            LootEditor(values[f.key] ?: f.default, values) { set(f, it) }
                                        } else if (initial.typeId == "gui" && f.key == "components") {
                                            GuiDesigner(values[f.key] ?: f.default, values["width"]?.toIntOrNull() ?: 176, values["height"]?.toIntOrNull() ?: 166) { set(f, it) }
                                            FieldEditor(f, values[f.key] ?: f.default, errors[f.key]) { set(f, it) }
                                        } else if (initial.typeId == "sound" && f.key == "soundFiles") {
                                            SoundFilesSection(vm, values[f.key] ?: f.default) { set(f, it) }
                                            FieldEditor(f, values[f.key] ?: f.default, errors[f.key]) { set(f, it) }
                                        } else if (initial.typeId == "structure" && f.key == "layers") {
                                            val paletteField = type?.fields?.firstOrNull { it.key == "palette" }
                                            StructureImportSection { pal, lay, raw ->
                                                if (paletteField != null) set(paletteField, pal)
                                                set(f, lay)
                                                type?.fields?.firstOrNull { it.key == "structureNbt" }?.let { set(it, raw) }
                                            }
                                            FieldEditor(f, values[f.key] ?: f.default, errors[f.key]) { set(f, it) }
                                        } else if (initial.typeId == "procedure" && f.key == "procedureBlocks") {
                                            val deps = (values["dependencies"] ?: "").split(Regex("\\s+")).filter { it.isNotBlank() }.toSet()
                                            ProcedureEditor(values[f.key] ?: f.default, deps, values["returnType"] ?: "none") { set(f, it) }
                                        } else {
                                            FieldEditor(f, values[f.key] ?: f.default, errors[f.key]) { set(f, it) }
                                            if (app.mcreatormobile.workspace.elements.FieldSupport.isUnused(genId, f.key))
                                                Text(stringResource(R.string.field_not_used), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                                        }
                                    }
                                    if (group == "general" && fields.any { it.key == "tier" }) {
                                        Text(stringResource(R.string.el_tier_hint), style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun FieldEditor(f: FieldSpec, v: String, error: ElementError?, onChange: (String) -> Unit) {
    when (f.kind) {
        FieldKind.BOOL -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label(f.labelKey), Modifier.weight(1f))
            Switch(checked = v == "true", onCheckedChange = { onChange(it.toString()) })
        }
        FieldKind.CHOICE -> if (f.options.size <= 8) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(label(f.labelKey), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    f.options.forEach { o ->
                        FilterChip(selected = v == o, onClick = { onChange(o) }, label = { Text(optionLabel(o)) })
                    }
                }
            }
        } else {
            var open by remember { mutableStateOf(false) }
            ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }) {
                OutlinedTextField(
                    value = optionLabel(v), onValueChange = {}, readOnly = true, singleLine = true,
                    label = { Text(label(f.labelKey)) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = open) },
                    modifier = Modifier.menuAnchor().fillMaxWidth(),
                )
                ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    f.options.forEach { o -> DropdownMenuItem(text = { Text(optionLabel(o)) }, onClick = { onChange(o); open = false }) }
                }
            }
        }
        else -> OutlinedTextField(
            value = v, onValueChange = onChange,
            label = { Text(label(f.labelKey)) }, singleLine = !f.multiline, minLines = if (f.multiline) 4 else 1,
            keyboardOptions = KeyboardOptions(
                keyboardType = when (f.kind) {
                    FieldKind.INT -> KeyboardType.Number
                    FieldKind.DECIMAL -> KeyboardType.Decimal
                    else -> KeyboardType.Text
                },
            ),
            isError = error != null,
            supportingText = when {
                error != null -> ({ Text(errorText(error)) })
                f.min != null && f.max != null -> ({ Text("${fmt(f.min!!)} – ${fmt(f.max!!)}") })
                else -> null
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun fmt(d: Double) = if (d == d.toLong().toDouble()) d.toLong().toString() else d.toString()
