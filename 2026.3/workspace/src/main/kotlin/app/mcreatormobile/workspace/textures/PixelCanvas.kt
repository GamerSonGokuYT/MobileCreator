package app.mcreatormobile.workspace.textures

import java.util.ArrayDeque

/**
 * The drawing model behind the texture editor: a mutable ARGB grid with pen, eraser, line, rectangle, flood fill,
 * mirror drawing, colour replace, flips, shifts and undo/redo. No Android classes, so it is unit-tested on the JVM.
 */
class PixelCanvas(width: Int, height: Int = width) {
    var width = width; private set
    var height = height; private set
    private var pixels = IntArray(width * height)
    private val undo = ArrayDeque<Raster>()
    private val redo = ArrayDeque<Raster>()

    init { require(width in 1..Raster.MAX && height in 1..Raster.MAX) }

    fun get(x: Int, y: Int): Int = if (inside(x, y)) pixels[y * width + x] else 0
    fun inside(x: Int, y: Int) = x in 0 until width && y in 0 until height
    fun snapshot() = Raster(width, height, pixels.copyOf())

    /** Call once before a gesture (a stroke, a fill...) so it can be undone as a single step. */
    fun beginEdit() {
        undo.addLast(snapshot()); if (undo.size > MAX_UNDO) undo.removeFirst(); redo.clear()
    }

    val canUndo get() = undo.isNotEmpty()
    val canRedo get() = redo.isNotEmpty()
    fun undo() { if (undo.isEmpty()) return; redo.addLast(snapshot()); load(undo.removeLast()) }
    fun redo() { if (redo.isEmpty()) return; undo.addLast(snapshot()); load(redo.removeLast()) }
    private fun load(r: Raster) { width = r.width; height = r.height; pixels = r.pixels.copyOf() }

    fun loadRaster(r: Raster, recordUndo: Boolean = true) { if (recordUndo) beginEdit(); load(r) }

    /** Every cell a mirrored stamp at (x, y) touches. */
    fun mirrored(x: Int, y: Int, mx: Boolean, my: Boolean): List<Pair<Int, Int>> {
        val out = LinkedHashSet<Pair<Int, Int>>()
        out += x to y
        if (mx) out += (width - 1 - x) to y
        if (my) out += x to (height - 1 - y)
        if (mx && my) out += (width - 1 - x) to (height - 1 - y)
        return out.toList()
    }

    fun set(x: Int, y: Int, argb: Int, mx: Boolean = false, my: Boolean = false) {
        for ((px, py) in mirrored(x, y, mx, my)) if (inside(px, py)) pixels[py * width + px] = argb
    }

    fun erase(x: Int, y: Int, mx: Boolean = false, my: Boolean = false) = set(x, y, 0, mx, my)

    fun line(x0: Int, y0: Int, x1: Int, y1: Int, argb: Int, mx: Boolean = false, my: Boolean = false) {
        var x = x0; var y = y0
        val dx = Math.abs(x1 - x0); val dy = -Math.abs(y1 - y0)
        val sx = if (x0 < x1) 1 else -1; val sy = if (y0 < y1) 1 else -1
        var err = dx + dy
        while (true) {
            set(x, y, argb, mx, my)
            if (x == x1 && y == y1) break
            val e2 = 2 * err
            if (e2 >= dy) { err += dy; x += sx }
            if (e2 <= dx) { err += dx; y += sy }
        }
    }

    fun rect(x0: Int, y0: Int, x1: Int, y1: Int, argb: Int, filled: Boolean, mx: Boolean = false, my: Boolean = false) {
        val l = minOf(x0, x1); val r = maxOf(x0, x1); val t = minOf(y0, y1); val b = maxOf(y0, y1)
        for (y in t..b) for (x in l..r) if (filled || x == l || x == r || y == t || y == b) set(x, y, argb, mx, my)
    }

