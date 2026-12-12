package app.mcreatormobile.workspace.textures

import app.mcreatormobile.workspace.elements.ElementTypes
import app.mcreatormobile.workspace.elements.ElementStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TexturesTest {
    private val red = Colors.argb(255, 0, 0)
    private val blue = Colors.argb(0, 0, 255)

    @Test fun pngRoundTripKeepsEveryPixelIncludingAlpha() {
        for ((w, h) in listOf(16 to 16, 32 to 32, 64 to 32, 5 to 3)) {
            val px = IntArray(w * h) { (it * 2654435761L).toInt() }
            val r = Raster(w, h, px)
            assertEquals(r, PngCodec.decode(PngCodec.encode(r)))
        }
        assertNull(PngCodec.decode(byteArrayOf(1, 2, 3)))
    }

    @Test fun decodesPngsWrittenByTheJdkWithEveryFilterAndColourType() {
        val img = java.awt.image.BufferedImage(20, 9, java.awt.image.BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until 9) for (x in 0 until 20) img.setRGB(x, y, (0xff shl 24) or ((x * 12) shl 16) or ((y * 28) shl 8) or (x * y))
        val out = java.io.ByteArrayOutputStream(); javax.imageio.ImageIO.write(img, "png", out)
        val r = PngCodec.decode(out.toByteArray())!!
        for (y in 0 until 9) for (x in 0 until 20) assertEquals(img.getRGB(x, y), r[x, y])
        val rgb = java.awt.image.BufferedImage(7, 7, java.awt.image.BufferedImage.TYPE_INT_RGB)
        for (y in 0 until 7) for (x in 0 until 7) rgb.setRGB(x, y, (x * 30 shl 16) or (y * 30 shl 8) or 99)
        val o2 = java.io.ByteArrayOutputStream(); javax.imageio.ImageIO.write(rgb, "png", o2)
        val r2 = PngCodec.decode(o2.toByteArray())!!
        for (y in 0 until 7) for (x in 0 until 7) assertEquals(rgb.getRGB(x, y), r2[x, y])
        val gray = java.awt.image.BufferedImage(6, 6, java.awt.image.BufferedImage.TYPE_BYTE_GRAY)
        val o3 = java.io.ByteArrayOutputStream(); javax.imageio.ImageIO.write(gray, "png", o3)
        assertNotNull(PngCodec.decode(o3.toByteArray()))
    }

    @Test fun drawingToolsAndUndo() {
        val c = PixelCanvas(16)
        c.beginEdit(); c.line(0, 0, 15, 15, red)
        assertEquals(red, c.get(7, 7)); assertEquals(0, c.get(0, 15))
        c.beginEdit(); c.fill(0, 15, blue)
        assertEquals(blue, c.get(1, 14)); assertEquals(red, c.get(7, 7))
        c.undo(); assertEquals(0, c.get(1, 14)); c.redo(); assertEquals(blue, c.get(1, 14))
        c.beginEdit(); c.set(2, 3, red, mx = true, my = true)
        assertTrue(listOf(2 to 3, 13 to 3, 2 to 12, 13 to 12).all { (x, y) -> c.get(x, y) == red })
        c.beginEdit(); c.rect(10, 2, 12, 4, blue, filled = false)
        assertEquals(0, c.get(11, 3)); assertEquals(blue, c.get(10, 3))
        c.replaceColor(blue, red); assertEquals(red, c.get(10, 3))
    }

    @Test fun transformsResizeAndPalette() {
        val c = PixelCanvas(4); c.set(0, 0, red)
        c.flipHorizontal(); assertEquals(red, c.get(3, 0))
        c.flipVertical(); assertEquals(red, c.get(3, 3))
        c.rotateRight(); assertEquals(red, c.get(0, 3))
        c.shift(1, 0); assertEquals(red, c.get(1, 3))
        c.shift(-1, 0)
        c.resize(8); assertEquals(8, c.width); assertEquals(red, c.get(1, 6)); assertEquals(red, c.get(0, 7))
        assertEquals(listOf(red), c.usedColors())
        assertEquals(Colors.argb(0x12, 0x34, 0x56), Colors.parse("#123456")); assertNull(Colors.parse("zz")); assertEquals("#123456", Colors.hex(Colors.parse("123456")!!))
        assertEquals(36, Colors.PALETTE.size)
    }

    @Test fun storeSavesLoadsAndSlotsFollowElementType() {
        val dir = java.nio.file.Files.createTempDirectory("tex").toFile()
        val store = TextureStore(dir)
        val r = Raster.blank(32, 32, blue)
        store.save("ruby", r); assertTrue(store.has("ruby")); assertEquals(r, store.load("ruby")); assertEquals(listOf("ruby"), store.keys())
        store.delete("ruby"); assertTrue(!store.has("ruby"))
        val es = ElementStore(dir)
        val armor = es.blank("ruby_armor", ElementTypes.find("armor")!!)
        assertEquals(listOf("ruby_armor_helmet", "ruby_armor_chestplate", "ruby_armor_leggings_item", "ruby_armor_boots", "ruby_armor", "ruby_armor_leggings"), TextureSlots.forElement(armor).map { it.key })
        assertEquals(64, TextureSlots.forElement(es.blank("golem", ElementTypes.find("mob")!!)).first().width)
        assertEquals(1, TextureSlots.forElement(es.blank("gem", ElementTypes.find("item")!!)).size)
    }
}
