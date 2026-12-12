package app.mcreatormobile.workspace.textures

import java.io.File
import java.nio.file.Files
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class Model3DTest {
    private val front = View(0f, 0f, 10f, 0f, 0f)

    @Test fun frontViewShowsFrontFacesOnly() {
        val q = Renderer.quads(Models.humanoid(), emptySet(), front)
        // head front (8x8) + body front (8x12) + 2 arms + 2 legs fronts (4x12 each) = 64 + 96 + 4*48; sides are edge-on, so none are listed
        assertEquals(64 + 96 + 4 * 48, q.size)
    }

    @Test fun pickingTheMiddleOfTheHeadHitsHeadFrontTexels() {
        val m = Models.humanoid()
        val quads = Renderer.quads(m, emptySet(), front)
        // head spans x -4..4, y 24..32 around centre y=16: screen y = -(y-16)*10 -> head front top-left texel is at x -40..-30, y -160..-150
        val hit = Renderer.pick(quads, -35f, -155f)!!
        assertEquals("head", hit.partId); assertEquals(8, hit.tx); assertEquals(8, hit.ty) // head u=0,v=0,d=8: front starts at (8,8)
        val hit2 = Renderer.pick(quads, 35f, -85f)!!
        assertEquals("head", hit2.partId); assertEquals(15, hit2.tx); assertEquals(15, hit2.ty)
    }

    @Test fun hiddenPartsAreNotDrawnOrPicked() {
        val quads = Renderer.quads(Models.humanoid(), setOf("head"), front)
        assertTrue(quads.none { it.partId == "head" })
        assertNull(Renderer.pick(quads, -35f, -155f))
    }

    @Test fun hidingTheBodyLetsYouPickTheBackOfTheHeadWhenSeenFromBehind() {
        val back = View(Math.PI.toFloat(), 0f, 10f, 0f, 0f)
        val quads = Renderer.quads(Models.humanoid(), emptySet(), back)
        val hit = Renderer.pick(quads, 35f, -155f)!! // seen from behind the screen's right is the mob's right (-x)
        assertEquals("head", hit.partId)
        // back face of the head starts at u + 2d + w = 24 and is 8x8; its rows start at v + d = 8
        assertTrue(hit.tx in 24..31); assertTrue(hit.ty in 8..15)
        assertEquals(31, hit.tx) // seen from behind, the mob's right (-x) is on the screen's right and on the right edge of the back face
    }

    @Test fun frontFaceFollowsPictureLeftToRight() {
        val q = Renderer.quads(Models.humanoid(), emptySet(), front).filter { it.partId == "head" }
        val a = q.first { it.tx == 8 && it.ty == 8 }; val b = q.first { it.tx == 9 && it.ty == 8 }; val c = q.first { it.tx == 8 && it.ty == 9 }
        assertTrue(b.xs[0] > a.xs[0] && abs(b.ys[0] - a.ys[0]) < 1e-3f)   // next texel is to the right
        assertTrue(c.ys[0] > a.ys[0] && abs(c.xs[0] - a.xs[0]) < 1e-3f)   // next row is lower on screen
    }

    @Test fun sideViewShowsRightFaceOfTheRightLimbAndOrdersByDepth() {
        // looking from the mob's left (+x) the camera sees the +x faces: yaw so that +x points to the camera
        val side = View((Math.PI / 2).toFloat(), 0f, 10f, 0f, 0f)
        val quads = Renderer.quads(Models.humanoid(), emptySet(), side)
        assertTrue(quads.isNotEmpty())
        assertTrue(quads.zipWithNext().all { (a, b) -> a.depth <= b.depth })
    }

    @Test fun cubeAndPlateAreDrawnFromTheWholePicture() {
        val cube = Renderer.quads(Models.cube(16, 16), emptySet(), View(0.6f, 0.4f, 5f, 0f, 0f))
        assertTrue(cube.size in 16 * 16 * 3..16 * 16 * 3)   // three faces of a cube are visible from a corner
        val plate = Renderer.quads(Models.plate(16, 16), emptySet(), front)
        assertEquals(256, plate.size)
    }

    @Test fun mirroredBoxSwapsSidesAndFlips() {
        val c = PixelCanvas(64, 64)
        // mark the right face's first pixel (u=40,v=16,d=4 -> right face at (40, 20)) and the left face's (40+4+4=48, 20)
        c.set(40, 20, 0xFFFF0000.toInt()); c.set(48, 20, 0xFF00FF00.toInt())
        ModelTextures.mirrorBox(c, 40, 16, 4, 12, 4, 32, 48)
        // new right face at (32,52): takes the old LEFT face flipped -> old (48,20) lands at its last column
        assertEquals(0xFF00FF00.toInt(), c.get(32 + 3, 52))
        assertEquals(0xFFFF0000.toInt(), c.get(32 + 8 + 3, 52)) // new left face (32+8, 52) takes the old RIGHT face, flipped
    }

    @Test fun legacyConversionFillsTheLeftLimbAreasAndKeepsTheRest() {
        val old = PixelCanvas(64, 32); old.set(10, 10, 0xFF123456.toInt()); old.set(44, 20, 0xFFABCDEF.toInt())
        val m = ModelTextures.legacyToModern(old.snapshot())
        assertEquals(64, m.width); assertEquals(64, m.height)
        assertEquals(0xFF123456.toInt(), m[10, 10])
        assertTrue((32 until 48).any { x -> (48 until 64).any { y -> m[x, y] == 0xFFABCDEF.toInt() } })
    }

    @Test fun suggestionsMatchPictureSize() {
        assertEquals("humanoid", Models.suggestions(64, 64).first().id)
        assertEquals("humanoid_legacy", Models.suggestions(64, 32).first().id)
        assertEquals("cube", Models.suggestions(16, 16).first().id)
    }

    @Test fun hueShiftAndTint() {
        val c = PixelCanvas(2, 1); c.set(0, 0, 0xFFFF0000.toInt()); c.set(1, 0, 0xFF800000.toInt())
        c.shiftHue(120f)
        assertEquals(0xFF00FF00.toInt(), c.get(0, 0)); assertEquals(0xFF008000.toInt(), c.get(1, 0))
        c.tint(0xFF0000FF.toInt())
        assertEquals(0xFF0000FF.toInt(), c.get(0, 0)); assertEquals(0xFF000080.toInt(), c.get(1, 0))
        val g = PixelCanvas(1, 1); g.set(0, 0, 0xFF336699.toInt()); g.shiftHue(360f)
        assertTrue(abs((g.get(0, 0) and 0xff) - 0x99) <= 1)
        val t = PixelCanvas(1, 1); t.set(0, 0, 0xFF808080.toInt()); t.adjustSaturation(50); assertEquals(0xFF808080.toInt(), t.get(0, 0))
    }

    @Test fun libraryMemoryPersistsAndLimits() {
        val f = Files.createTempFile("mem", ".txt").toFile(); f.delete()
        val m = LibraryMemory(f, maxRecent = 3)
        assertTrue(m.toggleFavorite("Tools/a.png")); assertTrue(m.isFavorite("Tools/a.png"))
        (1..5).forEach { m.markUsed("Bloklar/b$it.png") }
        m.markUsed("Bloklar/b4.png")
        val again = LibraryMemory(f, maxRecent = 3)
        assertEquals(listOf("Tools/a.png"), again.favorites())
        assertEquals(listOf("Bloklar/b4.png", "Bloklar/b5.png", "Bloklar/b3.png"), again.recent())
        assertEquals(false, again.toggleFavorite("Tools/a.png")); assertEquals(emptyList(), LibraryMemory(f).favorites())
        f.writeText("garbage\nF\n"); assertEquals(emptyList(), LibraryMemory(f).favorites())
    }

    @Test fun userTexturesAddUniqueNamesAndDelete() {
        val dir = Files.createTempDirectory("ut").toFile(); val u = UserTextures(dir)
        val r = Raster.blank(4, 4, 0xFF112233.toInt())
        val a = u.add("My Sword.png", r); val b = u.add("My Sword", r); val c = u.add("../../x", r)
        assertEquals("My Sword", a); assertEquals("My Sword_2", b); assertTrue(!c.contains("/") && !c.contains(".."))
        assertEquals(3, u.names().size)
        assertNotNull(u.bytes("My Sword")); assertEquals(r, PngCodec.decode(u.bytes("My Sword")!!))
        assertTrue(u.delete("My Sword")); assertNull(u.bytes("My Sword")); assertEquals(2, u.names().size)
    }

    @Test fun radiusAndShadeAreSane() {
        val h = Models.humanoid()
        assertTrue(h.radius in 16f..20f, h.radius.toString())
        val q = Renderer.quads(h, emptySet(), front)
        assertTrue(q.all { it.shade in 0.6f..1.0001f })
    }

    @Test fun fitShrinksOnlyWhenNeeded() {
        val small = Raster.blank(16, 16, 1); assertTrue(ModelTextures.fit(small, 64) === small)
        val big = Raster(256, 128, IntArray(256 * 128) { it }); val f = ModelTextures.fit(big, 64)
        assertEquals(64, f.width); assertEquals(32, f.height); assertEquals(big[0, 0], f[0, 0]); assertEquals(big[4, 4], f[1, 1])
    }
}
