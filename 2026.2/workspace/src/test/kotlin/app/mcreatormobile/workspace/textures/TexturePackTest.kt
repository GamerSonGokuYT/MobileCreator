package app.mcreatormobile.workspace.textures

import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TexturePackTest {
    private fun pack(vararg names: String): File {
        val f = Files.createTempFile("pack", ".zip").toFile()
        val png = PngCodec.encode(Raster(3, 5, IntArray(15) { Colors.argb(1, 2, 3) }))
        ZipOutputStream(f.outputStream()).use { z -> names.forEach { n -> z.putNextEntry(ZipEntry(n)); if (!n.endsWith("/")) z.write(png); z.closeEntry() } }
        return f
    }

    @Test fun listsOnlyPngsOneFolderDeepSortedNaturally() {
        TexturePack(pack("Bloklar/block_10.png", "Bloklar/block_2.png", "Tools/sword.png", "Tools/readme.txt", "x.png", "Tools/a/b.png", "../evil.png", "Bloklar/")).use { p ->
            assertEquals(listOf("Bloklar", "Tools"), p.categories)
            assertEquals(listOf("block_2", "block_10"), p.inCategory("Bloklar").map { it.name })
            assertEquals(listOf("sword"), p.inCategory("Tools").map { it.name })
        }
    }

    @Test fun searchIsCaseInsensitiveAndBytesDecodeToRaster() {
        TexturePack(pack("Tools/Diamond_Sword.png", "Tools/axe.png")).use { p ->
            val hit = p.inCategory("Tools", "SWORD").single()
            val r = PngCodec.decode(p.bytes(hit))!!
            assertEquals(3, r.width); assertEquals(5, r.height)
            assertEquals(3 to 5, p.size(hit))
        }
    }

    @Test fun bundledPackIfPresentIsWellFormed() {
        val f = listOfNotNull(System.getenv("MCREATOR_TEXTURE_PACK"), "../app/src/main/assets/texture_pack.zip", "app/src/main/assets/texture_pack.zip").map(::File).firstOrNull { it.exists() } ?: return
        TexturePack(f).use { p ->
            assertTrue(p.categories.containsAll(listOf("Bloklar", "Armorlar", "Tools", "Gerikalanlar")))
            assertTrue(p.entries.size > 5000, p.entries.size.toString())
            assertTrue(p.entries.any { it.name.contains("(1)") })
            p.entries.shuffled(java.util.Random(1)).take(200).forEach { e -> p.size(e)?.let { (w, h) -> assertTrue(w > 0 && h > 0, e.path) } }
        }
    }
}
