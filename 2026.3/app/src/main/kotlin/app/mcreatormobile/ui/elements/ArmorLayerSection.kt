package app.mcreatormobile.ui.elements

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.mcreatormobile.R
import app.mcreatormobile.workspace.textures.ArmorLayers
import app.mcreatormobile.workspace.textures.Raster
import app.mcreatormobile.workspace.textures.TextureSlot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What happened when a picture was read from the chosen file; [error] is a string-resource key. */
internal sealed interface Decoded {
    class Ok(val raster: Raster) : Decoded
    class Fail(val key: String) : Decoded
}

private val PNG_MAGIC = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

/**
 * Reads a PNG through the Storage Access Framework (nothing is requested beyond the one chosen file, so scoped
 * storage is respected; the original is only read). The size is checked from the header before any pixels are
 * allocated, so a huge picture cannot exhaust memory.
 */
internal fun decode(ctx: android.content.Context, uri: Uri): Decoded {
    val head = try { ctx.contentResolver.openInputStream(uri)?.use { s -> ByteArray(8).also { b -> if (s.read(b) < 8) return Decoded.Fail("armor_err_not_png") } } } catch (e: Exception) { null }
        ?: return Decoded.Fail("armor_err_open")
    if (!head.contentEquals(PNG_MAGIC)) return Decoded.Fail("armor_err_not_png")
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    try { ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } } catch (e: Exception) { return Decoded.Fail("armor_err_open") }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return Decoded.Fail("armor_err_open")
    if (bounds.outWidth > Raster.MAX || bounds.outHeight > Raster.MAX) return Decoded.Fail("armor_err_big")
    val bmp = try { ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } } catch (e: Exception) { null } catch (e: OutOfMemoryError) { null }
        ?: return Decoded.Fail("armor_err_open")
    val px = IntArray(bmp.width * bmp.height); bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
    val r = Raster(bmp.width, bmp.height, px); bmp.recycle()
    return Decoded.Ok(r)
}

private class Pending(val slot: TextureSlot, val target: ArmorLayers.Target, val raster: Raster, val needsFix: Boolean)

