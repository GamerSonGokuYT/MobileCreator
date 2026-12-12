package app.mcreatormobile.workspace.textures

/**
 * Checks and prepares a picture that is imported as armor texture. Vanilla (Forge 1.20.1) armor models read
 * `textures/models/armor/<name>_layer_1.png` (helmet, chestplate, boots) and `<name>_layer_2.png` (leggings) as a
 * 64x32 picture, or any whole multiple of it (128x64, 256x128, ...). Nothing is accepted silently: a picture that
 * does not fit is either fixed with a reported change or refused with a reason.
 */
object ArmorLayers {
    enum class Target { LAYER1, LAYER2, ICON }
    enum class Problem { EMPTY, NOT_ARMOR_SIZE, ICON_NOT_SQUARE }
    enum class Warning { SEMI_TRANSPARENT, LOOKS_LIKE_LAYER1, LOOKS_LIKE_LAYER2, HIGH_RESOLUTION, CROPPED_SQUARE_TO_LAYER, SCALED }

    /** [raster] is the picture to store, null when [problems] is not empty. */
    data class Prepared(val raster: Raster?, val problems: List<Problem>, val warnings: List<Warning>) { val ok get() = raster != null && problems.isEmpty() }

    private const val MAX_FACTOR = 8 // 512 x 256, the largest picture the editor holds

    fun isLayerSize(w: Int, h: Int) = w >= 64 && w % 64 == 0 && h * 2 == w && w <= Raster.MAX

    fun isEmpty(r: Raster) = r.pixels.none { it ushr 24 != 0 }

    fun prepare(src: Raster, target: Target, fix: Boolean): Prepared {
        if (isEmpty(src)) return Prepared(null, listOf(Problem.EMPTY), emptyList())
        val warnings = ArrayList<Warning>()
        val out: Raster = when (target) {
            Target.ICON -> when {
                src.width == src.height -> src
                !fix -> return Prepared(null, listOf(Problem.ICON_NOT_SQUARE), emptyList())
                else -> { warnings += Warning.SCALED; scale(src, nearestSquare(maxOf(src.width, src.height)), nearestSquare(maxOf(src.width, src.height))) }
            }
            else -> when {
                isLayerSize(src.width, src.height) -> src
                !fix -> return Prepared(null, listOf(Problem.NOT_ARMOR_SIZE), emptyList())
                src.width == src.height && src.width % 64 == 0 -> { warnings += Warning.CROPPED_SQUARE_TO_LAYER; crop(src, src.width, src.height / 2) }
                else -> { warnings += Warning.SCALED; val k = (Math.round(src.width / 64.0).toInt()).coerceIn(1, MAX_FACTOR); scale(src, 64 * k, 32 * k) }
            }
        }
        if (isEmpty(out)) return Prepared(null, listOf(Problem.EMPTY), warnings) // e.g. the cropped half held nothing
        if (out.pixels.any { val a = it ushr 24; a in 1..254 }) warnings += Warning.SEMI_TRANSPARENT
        if (target != Target.ICON) {
            if (out.width > 64) warnings += Warning.HIGH_RESOLUTION
            val head = opaqueShare(out, 0, 0, 32, 16); val legs = opaqueShare(out, 0, 16, 16, 32)
            if (target == Target.LAYER2 && head > 0.25) warnings += Warning.LOOKS_LIKE_LAYER1
            if (target == Target.LAYER1 && head < 0.02 && legs > 0.10) warnings += Warning.LOOKS_LIKE_LAYER2
        }
        return Prepared(out, emptyList(), warnings)
    }

    /** Share of opaque pixels in a rectangle given in 64x32 coordinates (scaled to the picture's own size). */
    private fun opaqueShare(r: Raster, x0: Int, y0: Int, x1: Int, y1: Int): Double {
        val k = r.width / 64
        var total = 0; var opaque = 0
        for (y in y0 * k until y1 * k) for (x in x0 * k until x1 * k) { total++; if (r[x, y] ushr 24 >= 128) opaque++ }
        return if (total == 0) 0.0 else opaque.toDouble() / total
    }

    private fun nearestSquare(side: Int): Int = listOf(16, 32, 64, 128, 256).minByOrNull { Math.abs(it - side) } ?: 16

    private fun crop(r: Raster, w: Int, h: Int) = Raster(w, h, IntArray(w * h) { i -> r[i % w, i / w] })

    /** Nearest-neighbour scaling, so pixel art stays crisp. */
    fun scale(r: Raster, w: Int, h: Int): Raster {
        require(w in 1..Raster.MAX && h in 1..Raster.MAX)
        return Raster(w, h, IntArray(w * h) { i -> r[(i % w) * r.width / w, (i / w) * r.height / h] })
    }

    /** The resource path the generated mod reads, relative to the mod's assets folder. */
    fun resourcePath(armorName: String, layer: Int) = "textures/models/armor/${armorName}_layer_$layer.png"
}
