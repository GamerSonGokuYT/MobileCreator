package app.mcreatormobile.workspace.codegen

import app.mcreatormobile.workspace.textures.PngCodec
import app.mcreatormobile.workspace.textures.Raster

/** Flat-colour PNG with a darker 1px border, used where the user has not drawn a texture yet. */
object PlaceholderPng {
    fun colorFor(name: String): Int {
        val h = name.fold(7) { a, c -> a * 31 + c.code }
        val r = 80 + (h and 0x7f); val g = 80 + ((h shr 7) and 0x7f); val b = 80 + ((h shr 14) and 0x7f)
        return (r shl 16) or (g shl 8) or b
    }

    fun generate(rgb: Int, size: Int = 16, height: Int = size): ByteArray {
        val px = IntArray(size * height) { i ->
            val x = i % size; val y = i / size
            val shade = if (x == 0 || y == 0 || x == size - 1 || y == height - 1) 0.6 else 1.0
            (0xff shl 24) or (((rgb shr 16 and 0xff) * shade).toInt() shl 16) or (((rgb shr 8 and 0xff) * shade).toInt() shl 8) or ((rgb and 0xff) * shade).toInt()
        }
        return PngCodec.encode(Raster(size, height, px))
    }
}
