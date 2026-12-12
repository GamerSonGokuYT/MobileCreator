package app.mcreatormobile.workspace.textures

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.Inflater

/** An image as straight ARGB pixels (0xAARRGGBB), row by row. */
class Raster(val width: Int, val height: Int, val pixels: IntArray) {
    init { require(width in 1..MAX && height in 1..MAX && pixels.size == width * height) { "Bad raster size ${width}x$height" } }
    operator fun get(x: Int, y: Int) = pixels[y * width + x]
    fun copy() = Raster(width, height, pixels.copyOf())
    override fun equals(other: Any?) = other is Raster && width == other.width && height == other.height && pixels.contentEquals(other.pixels)
    override fun hashCode() = 31 * (31 * width + height) + pixels.contentHashCode()

    companion object {
        const val MAX = 512
        fun blank(w: Int, h: Int, argb: Int = 0) = Raster(w, h, IntArray(w * h) { argb })
    }
}

/** Minimal PNG reader/writer (8-bit, non-interlaced) so textures can be saved and reloaded without Android classes. */
object PngCodec {
    private val SIGNATURE = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0x0D, 0x0A, 0x1A, 0x0A)

    fun encode(r: Raster): ByteArray {
        val raw = ByteArrayOutputStream()
        for (y in 0 until r.height) {
            raw.write(0)
            for (x in 0 until r.width) {
                val p = r[x, y]
                raw.write(p shr 16 and 0xff); raw.write(p shr 8 and 0xff); raw.write(p and 0xff); raw.write(p ushr 24)
            }
        }
        val out = ByteArrayOutputStream()
        out.write(SIGNATURE)
        chunk(out, "IHDR", ByteArrayOutputStream().also {
            DataOutputStream(it).apply { writeInt(r.width); writeInt(r.height); writeByte(8); writeByte(6); writeByte(0); writeByte(0); writeByte(0) }
        }.toByteArray())
        val d = Deflater(); d.setInput(raw.toByteArray()); d.finish()
        val z = ByteArrayOutputStream(); val buf = ByteArray(4096)
        while (!d.finished()) z.write(buf, 0, d.deflate(buf))
        d.end()
        chunk(out, "IDAT", z.toByteArray())
        chunk(out, "IEND", ByteArray(0))
        return out.toByteArray()
    }

    /** Returns null for anything that is not an 8-bit, non-interlaced PNG of a supported colour type. */
    fun decode(bytes: ByteArray): Raster? = try { decodeOrThrow(bytes) } catch (e: Exception) { null }

    private fun decodeOrThrow(bytes: ByteArray): Raster? {
        val inp = DataInputStream(ByteArrayInputStream(bytes))
        val sig = ByteArray(8); inp.readFully(sig)
        if (!sig.contentEquals(SIGNATURE)) return null
        var w = 0; var h = 0; var depth = 0; var type = 0; var interlace = 0
        var palette: ByteArray? = null; var trns: ByteArray? = null
        val idat = ByteArrayOutputStream()
        while (true) {
            val len = inp.readInt(); val t = ByteArray(4); inp.readFully(t); val data = ByteArray(len); inp.readFully(data); inp.readInt()
            when (String(t, Charsets.US_ASCII)) {
                "IHDR" -> DataInputStream(ByteArrayInputStream(data)).apply { w = readInt(); h = readInt(); depth = readUnsignedByte(); type = readUnsignedByte(); readUnsignedByte(); readUnsignedByte(); interlace = readUnsignedByte() }
                "PLTE" -> palette = data
                "tRNS" -> trns = data
                "IDAT" -> idat.write(data)
                "IEND" -> break
            }
            if (String(t, Charsets.US_ASCII) == "IEND") break
        }
        if (depth != 8 || interlace != 0 || w !in 1..Raster.MAX || h !in 1..Raster.MAX) return null
        val channels = when (type) { 0 -> 1; 2 -> 3; 3 -> 1; 4 -> 2; 6 -> 4; else -> return null }
        val inf = Inflater(); inf.setInput(idat.toByteArray())
        val stride = w * channels
        val data = ByteArray((stride + 1) * h)
        var off = 0
        while (off < data.size) { val n = inf.inflate(data, off, data.size - off); if (n == 0 && (inf.finished() || inf.needsInput())) break; off += n }
        inf.end()
        if (off < data.size) return null
        val cur = ByteArray(stride); val prev = ByteArray(stride)
        val px = IntArray(w * h)
        for (y in 0 until h) {
            val filter = data[y * (stride + 1)].toInt()
            for (i in 0 until stride) {
                val x = data[y * (stride + 1) + 1 + i].toInt() and 0xff
                val a = if (i >= channels) cur[i - channels].toInt() and 0xff else 0
                val b = prev[i].toInt() and 0xff
                val c = if (i >= channels) prev[i - channels].toInt() and 0xff else 0
                cur[i] = when (filter) {
                    0 -> x
                    1 -> x + a
                    2 -> x + b
                    3 -> x + (a + b) / 2
                    4 -> { val p = a + b - c; val pa = Math.abs(p - a); val pb = Math.abs(p - b); val pc = Math.abs(p - c); x + if (pa <= pb && pa <= pc) a else if (pb <= pc) b else c }
                    else -> return null
                }.toByte()
            }
            for (x in 0 until w) {
                fun v(i: Int) = cur[x * channels + i].toInt() and 0xff
                px[y * w + x] = when (type) {
                    6 -> (v(3) shl 24) or (v(0) shl 16) or (v(1) shl 8) or v(2)
                    2 -> (0xff shl 24) or (v(0) shl 16) or (v(1) shl 8) or v(2)
                    0 -> (0xff shl 24) or (v(0) shl 16) or (v(0) shl 8) or v(0)
                    4 -> (v(1) shl 24) or (v(0) shl 16) or (v(0) shl 8) or v(0)
                    else -> {
                        val pl = palette ?: return null; val i = v(0)
                        val alpha = trns?.getOrNull(i)?.toInt()?.and(0xff) ?: 0xff
                        (alpha shl 24) or ((pl[i * 3].toInt() and 0xff) shl 16) or ((pl[i * 3 + 1].toInt() and 0xff) shl 8) or (pl[i * 3 + 2].toInt() and 0xff)
                    }
                }
            }
            cur.copyInto(prev)
        }
        return Raster(w, h, px)
    }

    private fun chunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
        val d = DataOutputStream(out)
        d.writeInt(data.size)
        val t = type.toByteArray(Charsets.US_ASCII)
        d.write(t); d.write(data)
        val crc = CRC32(); crc.update(t); crc.update(data)
        d.writeInt(crc.value.toInt())
    }
}
