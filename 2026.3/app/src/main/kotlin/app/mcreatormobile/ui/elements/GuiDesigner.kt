package app.mcreatormobile.ui.elements

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.mcreatormobile.workspace.gui.GuiItem
import app.mcreatormobile.workspace.gui.GuiLayout
import kotlin.math.roundToInt

@Composable
private fun gt(key: String): String {
    val ctx = LocalContext.current
    val id = ctx.resources.getIdentifier(key, "string", ctx.resources.getResourcePackageName(app.mcreatormobile.R.string.app_name))
    return if (id != 0) ctx.getString(id) else key
}

private fun kindColor(kind: String): Color = when (kind) {
    "label" -> Color(0xFFE0E0E0); "button" -> Color(0xFF6E8BD6); "textfield" -> Color(0xFFD6C36E); "checkbox" -> Color(0xFF7ED68B)
    "slider" -> Color(0xFFD67EC7); "image" -> Color(0xFF7ED6D0); "tooltip" -> Color(0xFFB0B0B0); "inputslot" -> Color(0xFFD6967E); else -> Color(0xFFD65C5C)
}

/**
 * Visual GUI designer: shows the window with every component as a box, drag a box to move it, tap to select it, add and delete
 * components, fine-tune with the arrows. It edits the same text as the `components` field below it, so both stay in sync.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GuiDesigner(value: String, winW: Int, winH: Int, onChange: (String) -> Unit) {
    var items by remember(value) { mutableStateOf(GuiLayout.parse(value)) }
    var selected by remember { mutableIntStateOf(-1) }
    val live by rememberUpdatedState(items)
    val commit by rememberUpdatedState<(List<GuiItem>) -> Unit> { next -> items = next; onChange(GuiLayout.toText(next)) }
    val w = winW.coerceAtLeast(16)
    val h = winH.coerceAtLeast(16)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(gt("gui_designer_title"), style = MaterialTheme.typography.titleSmall)
        Canvas(
            Modifier.fillMaxWidth().aspectRatio(w.toFloat() / h.toFloat()).background(Color(0xFF3A3A44))
                .pointerInput(w, h) {
                    detectTapGestures { o ->
                        val s = size.width.toFloat() / w
                        selected = GuiLayout.hit(live, (o.x / s).toInt(), (o.y / s).toInt())
                    }
                }
                .pointerInput(w, h) {
                    var origin: GuiItem? = null
                    var moved = Offset.Zero
                    detectDragGestures(
                        onDragStart = { o ->
                            val s = size.width.toFloat() / w
                            selected = GuiLayout.hit(live, (o.x / s).toInt(), (o.y / s).toInt())
                            origin = live.getOrNull(selected); moved = Offset.Zero
                        },
                        onDrag = { change, drag ->
                            change.consume()
                            val start = origin ?: return@detectDragGestures
                            moved += drag
                            val s = size.width.toFloat() / w
                            val next = GuiLayout.clamp(start, start.x + (moved.x / s).roundToInt(), start.y + (moved.y / s).roundToInt(), w, h)
                            items = live.toMutableList().also { it[selected] = next }
                        },
                        onDragEnd = { if (origin != null) commit(items); origin = null },
                        onDragCancel = { origin = null },
                    )
                },
        ) {
            val s = size.width / w
            live.forEachIndexed { i, it ->
                val tl = Offset(it.x * s, it.y * s)
                val sz = Size(it.width * s, it.height * s)
                drawRect(kindColor(it.kind), tl, sz)
                drawRect(if (i == selected) Color.White else Color(0x66000000), tl, sz, style = Stroke(width = if (i == selected) 3f else 1f))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            GuiLayout.KINDS.forEach { k ->
                OutlinedButton(onClick = {
                    val next = live + GuiLayout.newItem(k, (w / 4).coerceAtLeast(0), (h / 4).coerceAtLeast(0))
                    selected = next.lastIndex
                    commit(next)
                }) { Text("+ " + gt("gui_kind_$k")) }
            }
        }
        val sel = live.getOrNull(selected)
        if (sel == null) {
            Text(gt("gui_none_selected"), style = MaterialTheme.typography.bodySmall)
        } else {
            Text(gt("gui_kind_${sel.kind}") + "  (" + sel.x + ", " + sel.y + ")", style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                fun nudge(dx: Int, dy: Int) = commit(live.toMutableList().also { it[selected] = GuiLayout.clamp(sel, sel.x + dx, sel.y + dy, w, h) })
                TextButton(onClick = { nudge(-1, 0) }) { Text("◀") }
                TextButton(onClick = { nudge(1, 0) }) { Text("▶") }
                TextButton(onClick = { nudge(0, -1) }) { Text("▲") }
                TextButton(onClick = { nudge(0, 1) }) { Text("▼") }
                OutlinedButton(onClick = { commit(live.toMutableList().also { it.removeAt(selected) }); selected = -1 }) { Text(gt("gui_delete")) }
            }
            sel.title?.let { title ->
                OutlinedTextField(
                    value = title, onValueChange = { t -> commit(live.toMutableList().also { it[selected] = sel.withTitle(t) }) },
                    label = { Text(gt("gui_text_of")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
