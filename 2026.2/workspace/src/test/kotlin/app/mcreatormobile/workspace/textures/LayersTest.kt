package app.mcreatormobile.workspace.textures

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LayersTest {
    private val red = Colors.argb(255, 0, 0); private val blue = Colors.argb(0, 0, 255)

    @Test fun layersCompositeBottomFirst() {
        val s = LayerStack(4)
        s.current.canvas.fill(0, 0, red)
        s.add(); s.current.canvas.set(1, 1, blue)
        val f = s.flatten()
        assertEquals(red, f.pixels[0]); assertEquals(blue, f.pixels[1 * 4 + 1])
        s.layers[1].visible = false
        assertEquals(red, s.flatten().pixels[1 * 4 + 1])
    }

    @Test fun opacityBlendsAndMergeKeepsTheResult() {
        val s = LayerStack(2); s.current.canvas.fill(0, 0, red)
        s.add(); s.current.canvas.fill(0, 0, blue); s.current.opacity = 50
        val half = s.flatten().pixels[0]
        assertTrue((half shr 16 and 0xff) in 120..135 && (half and 0xff) in 120..135, Colors.hex(half))
        s.mergeDown(1)
        assertEquals(1, s.layers.size); assertEquals(half, s.flatten().pixels[0])
    }

    @Test fun layersCanBeMovedDuplicatedAndRemoved() {
        val s = LayerStack(2); s.add("b"); s.add("c")
        s.move(2, 0); assertEquals(listOf("c", "Layer 1", "b"), s.layers.map { it.name })
        s.duplicate(0); assertEquals(4, s.layers.size)
        s.remove(0); s.remove(0); s.remove(0)
        assertTrue(runCatching { s.remove(0) }.isFailure)
    }

    @Test fun newDrawingToolsWork() {
        val c = PixelCanvas(8)
        c.ellipse(0, 0, 7, 7, red, filled = true); assertEquals(red, c.get(3, 3)); assertEquals(0, c.get(0, 0))
        val o = PixelCanvas(8); o.ellipse(0, 0, 7, 7, red, filled = false); assertEquals(0, o.get(3, 3)); assertEquals(red, o.get(3, 0))
        assertEquals(red, c.pick(3, 3)); assertNull(c.pick(9, 9))
        val p = PixelCanvas(4); p.set(1, 1, red); p.outline(blue); assertEquals(blue, p.get(0, 1)); assertEquals(0, p.get(3, 3))
        p.beginEdit(); p.adjustBrightness(50); assertTrue((p.get(1, 1) shr 8 and 0xff) > 100); p.undo(); assertEquals(red, p.get(1, 1))
        val n1 = PixelCanvas(4); n1.fill(0, 0, red); n1.noise(20, 5); val n2 = PixelCanvas(4); n2.fill(0, 0, red); n2.noise(20, 5)
        assertEquals(n1.snapshot().pixels.toList(), n2.snapshot().pixels.toList())
        val q = PixelCanvas(4); q.paste(c.copyRect(2, 2, 2, 2), 0, 0); assertEquals(red, q.get(0, 0))
    }
}
