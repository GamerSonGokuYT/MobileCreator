package app.mcreatormobile.workspace.textures

import kotlin.math.cos
import kotlin.math.sin

data class V3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: V3) = V3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: V3) = V3(x - o.x, y - o.y, z - o.z)
    operator fun times(k: Float) = V3(x * k, y * k, z * k)
}

private fun cross(a: V3, b: V3) = V3(a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x)

/**
 * One rectangle of a model. [s] and [t] are the whole edges (along the picture's x and y); the face is a grid of
 * [cols] x [rows] texels, texel (i, j) reads picture pixel (srcX + i, srcY + j), or (srcX + cols-1-i, ...) when [flipS].
 * y is up, the mob looks towards +z, the picture's right is the mob's +x when seen from the front.
 */
class Face(val origin: V3, val s: V3, val t: V3, val cols: Int, val rows: Int, val srcX: Int, val srcY: Int, val flipS: Boolean = false) {
    /** Outward normal (not normalised). */
    val normal: V3 = cross(t, s)
}

class Part(val id: String, val labelKey: String, val faces: List<Face>)

/** A set of [parts] drawn from one picture of [texW] x [texH] pixels, centred on [center]. */
class Model3D(val id: String, val labelKey: String, val texW: Int, val texH: Int, val parts: List<Part>, val center: V3) {
    /** Distance from [center] to the farthest corner: how much room the model needs on screen. */
    val radius: Float = parts.flatMap { it.faces }.maxOf { f ->
        listOf(f.origin, f.origin + f.s, f.origin + f.t, f.origin + f.s + f.t).maxOf { p ->
            val d = p - center; kotlin.math.sqrt(d.x * d.x + d.y * d.y + d.z * d.z)
        }
    }
}

private class Geo(val o: V3, val s: V3, val t: V3)

private fun geo(x0: Float, y0: Float, z0: Float, w: Float, h: Float, d: Float): Map<String, Geo> {
    val x1 = x0 + w; val y1 = y0 + h; val z1 = z0 + d
    return mapOf(
        "front" to Geo(V3(x0, y1, z1), V3(w, 0f, 0f), V3(0f, -h, 0f)),
        "back" to Geo(V3(x1, y1, z0), V3(-w, 0f, 0f), V3(0f, -h, 0f)),
        "right" to Geo(V3(x0, y1, z0), V3(0f, 0f, d), V3(0f, -h, 0f)),
        "left" to Geo(V3(x1, y1, z1), V3(0f, 0f, -d), V3(0f, -h, 0f)),
        "top" to Geo(V3(x0, y1, z0), V3(w, 0f, 0f), V3(0f, 0f, d)),
        "bottom" to Geo(V3(x0, y0, z1), V3(w, 0f, 0f), V3(0f, 0f, -d)),
    )
}

object Models {
    /**
     * A Minecraft-style cuboid of w x h x d texels whose six faces sit in the usual "cross" layout starting at (u, v):
     * top and bottom above, then right, front, left, back in a row. [mirror] is the old trick for left limbs: the
     * layout of the right limb is reused flipped.
     */
    fun box(x: Int, y: Int, z: Int, w: Int, h: Int, d: Int, u: Int, v: Int, mirror: Boolean = false): List<Face> {
        val g = geo(x.toFloat(), y.toFloat(), z.toFloat(), w.toFloat(), h.toFloat(), d.toFloat())
        val rightX = if (mirror) u + d + w else u
        val leftX = if (mirror) u else u + d + w
        fun f(name: String, cols: Int, rows: Int, sx: Int, sy: Int) = g.getValue(name).let { Face(it.o, it.s, it.t, cols, rows, sx, sy, mirror) }
        return listOf(
            f("front", w, h, u + d, v + d), f("back", w, h, u + d + w + d, v + d),
            f("right", d, h, rightX, v + d), f("left", d, h, leftX, v + d),
            f("top", w, d, u + d, v), f("bottom", w, d, u + d + w, v),
        )
    }

    private fun part(id: String, label: String, faces: List<Face>) = Part(id, label, faces)

