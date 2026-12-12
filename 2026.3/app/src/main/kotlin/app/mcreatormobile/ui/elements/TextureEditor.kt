package app.mcreatormobile.ui.elements

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.Switch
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.IntSize
import app.mcreatormobile.workspace.textures.ArmorLayers
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.text.KeyboardOptions
import app.mcreatormobile.R
import app.mcreatormobile.workspace.textures.Colors
import app.mcreatormobile.workspace.textures.PixelCanvas
import app.mcreatormobile.workspace.textures.Raster
import app.mcreatormobile.workspace.textures.TextureSlot
import app.mcreatormobile.workspace.textures.TextureSlots

private enum class Tool(val labelRes: Int) {
    PEN(R.string.tex_tool_pen), ERASER(R.string.tex_tool_eraser), FILL(R.string.tex_tool_fill),
    LINE(R.string.tex_tool_line), RECT(R.string.tex_tool_rect), ELLIPSE(R.string.tex_tool_ellipse), PICK(R.string.tex_tool_pick),
}

private fun isShape(t: Tool) = t == Tool.LINE || t == Tool.RECT || t == Tool.ELLIPSE

/** Draws a [Raster] (or nothing) as a small preview with a checkerboard behind transparent pixels. */
@Composable
fun TexturePreview(raster: Raster?, modifier: Modifier = Modifier, placeholder: Color = Color.Gray) {
    Canvas(modifier.aspectRatio(1f)) {
        if (raster == null) { drawRect(placeholder.copy(alpha = 0.35f)); return@Canvas }
        val cell = size.width / maxOf(raster.width, raster.height)
        for (y in 0 until raster.height) for (x in 0 until raster.width) {
            val c = raster[x, y]
            if (c ushr 24 == 0) {
                drawRect(if ((x + y) % 2 == 0) Color(0xFFBBBBBB) else Color(0xFF999999), Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
            } else drawRect(Color(c), Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
        }
    }
}

/** The "Textures" card of the element editor: one row per texture the element needs. */
@Composable
fun TextureSection(slots: List<TextureSlot>, drawn: Set<String>, rev: Int, load: (String) -> Raster?, onPick: (TextureSlot) -> Unit, onEdit3D: (TextureSlot) -> Unit, onEdit: (TextureSlot) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (slots.any { it.labelKey == "tex_face_top" }) BlockFaceNet(slots, drawn, rev, load)
        slots.forEach { slot ->
            Row(Modifier.fillMaxWidth().clickable { onEdit(slot) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val shown = remember(slot.key, rev, slot.key in drawn) { if (slot.key in drawn) load(slot.key) else null }
                TexturePreview(shown, Modifier.size(48.dp))
                Column(Modifier.weight(1f)) {
                    Text(androidx.compose.ui.res.stringResource(labelId(slot.labelKey)), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        (if (slot.key in drawn) stringResource(R.string.tex_drawn) else stringResource(R.string.tex_not_drawn)) + " · ${slot.width}×${slot.height}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.End) {
                    OutlinedButton(onClick = { onPick(slot) }) { Text(stringResource(R.string.tex_pick)) }
                    if (slot.labelKey == "tex_mob") OutlinedButton(onClick = { onEdit3D(slot) }) { Text(stringResource(R.string.tex_3d_edit)) }
                    OutlinedButton(onClick = { onEdit(slot) }) { Text(stringResource(R.string.tex_edit)) }
                }
            }
        }
    }
}

/** The unfolded cube of a block with one texture per face: top above the four sides, the main (bottom) texture below. */
@Composable
private fun BlockFaceNet(slots: List<TextureSlot>, drawn: Set<String>, rev: Int, load: (String) -> Raster?) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        NetFace("tex_face_top", slots, drawn, rev, load)
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            NetFace("tex_face_left", slots, drawn, rev, load); NetFace("tex_face_front", slots, drawn, rev, load)
            NetFace("tex_face_right", slots, drawn, rev, load); NetFace("tex_face_back", slots, drawn, rev, load)
        }
        NetFace("tex_main", slots, drawn, rev, load)
    }
}

@Composable
private fun NetFace(label: String, slots: List<TextureSlot>, drawn: Set<String>, rev: Int, load: (String) -> Raster?) {
    val slot = slots.firstOrNull { it.labelKey == label }
    val shown = remember(slot?.key, rev, slot?.key in drawn) { if (slot != null && slot.key in drawn) load(slot.key) else null }
    TexturePreview(shown, Modifier.size(52.dp))
}