    /** 4-neighbour flood fill of the region sharing the colour at (x, y). */
    fun fill(x: Int, y: Int, argb: Int) {
        if (!inside(x, y)) return
        val target = pixels[y * width + x]
        if (target == argb) return
        val stack = ArrayDeque<Int>(); stack.add(y * width + x)
        while (stack.isNotEmpty()) {
            val i = stack.removeLast()
            if (pixels[i] != target) continue
            pixels[i] = argb
            val cx = i % width; val cy = i / width
            if (cx > 0) stack.add(i - 1); if (cx < width - 1) stack.add(i + 1)
            if (cy > 0) stack.add(i - width); if (cy < height - 1) stack.add(i + width)
        }
    }

    fun replaceColor(from: Int, to: Int) { for (i in pixels.indices) if (pixels[i] == from) pixels[i] = to }
    fun clear(argb: Int = 0) = pixels.fill(argb)

    fun flipHorizontal() { for (y in 0 until height) for (x in 0 until width / 2) swap(y * width + x, y * width + width - 1 - x) }
    fun flipVertical() { for (y in 0 until height / 2) for (x in 0 until width) swap(y * width + x, (height - 1 - y) * width + x) }
    private fun swap(a: Int, b: Int) { val t = pixels[a]; pixels[a] = pixels[b]; pixels[b] = t }

    /** Moves the picture by (dx, dy), wrapping around the edges (handy for tiling textures). */
    fun shift(dx: Int, dy: Int) {
        val out = IntArray(pixels.size)
        for (y in 0 until height) for (x in 0 until width) out[Math.floorMod(y + dy, height) * width + Math.floorMod(x + dx, width)] = pixels[y * width + x]
        pixels = out
    }

    /** Rotates the square canvas a quarter turn clockwise. */
    fun rotateRight() {
        require(width == height) { "Only square canvases can be rotated" }
        val out = IntArray(pixels.size)
        for (y in 0 until height) for (x in 0 until width) out[x * width + (height - 1 - y)] = pixels[y * width + x]
        pixels = out
    }

    /** Nearest-neighbour resize (keeps pixel art crisp). */
    fun resize(newW: Int, newH: Int = newW) {
        require(newW in 1..Raster.MAX && newH in 1..Raster.MAX)
        val out = IntArray(newW * newH)
        for (y in 0 until newH) for (x in 0 until newW) out[y * newW + x] = pixels[(y * height / newH) * width + (x * width / newW)]
        width = newW; height = newH; pixels = out
    }

    /** The colour under (x, y), or null outside the picture (eyedropper). */
    fun pick(x: Int, y: Int): Int? = if (inside(x, y)) pixels[y * width + x] else null

    /** Ellipse (or circle) inside the box (x0,y0)-(x1,y1), outline or filled. */
    fun ellipse(x0: Int, y0: Int, x1: Int, y1: Int, argb: Int, filled: Boolean, mx: Boolean = false, my: Boolean = false) {
        val l = minOf(x0, x1); val r = maxOf(x0, x1); val t = minOf(y0, y1); val b = maxOf(y0, y1)
        val cx = (l + r) / 2.0; val cy = (t + b) / 2.0
        val rx = (r - l) / 2.0 + 0.5; val ry = (b - t) / 2.0 + 0.5
        fun inEllipse(x: Int, y: Int): Boolean { val dx = (x - cx) / rx; val dy = (y - cy) / ry; return dx * dx + dy * dy <= 1.0 }
        for (y in t..b) for (x in l..r) {
            if (!inEllipse(x, y)) continue
            if (filled || !(inEllipse(x - 1, y) && inEllipse(x + 1, y) && inEllipse(x, y - 1) && inEllipse(x, y + 1))) set(x, y, argb, mx, my)
        }
    }