    /** Zombie / skeleton / player-like body. 64x64 uses separate left-limb areas; 64x32 reuses the right limbs mirrored. */
    fun humanoid(modern: Boolean = true) = Model3D(
        if (modern) "humanoid" else "humanoid_legacy", "mdl_humanoid", 64, if (modern) 64 else 32,
        listOf(
            part("head", "part_head", box(-4, 24, -4, 8, 8, 8, 0, 0)),
            part("body", "part_body", box(-4, 12, -2, 8, 12, 4, 16, 16)),
            part("right_arm", "part_right_arm", box(-8, 12, -2, 4, 12, 4, 40, 16)),
            part("left_arm", "part_left_arm", if (modern) box(4, 12, -2, 4, 12, 4, 32, 48) else box(4, 12, -2, 4, 12, 4, 40, 16, mirror = true)),
            part("right_leg", "part_right_leg", box(-4, 0, -2, 4, 12, 4, 0, 16)),
            part("left_leg", "part_left_leg", if (modern) box(0, 0, -2, 4, 12, 4, 16, 48) else box(0, 0, -2, 4, 12, 4, 0, 16, mirror = true)),
        ),
        V3(0f, 16f, 0f),
    )

    fun creeper() = Model3D(
        "creeper", "mdl_creeper", 64, 32,
        listOf(
            part("head", "part_head", box(-4, 18, -4, 8, 8, 8, 0, 0)),
            part("body", "part_body", box(-4, 6, -2, 8, 12, 4, 16, 16)),
            part("leg_front_right", "part_leg_fr", box(-4, 0, 2, 4, 6, 4, 0, 16)),
            part("leg_front_left", "part_leg_fl", box(0, 0, 2, 4, 6, 4, 0, 16)),
            part("leg_back_right", "part_leg_br", box(-4, 0, -6, 4, 6, 4, 0, 16)),
            part("leg_back_left", "part_leg_bl", box(0, 0, -6, 4, 6, 4, 0, 16)),
        ),
        V3(0f, 13f, 0f),
    )

    /** A block: the whole picture on every side of a 16-unit cube. */
    fun cube(w: Int, h: Int): Model3D {
        val g = geo(-8f, -8f, -8f, 16f, 16f, 16f)
        val faces = g.values.map { Face(it.o, it.s, it.t, w, h, 0, 0) }
        return Model3D("cube", "mdl_cube", w, h, listOf(Part("cube", "mdl_cube", faces)), V3(0f, 0f, 0f))
    }

    /** A hand-held item: a flat 16 x 16 plate, one unit thick; the edge shows the picture's border pixels. */
    fun plate(w: Int, h: Int): Model3D {
        val g = geo(-8f, -8f, -0.5f, 16f, 16f, 1f)
        fun f(n: String, cols: Int, rows: Int, sx: Int, sy: Int) = g.getValue(n).let { Face(it.o, it.s, it.t, cols, rows, sx, sy) }
        val faces = listOf(
            f("front", w, h, 0, 0), f("back", w, h, 0, 0),
            f("right", 1, h, 0, 0), f("left", 1, h, w - 1, 0),
            f("top", w, 1, 0, 0), f("bottom", w, 1, 0, h - 1),
        )
        return Model3D("plate", "mdl_plate", w, h, listOf(Part("plate", "mdl_plate", faces)), V3(0f, 0f, 0f))
    }

    /** All models that can show a picture of this size; the first is the best guess. */
    fun suggestions(w: Int, h: Int): List<Model3D> = when {
        w == 64 && h == 64 -> listOf(humanoid(true), cube(w, h), plate(w, h))
        w == 64 && h == 32 -> listOf(humanoid(false), creeper(), cube(w, h), plate(w, h))
        else -> listOf(cube(w, h), plate(w, h))
    }
}

/** How the model is seen: turned by [yaw] around the vertical axis, tipped by [pitch], drawn [scale] pixels per unit around (cx, cy). */
data class View(val yaw: Float, val pitch: Float, val scale: Float, val cx: Float, val cy: Float)

/** One screen quadrilateral = one texel of one face of one part. */
/** [shade] (0.6..1) darkens faces turned away from the light, so the shape reads as 3D. */
class Quad(val partId: String, val tx: Int, val ty: Int, val xs: FloatArray, val ys: FloatArray, val depth: Float, val shade: Float = 1f)

object Renderer {
    private fun rot(p: V3, v: View): V3 {
        val cy = cos(v.yaw); val sy = sin(v.yaw); val cp = cos(v.pitch); val sp = sin(v.pitch)
        val x1 = p.x * cy + p.z * sy; val z1 = -p.x * sy + p.z * cy
        val y2 = p.y * cp - z1 * sp; val z2 = p.y * sp + z1 * cp
        return V3(x1, y2, z2)
    }