@Composable
private fun labelId(key: String): Int {
    val ctx = LocalContext.current
    return ctx.resources.getIdentifier(key, "string", ctx.resources.getResourcePackageName(app.mcreatormobile.R.string.app_name)).takeIf { it != 0 } ?: R.string.tex_main
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TextureEditorDialog(
    slot: TextureSlot, initial: Raster?, hasSaved: Boolean,
    onSave: (Raster) -> Unit, onRemove: () -> Unit, onClose: () -> Unit,
) {
    val canvas = remember(slot.key) { PixelCanvas(initial?.width ?: slot.width, initial?.height ?: slot.height).also { c -> initial?.let { c.loadRaster(it, recordUndo = false) } } }
    var version by remember { mutableIntStateOf(0) }       // bump to redraw after the model changed
    var tool by remember { mutableStateOf(Tool.PEN) }
    var color by remember { mutableIntStateOf(Colors.PALETTE[14]) }
    var mirrorX by remember { mutableStateOf(false) }
    var mirrorY by remember { mutableStateOf(false) }
    var lineStart by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var lineNow by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var hex by remember { mutableStateOf(Colors.hex(color)) }
    var wText by remember { mutableStateOf(canvas.width.toString()) }
    var hText by remember { mutableStateOf(canvas.height.toString()) }
    var importFailed by remember { mutableStateOf(false) }
    var hueShift by remember { mutableFloatStateOf(0f) }
    var zoom by remember { mutableFloatStateOf(1f) }       // 1 = the whole picture fits; more = bigger pixels, moved with the pan sliders
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }
    val ctx = LocalContext.current

    fun setColor(c: Int) { color = c; hex = Colors.hex(c) }
    fun touch() { version++ }

    /** The pixel under a touch point of the (possibly zoomed and panned) drawing surface. */
    fun texelAt(o: Offset, sz: IntSize): Pair<Int, Int> {
        val cell = sz.width * zoom / canvas.width
        val offX = panX * sz.width * (zoom - 1f); val offY = panY * sz.height * (zoom - 1f)
        return Math.floor(((o.x + offX) / cell).toDouble()).toInt() to Math.floor(((o.y + offY) / cell).toDouble()).toInt()
    }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val bmp = try { ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } } catch (e: Exception) { null }
        if (bmp == null || bmp.width > Raster.MAX || bmp.height > Raster.MAX) { importFailed = true; return@rememberLauncherForActivityResult }
        val px = IntArray(bmp.width * bmp.height); bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        canvas.loadRaster(Raster(bmp.width, bmp.height, px)); wText = canvas.width.toString(); hText = canvas.height.toString(); importFailed = false; touch()
    }

    fun apply(x: Int, y: Int, stroke: Boolean) {
        if (!canvas.inside(x, y)) return
        when (tool) {
            Tool.PEN -> canvas.set(x, y, color, mirrorX, mirrorY)
            Tool.ERASER -> canvas.erase(x, y, mirrorX, mirrorY)
            Tool.FILL -> if (!stroke) canvas.fill(x, y, color)
            Tool.PICK -> if (!stroke) { val p = canvas.get(x, y); if (p ushr 24 != 0) setColor(p) }
            else -> {}
        }
        touch()
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Scaffold(topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.tex_title)) },
                    navigationIcon = { TextButton(onClick = onClose) { Text(stringResource(R.string.action_cancel)) } },
                    actions = { Button(onClick = { onSave(canvas.snapshot()); onClose() }, modifier = Modifier.padding(end = 8.dp)) { Text(stringResource(R.string.tex_save)) } },
                )
            }) { pad ->
                Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // ---- drawing surface
                    val aspect = canvas.width.toFloat() / canvas.height
                    Box(Modifier.fillMaxWidth().aspectRatio(aspect).border(1.dp, MaterialTheme.colorScheme.outline)) {
                        @Suppress("UNUSED_EXPRESSION") version
                        Canvas(
                            Modifier.fillMaxSize()
                                .pointerInput(tool, color, mirrorX, mirrorY, canvas.width, canvas.height, zoom, panX, panY) {
                                    detectTapGestures { o ->
                                        val (x, y) = texelAt(o, size)
                                        if (isShape(tool)) {
                                            canvas.beginEdit()
                                            if (tool == Tool.LINE) canvas.line(x, y, x, y, color, mirrorX, mirrorY) else canvas.rect(x, y, x, y, color, true, mirrorX, mirrorY)
                                            touch()
                                        } else { canvas.beginEdit(); apply(x, y, stroke = false) }
                                    }
                                }
                                .pointerInput(tool, color, mirrorX, mirrorY, canvas.width, canvas.height, zoom, panX, panY) {
                                    detectDragGestures(
                                        onDragStart = { o ->
                                            val (x, y) = texelAt(o, size)
                                            if (isShape(tool)) { lineStart = x to y; lineNow = x to y }
                                            else { canvas.beginEdit(); apply(x, y, stroke = true) }
                                        },
                                        onDrag = { change, _ ->
                                            val (tx, ty) = texelAt(change.position, size)
                                            val x = tx.coerceIn(0, canvas.width - 1)
                                            val y = ty.coerceIn(0, canvas.height - 1)
                                            if (lineStart != null) lineNow = x to y else apply(x, y, stroke = true)
                                        },
                                        onDragEnd = {
                                            val s = lineStart; val e = lineNow
                                            if (s != null && e != null) {
                                                canvas.beginEdit()
                                                if (tool == Tool.LINE) canvas.line(s.first, s.second, e.first, e.second, color, mirrorX, mirrorY)
                                                else if (tool == Tool.ELLIPSE) canvas.ellipse(s.first, s.second, e.first, e.second, color, false, mirrorX, mirrorY)
                                                else canvas.rect(s.first, s.second, e.first, e.second, color, false, mirrorX, mirrorY)
                                                touch()
                                            }
                                            lineStart = null; lineNow = null
                                        },
                                        onDragCancel = { lineStart = null; lineNow = null },
                                    )
                                },
                        ) {
                            if (version < 0) return@Canvas // reading the counter here makes every edit redraw the picture
                            val cell = size.width * zoom / canvas.width
                            val offX = panX * size.width * (zoom - 1f); val offY = panY * size.height * (zoom - 1f)
                            clipRect { translate(-offX, -offY) {
                            for (y in 0 until canvas.height) for (x in 0 until canvas.width) {
                                val c = canvas.get(x, y)
                                val tl = Offset(x * cell, y * cell); val sz = Size(cell + 0.5f, cell + 0.5f)
                                drawRect(if ((x + y) % 2 == 0) Color(0xFFCCCCCC) else Color(0xFFAAAAAA), tl, sz)
                                if (c ushr 24 != 0) drawRect(Color(c), tl, sz)
                            }
                            if (cell >= 8f) {
                                val g = Color(0x33000000)
                                for (i in 0..canvas.width) drawLine(g, Offset(i * cell, 0f), Offset(i * cell, canvas.height * cell), 1f)
                                for (i in 0..canvas.height) drawLine(g, Offset(0f, i * cell), Offset(canvas.width * cell, i * cell), 1f)
                            }
                            val s = lineStart; val e = lineNow
                            if (s != null && e != null) {
                                val a = Offset((s.first + 0.5f) * cell, (s.second + 0.5f) * cell); val b = Offset((e.first + 0.5f) * cell, (e.second + 0.5f) * cell)
                                if (tool == Tool.LINE) drawLine(Color(color), a, b, cell)
                                else if (tool == Tool.ELLIPSE) drawOval(Color(color).copy(alpha = 0.6f), Offset(minOf(a.x, b.x) - cell / 2, minOf(a.y, b.y) - cell / 2), Size(Math.abs(a.x - b.x) + cell, Math.abs(a.y - b.y) + cell))
                                else drawRect(Color(color).copy(alpha = 0.6f), Offset(minOf(a.x, b.x) - cell / 2, minOf(a.y, b.y) - cell / 2), Size(Math.abs(a.x - b.x) + cell, Math.abs(a.y - b.y) + cell))
                            }
                            } }
                        }
                    }

                    // ---- zoom, size, transparency and armor checks
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.tex_zoom) + " ${"%.1f".format(zoom)}×", Modifier.size(width = 96.dp, height = 24.dp))
                        Slider(value = zoom, onValueChange = { zoom = it; if (it <= 1f) { panX = 0f; panY = 0f } }, valueRange = 1f..8f, modifier = Modifier.weight(1f))
                    }
                    if (zoom > 1f) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("X", Modifier.size(width = 24.dp, height = 24.dp)); Slider(value = panX, onValueChange = { panX = it }, valueRange = 0f..1f, modifier = Modifier.weight(1f))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Y", Modifier.size(width = 24.dp, height = 24.dp)); Slider(value = panY, onValueChange = { panY = it }, valueRange = 0f..1f, modifier = Modifier.weight(1f))
                        }
                    }
                    @Suppress("UNUSED_EXPRESSION") version
                    val clear = canvas.snapshot().pixels.count { it ushr 24 == 0 } * 100 / (canvas.width * canvas.height)
                    Text(stringResource(R.string.tex_info, canvas.width, canvas.height, clear), style = MaterialTheme.typography.bodySmall)
                    val armorTarget = when (slot.labelKey) { "tex_armor_layer1" -> ArmorLayers.Target.LAYER1; "tex_armor_layer2" -> ArmorLayers.Target.LAYER2; else -> null }
                    if (armorTarget != null) {
                        val check = ArmorLayers.prepare(canvas.snapshot(), armorTarget, fix = false)
                        check.problems.forEach { Text(keyedString("armor_problem_" + it.name), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                        check.warnings.forEach { Text(keyedString("armor_warn_" + it.name), style = MaterialTheme.typography.bodySmall) }
                    }

                    // ---- how the texture looks when repeated (blocks are tiled in the world)
                    @Suppress("UNUSED_EXPRESSION") version
                    if (canvas.width * canvas.height <= 4096) {
                        Text(stringResource(R.string.tex_tiled), style = MaterialTheme.typography.titleSmall)
                        TiledPreview(canvas.snapshot(), Modifier.fillMaxWidth(0.5f))
                    }

                    @Suppress("UNUSED_EXPRESSION") version
                    if (canvas.width * canvas.height <= 4096) {
                        Text(stringResource(R.string.tex_preview3d), style = MaterialTheme.typography.titleSmall)
                        Preview3DPanel(canvas.snapshot(), Modifier.fillMaxWidth())
                    }

                    // ---- tools
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Tool.values().forEach { t -> FilterChip(selected = tool == t, onClick = { tool = t }, label = { Text(stringResource(t.labelRes)) }) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = mirrorX, onCheckedChange = { mirrorX = it }); Text(stringResource(R.string.tex_mirror_x), Modifier.padding(start = 8.dp, end = 16.dp))
                        Switch(checked = mirrorY, onCheckedChange = { mirrorY = it }); Text(stringResource(R.string.tex_mirror_y), Modifier.padding(start = 8.dp))
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { canvas.undo(); touch() }, enabled = canvas.canUndo) { Text(stringResource(R.string.tex_undo)) }
                        OutlinedButton(onClick = { canvas.redo(); touch() }, enabled = canvas.canRedo) { Text(stringResource(R.string.tex_redo)) }
                        OutlinedButton(onClick = { canvas.beginEdit(); canvas.clear(); touch() }) { Text(stringResource(R.string.tex_clear)) }
                        OutlinedButton(onClick = { canvas.beginEdit(); canvas.flipHorizontal(); touch() }) { Text(stringResource(R.string.tex_flip_h)) }
                        OutlinedButton(onClick = { canvas.beginEdit(); canvas.flipVertical(); touch() }) { Text(stringResource(R.string.tex_flip_v)) }
                        if (canvas.width == canvas.height) OutlinedButton(onClick = { canvas.beginEdit(); canvas.rotateRight(); touch() }) { Text(stringResource(R.string.tex_rotate)) }
                        OutlinedButton(onClick = { canvas.beginEdit(); canvas.outline(color); touch() }) { Text(stringResource(R.string.tex_outline)) }
                        OutlinedButton(onClick = { canvas.beginEdit(); canvas.adjustBrightness(15); touch() }) { Text(stringResource(R.string.tex_lighter)) }
                        OutlinedButton(onClick = { canvas.beginEdit(); canvas.adjustBrightness(-15); touch() }) { Text(stringResource(R.string.tex_darker)) }
                        OutlinedButton(onClick = { canvas.beginEdit(); canvas.noise(12); touch() }) { Text(stringResource(R.string.tex_noise)) }
                        OutlinedButton(onClick = { importer.launch(arrayOf("image/*")) }) { Text(stringResource(R.string.tex_import)) }
                    }
                    if (importFailed) Text(stringResource(R.string.tex_import_failed), color = MaterialTheme.colorScheme.error)

                    // ---- recolour: turn every colour of the picture, or paint it all in the chosen colour's hue
                    Text(stringResource(R.string.tex_recolor), style = MaterialTheme.typography.titleSmall)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${hueShift.toInt()}°", Modifier.size(width = 48.dp, height = 24.dp))
                        Slider(value = hueShift, onValueChange = { hueShift = it }, valueRange = -180f..180f, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = { canvas.beginEdit(); canvas.shiftHue(hueShift); hueShift = 0f; touch() }) { Text(stringResource(R.string.tex_hue_apply)) }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { canvas.beginEdit(); canvas.tint(color); touch() }) { Text(stringResource(R.string.tex_tint)) }
                        OutlinedButton(onClick = { canvas.beginEdit(); canvas.adjustSaturation(25); touch() }) { Text(stringResource(R.string.tex_sat_up)) }
                        OutlinedButton(onClick = { canvas.beginEdit(); canvas.adjustSaturation(-25); touch() }) { Text(stringResource(R.string.tex_sat_down)) }
                    }

                    // ---- size
                    Text(stringResource(R.string.tex_size), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextureSlots.SIZES.forEach { s ->
                            FilterChip(selected = canvas.width == s && canvas.height == s, onClick = { canvas.beginEdit(); canvas.resize(s, s); wText = "$s"; hText = "$s"; touch() }, label = { Text("${s}×$s") })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(wText, { wText = it.filter(Char::isDigit).take(3) }, Modifier.weight(1f), singleLine = true, label = { Text(stringResource(R.string.tex_width)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        OutlinedTextField(hText, { hText = it.filter(Char::isDigit).take(3) }, Modifier.weight(1f), singleLine = true, label = { Text(stringResource(R.string.tex_height)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        OutlinedButton(onClick = {
                            val w = wText.toIntOrNull(); val h = hText.toIntOrNull()
                            if (w != null && h != null && w in 1..Raster.MAX && h in 1..Raster.MAX) { canvas.beginEdit(); canvas.resize(w, h); touch() }
                        }) { Text(stringResource(R.string.tex_apply_size)) }
                    }
                    Text(stringResource(R.string.tex_size_note), style = MaterialTheme.typography.bodySmall)

                    // ---- colours
                    Text(stringResource(R.string.tex_colors), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Colors.PALETTE.forEach { c -> Swatch(c, selected = c == color) { setColor(c) } }
                    }
                    @Suppress("UNUSED_EXPRESSION") version
                    val used = canvas.usedColors()
                    if (used.isNotEmpty()) {
                        Text(stringResource(R.string.tex_used), style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            used.forEach { c -> Swatch(c, selected = c == color) { setColor(c) } }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(40.dp).background(Color(color)).border(1.dp, MaterialTheme.colorScheme.outline))
                        OutlinedTextField(
                            hex, { hex = it; Colors.parse(it)?.let { c -> color = c } }, Modifier.weight(1f), singleLine = true,
                            label = { Text(stringResource(R.string.tex_hex)) }, isError = Colors.parse(hex) == null,
                        )
                    }
                    Channel("R", color shr 16 and 0xff) { setColor(Colors.argb(it, color shr 8 and 0xff, color and 0xff, color ushr 24)) }
                    Channel("G", color shr 8 and 0xff) { setColor(Colors.argb(color shr 16 and 0xff, it, color and 0xff, color ushr 24)) }
                    Channel("B", color and 0xff) { setColor(Colors.argb(color shr 16 and 0xff, color shr 8 and 0xff, it, color ushr 24)) }
                    Channel("A", color ushr 24) { setColor(Colors.argb(color shr 16 and 0xff, color shr 8 and 0xff, color and 0xff, it)) }

                    if (hasSaved) OutlinedButton(onClick = { onRemove(); onClose() }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.tex_remove)) }
                }
            }
        }
    }
}

/** The picture repeated 3 x 3, to check that edges fit together. */
@Composable
private fun TiledPreview(raster: Raster, modifier: Modifier = Modifier) {
    Canvas(modifier.aspectRatio(1f)) {
        val n = 3
        val tile = size.width / n
        val cell = tile / maxOf(raster.width, raster.height)
        drawRect(Color(0xFF444444))
        for (ty in 0 until n) for (tx in 0 until n) for (y in 0 until raster.height) for (x in 0 until raster.width) {
            val c = raster[x, y]
            if (c ushr 24 == 0) continue
            drawRect(Color(c), Offset(tx * tile + x * cell, ty * tile + y * cell), Size(cell + 0.5f, cell + 0.5f))
        }
    }
}

@Composable
internal fun Swatch(color: Int, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(30.dp).background(Color(color))
            .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
            .clickable(onClick = onClick),
    )
}

@Composable
internal fun Channel(name: String, value: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("$name ${value.toString().padStart(3)}", Modifier.size(width = 64.dp, height = 24.dp))
        Slider(value = value.toFloat(), onValueChange = { onChange(it.toInt()) }, valueRange = 0f..255f)
    }
}