    /** Draws a 1-pixel outline of [argb] around every opaque shape (on transparent pixels that touch it). */
    fun outline(argb: Int) {
        val src = pixels.copyOf()
        for (y in 0 until height) for (x in 0 until width) {
            if (src[y * width + x] ushr 24 != 0) continue
            val near = (x > 0 && src[y * width + x - 1] ushr 24 != 0) || (x < width - 1 && src[y * width + x + 1] ushr 24 != 0) ||
                (y > 0 && src[(y - 1) * width + x] ushr 24 != 0) || (y < height - 1 && src[(y + 1) * width + x] ushr 24 != 0)
            if (near) pixels[y * width + x] = argb
        }
    }

    /** Brightens (positive) or darkens (negative) every visible pixel by [percent]. */
    fun adjustBrightness(percent: Int) {
        val f = percent.coerceIn(-100, 100) / 100.0
        for (i in pixels.indices) {
            val p = pixels[i]; if (p ushr 24 == 0) continue
            fun ch(v: Int) = if (f >= 0) (v + (255 - v) * f).toInt() else (v * (1 + f)).toInt()
            pixels[i] = Colors.argb(ch(p shr 16 and 0xff), ch(p shr 8 and 0xff), ch(p and 0xff), p ushr 24)
        }
    }

    /** Turns the hue of every visible pixel by [degrees] (red + 120 = green), keeping lightness and saturation. */
    fun shiftHue(degrees: Float) {
        for (i in pixels.indices) {
            val p = pixels[i]; if (p ushr 24 == 0) continue
            val hsl = Colors.toHsl(p); pixels[i] = Colors.fromHsl(((hsl[0] + degrees) % 360f + 360f) % 360f, hsl[1], hsl[2], p ushr 24)
        }
    }

    /** More ([percent] > 0) or less colour in every visible pixel. */
    fun adjustSaturation(percent: Int) {
        val f = percent.coerceIn(-100, 100) / 100f
        for (i in pixels.indices) {
            val p = pixels[i]; if (p ushr 24 == 0) continue
            val hsl = Colors.toHsl(p)
            if (hsl[1] == 0f) continue // grey has no hue to strengthen
            val s = if (f >= 0) hsl[1] + (1f - hsl[1]) * f else hsl[1] * (1f + f)
            pixels[i] = Colors.fromHsl(hsl[0], s, hsl[2], p ushr 24)
        }
    }

    /** Recolours the picture to [target]'s hue (and saturation), keeping each pixel's light and dark shading. */
    fun tint(target: Int) {
        val t = Colors.toHsl(target)
        for (i in pixels.indices) {
            val p = pixels[i]; if (p ushr 24 == 0) continue
            val hsl = Colors.toHsl(p)
            // grey pixels stay grey-ish: they take the tint in proportion to the target's saturation
            pixels[i] = Colors.fromHsl(t[0], t[1], hsl[2], p ushr 24)
        }
    }

    /** Adds deterministic grain of up to ±[amount] per channel (stone, dirt and ore textures look better with it). */
    fun noise(amount: Int, seed: Long = 1L) {
        val rnd = java.util.Random(seed); val a = amount.coerceIn(0, 128)
        for (i in pixels.indices) {
            val p = pixels[i]; if (p ushr 24 == 0) continue
            val d = rnd.nextInt(2 * a + 1) - a
            pixels[i] = Colors.argb((p shr 16 and 0xff) + d, (p shr 8 and 0xff) + d, (p and 0xff) + d, p ushr 24)
        }
    }

    /** Copies a rectangle out of the picture. */
    fun copyRect(x: Int, y: Int, w: Int, h: Int): Raster {
        val out = IntArray(w * h)
        for (j in 0 until h) for (i in 0 until w) out[j * w + i] = get(x + i, y + j)
        return Raster(w, h, out)
    }

    /** Pastes [r] with its top-left corner at (x, y); transparent pixels of [r] leave the picture as it is. */
    fun paste(r: Raster, x: Int, y: Int) {
        for (j in 0 until r.height) for (i in 0 until r.width) { val v = r.pixels[j * r.width + i]; if (v ushr 24 != 0 && inside(x + i, y + j)) pixels[(y + j) * width + x + i] = v }
    }

