package app.mcreatormobile.workspace.textures

/** One layer of a texture: a picture that can be hidden and made see-through. */
class Layer(val canvas: PixelCanvas, var name: String, var visible: Boolean = true, var opacity: Int = 100)

/**
 * A stack of equally sized layers, bottom first. [flatten] gives the picture that is saved as the PNG;
 * each layer keeps its own undo history through its [PixelCanvas].
 */
class LayerStack(val width: Int, val height: Int = width) {
    private val items = ArrayList<Layer>()
    val layers: List<Layer> get() = items
    var active = 0
        set(v) { field = v.coerceIn(0, (items.size - 1).coerceAtLeast(0)) }
    val current: Layer get() = items[active]

    init { add("Layer 1") }

    fun add(name: String = "Layer ${items.size + 1}"): Layer {
        require(items.size < MAX_LAYERS) { "At most $MAX_LAYERS layers" }
        val l = Layer(PixelCanvas(width, height), name); items.add(if (items.isEmpty()) 0 else active + 1, l)
        active = items.indexOf(l); return l
    }

    fun remove(index: Int) {
        require(items.size > 1) { "A texture needs at least one layer" }
        items.removeAt(index); active = active.coerceAtMost(items.size - 1)
    }

    fun move(from: Int, to: Int) {
        val t = to.coerceIn(0, items.size - 1); val l = items.removeAt(from); items.add(t, l); active = t
    }

    fun duplicate(index: Int): Layer {
        val src = items[index]
        val l = Layer(PixelCanvas(width, height), src.name + " copy", src.visible, src.opacity)
        l.canvas.loadRaster(src.canvas.snapshot(), recordUndo = false); items.add(index + 1, l); active = index + 1; return l
    }

    /** Merges layer [index] into the one below it. */
    fun mergeDown(index: Int) {
        require(index > 0) { "There is no layer below" }
        val top = items[index]; val below = items[index - 1]
        val merged = flattenOf(listOf(below, top), width, height)
        below.canvas.loadRaster(merged); below.opacity = 100; below.visible = true
        items.removeAt(index); active = index - 1
    }

    fun flatten(): Raster = flattenOf(items, width, height)

    /** Puts a picture into the active layer, e.g. an imported PNG. */
    fun load(r: Raster) { require(r.width == width && r.height == height) { "The picture must be ${width}x$height" }; current.canvas.loadRaster(r) }

    companion object {
        const val MAX_LAYERS = 16

        fun flattenOf(layers: List<Layer>, w: Int, h: Int): Raster {
            val out = IntArray(w * h)
            for (l in layers) {
                if (!l.visible || l.opacity <= 0) continue
                for (y in 0 until h) for (x in 0 until w) {
                    val s = l.canvas.get(x, y); val sa = (s ushr 24) * l.opacity.coerceIn(0, 100) / 100
                    if (sa == 0) continue
                    val i = y * w + x; val d = out[i]; val da = d ushr 24
                    val oa = sa + da * (255 - sa) / 255
                    fun mix(sc: Int, dc: Int) = if (oa == 0) 0 else (sc * sa + dc * da * (255 - sa) / 255) / oa
                    out[i] = Colors.argb(mix(s shr 16 and 0xff, d shr 16 and 0xff), mix(s shr 8 and 0xff, d shr 8 and 0xff), mix(s and 0xff, d and 0xff), oa)
                }
            }
            return Raster(w, h, out)
        }
    }
}
