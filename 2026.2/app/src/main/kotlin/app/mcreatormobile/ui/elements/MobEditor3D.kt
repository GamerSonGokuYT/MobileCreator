package app.mcreatormobile.ui.elements

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.mcreatormobile.R
import app.mcreatormobile.workspace.textures.Colors
import app.mcreatormobile.workspace.textures.ModelTextures
import app.mcreatormobile.workspace.textures.Models
import app.mcreatormobile.workspace.textures.PixelCanvas
import app.mcreatormobile.workspace.textures.Quad
import app.mcreatormobile.workspace.textures.Raster

private enum class Brush(val labelRes: Int) {
    PEN(R.string.tex_tool_pen), ERASER(R.string.tex_tool_eraser), FILL(R.string.tex_tool_fill), PICK(R.string.tex_tool_pick),
}

/** Quarter turns for the "front / back / left / right / top" buttons. */
private val PRESETS = listOf(
    R.string.tex_3d_front to (0f to 0f), R.string.tex_3d_back to (Math.PI.toFloat() to 0f),
    R.string.tex_3d_left to ((Math.PI / 2).toFloat() to 0f), R.string.tex_3d_right to (-(Math.PI / 2).toFloat() to 0f),
    R.string.tex_3d_top to (0f to 1.4f),
)

/** Paint a mob straight on its 3D body. Parts can be hidden to reach the surface behind them, then shown again. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun Mob3DEditorDialog(initial: Raster?, onSave: (Raster) -> Unit, onClose: () -> Unit) {
    val canvas = remember {
        PixelCanvas(64, 64).also { c ->
            if (initial != null) {
                val start = when {
                    initial.width == 64 && initial.height == 32 -> ModelTextures.legacyToModern(initial) // old layout: fill in the left limbs
                    initial.width == 64 && initial.height == 64 -> initial
                    else -> PixelCanvas(64, 64).also { b -> b.paste(initial, 0, 0) }.snapshot()
                }
                c.loadRaster(start, recordUndo = false)
            }
        }
    }
    var version by remember { mutableIntStateOf(0) }
    var creeper by remember { mutableStateOf(false) }
    var hidden by remember { mutableStateOf(setOf<String>()) }
    var yaw by remember { mutableFloatStateOf(0.5f) }
    var pitch by remember { mutableFloatStateOf(0.25f) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var paintMode by remember { mutableStateOf(true) }
    var brush by remember { mutableStateOf(Brush.PEN) }
    var color by remember { mutableIntStateOf(Colors.PALETTE[14]) }
    var hex by remember { mutableStateOf(Colors.hex(color)) }

    val model = remember(creeper) { if (creeper) Models.creeper() else Models.humanoid(true) }
    val raster = remember(version, creeper) { canvas.snapshot() }
    fun setColor(c: Int) { color = c; hex = Colors.hex(c) }

    fun paintAt(q: Quad) {
        when (brush) {
            Brush.PEN -> canvas.set(q.tx, q.ty, color)
            Brush.ERASER -> canvas.erase(q.tx, q.ty)
            Brush.FILL -> canvas.fill(q.tx, q.ty, color)
            Brush.PICK -> { val p = canvas.get(q.tx, q.ty); if (p ushr 24 != 0) setColor(p) }
        }
        version++
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Scaffold(topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.tex_3d_title)) },
                    navigationIcon = { TextButton(onClick = onClose) { Text(stringResource(R.string.action_cancel)) } },
                    actions = { Button(onClick = { onSave(canvas.snapshot()); onClose() }, modifier = Modifier.padding(end = 8.dp)) { Text(stringResource(R.string.tex_save)) } },
                )
            }) { pad ->
                Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ModelViewport(
                        model, raster, hidden, yaw, pitch, zoom, paintMode,
                        onRotate = { dy, dp -> yaw += dy; pitch = (pitch + dp).coerceIn(-1.5f, 1.5f) },
                        onStrokeStart = { canvas.beginEdit() }, onPaint = ::paintAt,
                        modifier = Modifier.fillMaxWidth().aspectRatio(1f).background(Color(0xFF2B2B33)),
                    )
                    Text(stringResource(R.string.tex_3d_hint), style = MaterialTheme.typography.bodySmall)

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = paintMode, onClick = { paintMode = true }, label = { Text(stringResource(R.string.tex_3d_paint)) })
                        FilterChip(selected = !paintMode, onClick = { paintMode = false }, label = { Text(stringResource(R.string.tex_3d_rotate)) })
                        PRESETS.forEach { (label, p) -> OutlinedButton(onClick = { yaw = p.first; pitch = p.second }) { Text(stringResource(label)) } }
                    }
                    Text(stringResource(R.string.tex_3d_zoom), style = MaterialTheme.typography.labelMedium)
                    Slider(value = zoom, onValueChange = { zoom = it }, valueRange = 0.5f..2.5f)

                    // ---- model and parts
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !creeper, onClick = { if (creeper) { creeper = false; hidden = emptySet(); canvas.beginEdit(); canvas.resize(64, 64); version++ } }, label = { Text(stringResource(R.string.mdl_humanoid)) })
                        FilterChip(selected = creeper, onClick = { if (!creeper) { creeper = true; hidden = emptySet(); canvas.beginEdit(); canvas.resize(64, 32); version++ } }, label = { Text(stringResource(R.string.mdl_creeper)) })
                    }
                    Text(stringResource(R.string.tex_3d_parts), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        model.parts.forEach { p ->
                            val shown = p.id !in hidden
                            FilterChip(selected = shown, onClick = { hidden = if (shown) hidden + p.id else hidden - p.id }, label = { Text(keyedString(p.labelKey)) })
                        }
                    }

                    // ---- brush
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Brush.values().forEach { b -> FilterChip(selected = brush == b, onClick = { brush = b; paintMode = true }, label = { Text(stringResource(b.labelRes)) }) }
                        OutlinedButton(onClick = { canvas.undo(); version++ }, enabled = canvas.canUndo) { Text(stringResource(R.string.tex_undo)) }
                        OutlinedButton(onClick = { canvas.redo(); version++ }, enabled = canvas.canRedo) { Text(stringResource(R.string.tex_redo)) }
                    }

                    // ---- flat view of the picture, so the layout can be seen
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        TexturePreview(raster, Modifier.size(96.dp))
                        Text(stringResource(R.string.tex_3d_note), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    }

                    // ---- colours
                    Text(stringResource(R.string.tex_colors), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Colors.PALETTE.forEach { c -> Swatch(c, selected = c == color) { setColor(c) } }
                    }
                    val used = remember(version) { canvas.usedColors() }
                    if (used.isNotEmpty()) {
                        Text(stringResource(R.string.tex_used), style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            used.forEach { c -> Swatch(c, selected = c == color) { setColor(c) } }
                        }
                    }
                    OutlinedTextField(
                        hex, { hex = it; Colors.parse(it)?.let { c -> color = c } }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(stringResource(R.string.tex_hex)) }, isError = Colors.parse(hex) == null,
                    )
                    Channel("R", color shr 16 and 0xff) { setColor(Colors.argb(it, color shr 8 and 0xff, color and 0xff)) }
                    Channel("G", color shr 8 and 0xff) { setColor(Colors.argb(color shr 16 and 0xff, it, color and 0xff)) }
                    Channel("B", color and 0xff) { setColor(Colors.argb(color shr 16 and 0xff, color shr 8 and 0xff, it)) }
                }
            }
        }
    }
}
