package app.mcreatormobile.workspace.textures

import app.mcreatormobile.workspace.textures.ArmorLayers.Problem
import app.mcreatormobile.workspace.textures.ArmorLayers.Target
import app.mcreatormobile.workspace.textures.ArmorLayers.Warning
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ArmorLayersTest {
    private fun fill(w: Int, h: Int, argb: Int = 0xFFAA5500.toInt(), x0: Int = 0, y0: Int = 0, x1: Int = w, y1: Int = h) =
        Raster(w, h, IntArray(w * h) { i -> if (i % w in x0 until x1 && i / w in y0 until y1) argb else 0 })

    @Test fun vanillaSizesPassUntouched() {
        for ((w, h) in listOf(64 to 32, 128 to 64, 256 to 128)) {
            val r = fill(w, h)
            val p = ArmorLayers.prepare(r, Target.LAYER1, fix = false)
            assertTrue(p.ok, "$w x $h"); assertTrue(p.raster === r)
        }
        assertTrue(Warning.HIGH_RESOLUTION in ArmorLayers.prepare(fill(128, 64), Target.LAYER1, false).warnings)
    }

    @Test fun wrongSizeIsRefusedWithoutFixAndFixedWithReportedChange() {
        val sq = fill(64, 64, x1 = 64, y1 = 32) // modern skin-style layout: the armor part is the top half
        assertEquals(listOf(Problem.NOT_ARMOR_SIZE), ArmorLayers.prepare(sq, Target.LAYER1, false).problems)
        val fixed = ArmorLayers.prepare(sq, Target.LAYER1, true)
        assertTrue(fixed.ok); assertEquals(64, fixed.raster!!.width); assertEquals(32, fixed.raster!!.height)
        assertTrue(Warning.CROPPED_SQUARE_TO_LAYER in fixed.warnings)
        val odd = ArmorLayers.prepare(fill(100, 90), Target.LAYER2, true)
        assertEquals(128, odd.raster!!.width); assertEquals(64, odd.raster!!.height); assertTrue(Warning.SCALED in odd.warnings)
        assertEquals(64 to 32, ArmorLayers.prepare(fill(10, 10), Target.LAYER1, true).raster!!.let { it.width to it.height })
    }

    @Test fun emptyPicturesAreRefusedEvenAfterCropping() {
        assertEquals(listOf(Problem.EMPTY), ArmorLayers.prepare(Raster.blank(64, 32), Target.LAYER1, true).problems)
        val bottomOnly = fill(64, 64, y0 = 40) // only the half that is cropped away holds pixels
        val p = ArmorLayers.prepare(bottomOnly, Target.LAYER1, true)
        assertNull(p.raster); assertEquals(listOf(Problem.EMPTY), p.problems)
    }

    @Test fun semiTransparentPixelsAreReported() {
        val r = fill(64, 32); r.pixels[5] = 0x80FF0000.toInt()
        assertTrue(Warning.SEMI_TRANSPARENT in ArmorLayers.prepare(r, Target.LAYER1, false).warnings)
        assertFalse(Warning.SEMI_TRANSPARENT in ArmorLayers.prepare(fill(64, 32), Target.LAYER1, false).warnings)
    }

    @Test fun wrongLayerIsSuspected() {
        val helmetOnly = fill(64, 32, x1 = 32, y1 = 16)                 // head area filled = layer 1 content
        assertTrue(Warning.LOOKS_LIKE_LAYER1 in ArmorLayers.prepare(helmetOnly, Target.LAYER2, false).warnings)
        assertFalse(Warning.LOOKS_LIKE_LAYER1 in ArmorLayers.prepare(helmetOnly, Target.LAYER1, false).warnings)
        val legsOnly = fill(64, 32, x1 = 16, y0 = 16)                    // only the leg area filled = layer 2 content
        assertTrue(Warning.LOOKS_LIKE_LAYER2 in ArmorLayers.prepare(legsOnly, Target.LAYER1, false).warnings)
        assertFalse(Warning.LOOKS_LIKE_LAYER2 in ArmorLayers.prepare(legsOnly, Target.LAYER2, false).warnings)
        // HD pictures are judged on the same areas
        assertTrue(Warning.LOOKS_LIKE_LAYER1 in ArmorLayers.prepare(fill(128, 64, x1 = 64, y1 = 32), Target.LAYER2, false).warnings)
    }

    @Test fun iconsMustBeSquare() {
        assertTrue(ArmorLayers.prepare(fill(16, 16), Target.ICON, false).ok)
        assertEquals(listOf(Problem.ICON_NOT_SQUARE), ArmorLayers.prepare(fill(16, 32), Target.ICON, false).problems)
        val f = ArmorLayers.prepare(fill(16, 32), Target.ICON, true).raster!!
        assertEquals(f.width, f.height)
    }

    @Test fun scalingKeepsPixelsCrisp() {
        val r = Raster(2, 2, intArrayOf(0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt(), 0xFFFFFFFF.toInt()))
        val s = ArmorLayers.scale(r, 4, 4)
        assertEquals(0xFFFF0000.toInt(), s[1, 1]); assertEquals(0xFF00FF00.toInt(), s[2, 1]); assertEquals(0xFFFFFFFF.toInt(), s[3, 3])
    }

    @Test fun resourcePathFollowsVanillaNaming() {
        assertEquals("textures/models/armor/ruby_layer_1.png", ArmorLayers.resourcePath("ruby", 1))
    }
}