    /** The visible texels, far ones first (so drawing in order is correct). Parts in [hidden] are left out entirely. */
    fun quads(model: Model3D, hidden: Set<String>, view: View): List<Quad> {
        val out = ArrayList<Quad>()
        for (part in model.parts) {
            if (part.id in hidden) continue
            for (f in part.faces) {
                val rn = rot(f.normal, view)
                if (rn.z <= 0f) continue
                val len = kotlin.math.sqrt(rn.x * rn.x + rn.y * rn.y + rn.z * rn.z)
                val shade = 0.6f + 0.4f * ((0.7f * rn.z + 0.3f * rn.y) / len).coerceIn(0f, 1f)
                val du = f.s * (1f / f.cols); val dv = f.t * (1f / f.rows)
                for (j in 0 until f.rows) for (i in 0 until f.cols) {
                    val p0 = f.origin + du * i.toFloat() + dv * j.toFloat() - model.center
                    val a = rot(p0, view); val b = rot(p0 + du, view); val c = rot(p0 + du + dv, view); val d = rot(p0 + dv, view)
                    val xs = floatArrayOf(view.cx + a.x * view.scale, view.cx + b.x * view.scale, view.cx + c.x * view.scale, view.cx + d.x * view.scale)
                    val ys = floatArrayOf(view.cy - a.y * view.scale, view.cy - b.y * view.scale, view.cy - c.y * view.scale, view.cy - d.y * view.scale)
                    val sx = if (f.flipS) f.srcX + f.cols - 1 - i else f.srcX + i
                    out.add(Quad(part.id, sx, f.srcY + j, xs, ys, (a.z + b.z + c.z + d.z) / 4f, shade))
                }
            }
        }
        out.sortBy { it.depth }
        return out
    }

    /** The nearest quad under the point, or null. */
    fun pick(quads: List<Quad>, px: Float, py: Float): Quad? {
        for (k in quads.indices.reversed()) if (contains(quads[k], px, py)) return quads[k]
        return null
    }

    private fun contains(q: Quad, px: Float, py: Float): Boolean {
        var pos = false; var neg = false
        for (i in 0 until 4) {
            val j = (i + 1) % 4
            val cr = (q.xs[j] - q.xs[i]) * (py - q.ys[i]) - (q.ys[j] - q.ys[i]) * (px - q.xs[i])
            if (cr > 0f) pos = true else if (cr < 0f) neg = true
            if (pos && neg) return false
        }
        return true
    }
}

/** Texture conversions between mob picture layouts. */
object ModelTextures {
    /** A copy no larger than [maxSide] pixels on either side (nearest-neighbour, so pixel art stays crisp); [r] itself if it already fits. */
    fun fit(r: Raster, maxSide: Int): Raster {
        if (r.width <= maxSide && r.height <= maxSide) return r
        val k = maxSide.toFloat() / maxOf(r.width, r.height)
        val w = maxOf(1, (r.width * k).toInt()); val h = maxOf(1, (r.height * k).toInt())
        return Raster(w, h, IntArray(w * h) { i -> r[(i % w) * r.width / w, (i / w) * r.height / h] })
    }

    /**
     * Turns an old 64x32 humanoid picture into the 64x64 layout: the left arm (32,48) and left leg (16,48) areas are
     * filled with the mirrored right limbs, the way the game itself converts old skins.
     */
    fun legacyToModern(old: Raster): Raster {
        require(old.width == 64 && old.height == 32) { "needs a 64x32 picture" }
        val c = PixelCanvas(64, 64)
        c.paste(old, 0, 0)
        mirrorBox(c, 40, 16, 4, 12, 4, 32, 48)
        mirrorBox(c, 0, 16, 4, 12, 4, 16, 48)
        return c.snapshot()
    }

    /** Copies the cuboid layout at (u,v) of size w x h x d to (u2,v2), flipped left-right with the two side faces swapped. */
    fun mirrorBox(c: PixelCanvas, u: Int, v: Int, w: Int, h: Int, d: Int, u2: Int, v2: Int) {
        // (x, y, width, height) of every face inside the layout, and which face it takes its pixels from when mirrored
        data class R(val x: Int, val y: Int, val w: Int, val h: Int)
        val top = R(d, 0, w, d); val bottom = R(d + w, 0, w, d)
        val right = R(0, d, d, h); val front = R(d, d, w, h); val left = R(d + w, d, d, h); val back = R(d + w + d, d, w, h)
        val pairs = listOf(top to top, bottom to bottom, front to front, back to back, right to left, left to right)
        val src = c.snapshot()
        for ((dst, from) in pairs) for (j in 0 until dst.h) for (i in 0 until dst.w) {
            val sx = u + from.x + (from.w - 1 - i); val sy = v + from.y + j
            val dx = u2 + dst.x + i; val dy = v2 + dst.y + j
            if (src.width > sx && src.height > sy && c.inside(dx, dy)) c.set(dx, dy, src[sx, sy])
        }
    }
}