/**
 * "Armor Layer Import": bring in a PNG for layer 1 (helmet, chestplate, boots) or layer 2 (leggings), replace or
 * remove it, look at it larger, or reset both. Pictures are copied into the project through [onSave]; a picture that
 * is not a valid armor layer is never stored silently: the user is told why and may let the app crop/scale it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ArmorLayerSection(
    layer1: TextureSlot, layer2: TextureSlot, drawn: Set<String>, rev: Int, load: (String) -> Raster?,
    onSave: (String, Raster) -> Unit, onRemove: (String) -> Unit, onEdit: (TextureSlot) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var target by remember { mutableStateOf<TextureSlot?>(null) }       // which layer the next chosen file is for
    var customAsk by remember { mutableStateOf<Raster?>(null) }          // a "custom" file waiting for a layer choice
    var pending by remember { mutableStateOf<Pending?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<List<String>>(emptyList()) }
    var previewing by remember { mutableStateOf<TextureSlot?>(null) }
    var resetAsk by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var custom by remember { mutableStateOf(false) }

    fun targetOf(s: TextureSlot) = if (s.key == layer1.key) ArmorLayers.Target.LAYER1 else ArmorLayers.Target.LAYER2

    fun accept(slot: TextureSlot, raster: Raster, fix: Boolean) {
        val p = ArmorLayers.prepare(raster, targetOf(slot), fix)
        when {
            p.ok -> { onSave(slot.key, p.raster!!); error = null; info = p.warnings.map { "armor_warn_" + it.name } }
            !fix && ArmorLayers.Problem.NOT_ARMOR_SIZE in p.problems -> pending = Pending(slot, targetOf(slot), raster, true)
            else -> { error = "armor_problem_" + p.problems.first().name; info = emptyList() }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val slot = target; val wasCustom = custom
        target = null; custom = false
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val d = withContext(Dispatchers.Default) { decode(ctx, uri) }
            busy = false
            when (d) {
                is Decoded.Fail -> { error = d.key; info = emptyList() }
                is Decoded.Ok -> if (wasCustom) customAsk = d.raster else if (slot != null) accept(slot, d.raster, fix = false)
            }
        }
    }
    fun choose(slot: TextureSlot?, isCustom: Boolean = false) { target = slot; custom = isCustom; picker.launch(arrayOf("image/png")) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.armor_sec_title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.armor_sec_hint), style = MaterialTheme.typography.bodySmall)
        listOf(layer1, layer2).forEach { slot ->
            val has = slot.key in drawn
            val shown = remember(slot.key, rev, has) { if (has) load(slot.key) else null }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TexturePreview(shown, Modifier.size(64.dp))
                Column(Modifier.weight(1f)) {
                    Text(keyedString(slot.labelKey), style = MaterialTheme.typography.bodyMedium)
                    Text(if (shown != null) "${shown.width}×${shown.height}" else stringResource(R.string.tex_not_drawn), style = MaterialTheme.typography.bodySmall)
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { choose(slot) }, enabled = !busy) {
                    Text(stringResource(if (!has) (if (slot.key == layer1.key) R.string.armor_import_l1 else R.string.armor_import_l2) else R.string.armor_replace))
                }
                OutlinedButton(onClick = { previewing = slot }, enabled = has) { Text(stringResource(R.string.armor_preview)) }
                OutlinedButton(onClick = { onEdit(slot) }) { Text(stringResource(R.string.tex_edit)) }
                OutlinedButton(onClick = { onRemove(slot.key); error = null; info = emptyList() }, enabled = has) { Text(stringResource(R.string.armor_remove)) }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { choose(null, isCustom = true) }, enabled = !busy) { Text(stringResource(R.string.armor_import_custom)) }
            OutlinedButton(onClick = { resetAsk = true }, enabled = layer1.key in drawn || layer2.key in drawn) { Text(stringResource(R.string.armor_reset)) }
        }
        if (busy) Text(stringResource(R.string.armor_reading), style = MaterialTheme.typography.bodySmall)
        error?.let { Text(keyedString(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        info.forEach { Text(keyedString(it), style = MaterialTheme.typography.bodySmall) }
    }

    // a picture of the wrong size: say so and offer the controlled fix (square -> top half, otherwise nearest-neighbour scaling)
    pending?.let { p ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(stringResource(R.string.armor_fix_title)) },
            text = { Text(stringResource(R.string.armor_fix_body, p.raster.width, p.raster.height)) },
            confirmButton = { TextButton(onClick = { pending = null; accept(p.slot, p.raster, fix = true) }) { Text(stringResource(R.string.armor_fix_yes)) } },
            dismissButton = { TextButton(onClick = { pending = null; error = "armor_problem_NOT_ARMOR_SIZE"; info = emptyList() }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    // "Import custom texture": the file is read first, then the user says which layer it is for
    customAsk?.let { r ->
        AlertDialog(
            onDismissRequest = { customAsk = null },
            title = { Text(stringResource(R.string.armor_custom_title)) },
            text = { Text(stringResource(R.string.armor_custom_body, r.width, r.height)) },
            confirmButton = { TextButton(onClick = { customAsk = null; accept(layer1, r, fix = false) }) { Text(stringResource(R.string.armor_layer1_btn)) } },
            dismissButton = { TextButton(onClick = { customAsk = null; accept(layer2, r, fix = false) }) { Text(stringResource(R.string.armor_layer2_btn)) } },
        )
    }

    previewing?.let { slot ->
        val r = remember(slot.key, rev) { load(slot.key) }
        AlertDialog(
            onDismissRequest = { previewing = null },
            title = { Text(keyedString(slot.labelKey)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TexturePreview(r, Modifier.fillMaxWidth())
                    if (r != null) Text("${r.width}×${r.height}", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { previewing = null }) { Text(stringResource(R.string.action_close)) } },
        )
    }

    if (resetAsk) AlertDialog(
        onDismissRequest = { resetAsk = false },
        title = { Text(stringResource(R.string.armor_reset)) },
        text = { Text(stringResource(R.string.armor_reset_body)) },
        confirmButton = { TextButton(onClick = { resetAsk = false; onRemove(layer1.key); onRemove(layer2.key); error = null; info = emptyList() }) { Text(stringResource(R.string.armor_reset)) } },
        dismissButton = { TextButton(onClick = { resetAsk = false }) { Text(stringResource(R.string.action_cancel)) } },
    )
}