    /** The distinct colours in use, most frequent first (for the "used colours" palette). */
    fun usedColors(limit: Int = 24): List<Int> =
        pixels.filter { it ushr 24 != 0 }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(limit).map { it.key }

    companion object { const val MAX_UNDO = 60 }
}

/** Colour helpers shared by the editor and the tests. */
object Colors {
    fun argb(r: Int, g: Int, b: Int, a: Int = 255) = (a.coerceIn(0, 255) shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
    /** Parses `#RRGGBB` or `#AARRGGBB` (the leading # is optional); null when invalid. */
    fun parse(text: String): Int? {
        val t = text.trim().removePrefix("#")
        return when (t.length) {
            6 -> t.toLongOrNull(16)?.let { (0xff000000L or it).toInt() }
            8 -> t.toLongOrNull(16)?.toInt()
            else -> null
        }
    }
    /** [hue 0..360, saturation 0..1, lightness 0..1] */
    fun toHsl(argb: Int): FloatArray {
        val r = (argb shr 16 and 0xff) / 255f; val g = (argb shr 8 and 0xff) / 255f; val b = (argb and 0xff) / 255f
        val mx = maxOf(r, g, b); val mn = minOf(r, g, b); val l = (mx + mn) / 2f; val d = mx - mn
        if (d == 0f) return floatArrayOf(0f, 0f, l)
        val s = d / (1f - Math.abs(2f * l - 1f))
        val h = when (mx) { r -> ((g - b) / d) % 6f; g -> (b - r) / d + 2f; else -> (r - g) / d + 4f } * 60f
        return floatArrayOf((h + 360f) % 360f, s.coerceIn(0f, 1f), l)
    }

    fun fromHsl(h: Float, s: Float, l: Float, a: Int = 255): Int {
        val c = (1f - Math.abs(2f * l - 1f)) * s.coerceIn(0f, 1f)
        val hp = ((h % 360f) + 360f) % 360f / 60f
        val x = c * (1f - Math.abs(hp % 2f - 1f))
        val (r1, g1, b1) = when (hp.toInt()) { 0 -> Triple(c, x, 0f); 1 -> Triple(x, c, 0f); 2 -> Triple(0f, c, x); 3 -> Triple(0f, x, c); 4 -> Triple(x, 0f, c); else -> Triple(c, 0f, x) }
        val m = l - c / 2f
        fun ch(v: Float) = Math.round((v + m) * 255f)
        return argb(ch(r1), ch(g1), ch(b1), a)
    }

    fun hex(argb: Int) = "#%02X%02X%02X".format(argb shr 16 and 0xff, argb shr 8 and 0xff, argb and 0xff)

    /** A pixel-art friendly starter palette (the Minecraft-ish earth, stone, ore and wood tones plus greys). */
    val PALETTE: IntArray = longArrayOf(
        0xFF000000L, 0xFF3B3B3BL, 0xFF6E6E6EL, 0xFF9E9E9EL, 0xFFD0D0D0L, 0xFFFFFFFFL,
        0xFF5A3A1FL, 0xFF7B5230L, 0xFFA3763EL, 0xFFC99A5BL, 0xFFE8C98AL, 0xFF8B5A2BL,
        0xFF2E5E1FL, 0xFF3F7F2AL, 0xFF5BA83AL, 0xFF8BD05CL, 0xFF1F4F4FL, 0xFF2D7F7FL,
        0xFF1C2E6BL, 0xFF2F55C7L, 0xFF58A6F2L, 0xFF9AD7FFL, 0xFF4A1F6BL, 0xFF8B4FC9L,
        0xFF7A1212L, 0xFFC42B2BL, 0xFFEB6B3CL, 0xFFF2A33AL, 0xFFF5D838L, 0xFFFFF3A0L,
        0xFFD94F9AL, 0xFFF59BC8L, 0xFF22E3C4L, 0xFF9DF2E3L, 0xFF2B2B33L, 0xFF4B4B55L,
    ).map { it.toInt() }.toIntArray()
}
