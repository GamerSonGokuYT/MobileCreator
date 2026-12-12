package app.mcreatormobile.ui.elements

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.mcreatormobile.R
import app.mcreatormobile.workspace.textures.Model3D
import app.mcreatormobile.workspace.textures.ModelTextures
import app.mcreatormobile.workspace.textures.Models
import app.mcreatormobile.workspace.textures.Quad
import app.mcreatormobile.workspace.textures.Raster
import app.mcreatormobile.workspace.textures.Renderer
import app.mcreatormobile.workspace.textures.View

/** A string looked up by its resource name (the model and part labels live in the workspace module as plain keys). */
@Composable
internal fun keyedString(key: String): String {
    val ctx = LocalContext.current
    val id = ctx.resources.getIdentifier(key, "string", ctx.resources.getResourcePackageName(app.mcreatormobile.R.string.app_name))
    return if (id != 0) stringResource(id) else key
}

private class Snap(val model: Model3D, val hidden: Set<String>, val yaw: Float, val pitch: Float, val zoom: Float)

private fun viewFor(w: Float, h: Float, s: Snap) = View(s.yaw, s.pitch, minOf(w, h) / (2.3f * s.model.radius) * s.zoom, w / 2f, h / 2f)

/**
 * Draws [model] textured with [raster]. With [paintMode] a tap or drag reports the texel under the finger through [onPaint]
 * (parts in [hidden] are skipped, so what is behind them can be reached); otherwise a drag turns the model.
 */
@Composable
fun ModelViewport(
    model: Model3D, raster: Raster, hidden: Set<String>, yaw: Float, pitch: Float, zoom: Float,
    paintMode: Boolean, onRotate: (Float, Float) -> Unit, onStrokeStart: () -> Unit, onPaint: (Quad) -> Unit,
    modifier: Modifier = Modifier,
) {
    val snap by rememberUpdatedState(Snap(model, hidden, yaw, pitch, zoom))
    val rotate by rememberUpdatedState(onRotate)
    val start by rememberUpdatedState(onStrokeStart)
    val paint by rememberUpdatedState(onPaint)
    val path = remember { Path() }

    Canvas(
        modifier
            .pointerInput(paintMode) {
                fun hit(x: Float, y: Float): Quad? {
                    val s = snap
                    return Renderer.pick(Renderer.quads(s.model, s.hidden, viewFor(size.width.toFloat(), size.height.toFloat(), s)), x, y)
                }
                if (paintMode) detectTapGestures { o -> hit(o.x, o.y)?.let { start(); paint(it) } }
            }
            .pointerInput(paintMode) {
                fun hit(x: Float, y: Float): Quad? {
                    val s = snap
                    return Renderer.pick(Renderer.quads(s.model, s.hidden, viewFor(size.width.toFloat(), size.height.toFloat(), s)), x, y)
                }
                detectDragGestures(
                    onDragStart = { o -> if (paintMode) { start(); hit(o.x, o.y)?.let { paint(it) } } },
                    onDrag = { change, drag -> if (paintMode) hit(change.position.x, change.position.y)?.let { paint(it) } else rotate(drag.x * 0.01f, drag.y * 0.01f) },
                )
            },
    ) {
        val s = Snap(model, hidden, yaw, pitch, zoom)
        val quads = Renderer.quads(model, hidden, viewFor(size.width, size.height, s))
        for (q in quads) {
            val c = raster[q.tx.coerceIn(0, raster.width - 1), q.ty.coerceIn(0, raster.height - 1)]
            val base = if (c ushr 24 < 128) (if ((q.tx + q.ty) % 2 == 0) Color(0xFF8A8A8A) else Color(0xFF777777)) else Color(c)
            val col = Color(base.red * q.shade, base.green * q.shade, base.blue * q.shade, 1f)
            path.reset()
            path.moveTo(q.xs[0], q.ys[0]); path.lineTo(q.xs[1], q.ys[1]); path.lineTo(q.xs[2], q.ys[2]); path.lineTo(q.xs[3], q.ys[3]); path.close()
            drawPath(path, col)
            drawPath(path, col, style = Stroke(width = 1f)) // covers the hairline gaps between neighbouring texels
        }
    }
}

/** A turnable 3D preview of a picture on a block, an item plate or (for 64x64 / 64x32 pictures) a mob body. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Preview3DPanel(picture: Raster, modifier: Modifier = Modifier) {
    val raster = remember(picture) { ModelTextures.fit(picture, 64) }
    val models = remember(raster.width, raster.height) { Models.suggestions(raster.width, raster.height) }
    var idx by remember(models) { mutableIntStateOf(0) }
    var yaw by remember { mutableFloatStateOf(0.6f) }
    var pitch by remember { mutableFloatStateOf(0.35f) }
    var zoom by remember { mutableFloatStateOf(1f) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            models.forEachIndexed { i, m -> FilterChip(selected = i == idx, onClick = { idx = i }, label = { Text(keyedString(m.labelKey)) }) }
        }
        ModelViewport(
            models[idx], raster, emptySet(), yaw, pitch, zoom, paintMode = false,
            onRotate = { dy, dp -> yaw += dy; pitch = (pitch + dp).coerceIn(-1.5f, 1.5f) }, onStrokeStart = {}, onPaint = {},
            modifier = Modifier.fillMaxWidth().aspectRatio(1f).background(Color(0xFF2B2B33)),
        )
        Text(stringResource(R.string.tex_3d_zoom))
        Slider(value = zoom, onValueChange = { zoom = it }, valueRange = 0.5f..2.5f)
    }
}
