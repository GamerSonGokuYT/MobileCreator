package app.mcreatormobile.workspace.codegen

import app.mcreatormobile.core.ZipSafe
import app.mcreatormobile.workspace.codegen.ftl.ClassIndex
import app.mcreatormobile.workspace.codegen.ftl.GeneratorPack
import app.mcreatormobile.workspace.codegen.ftl.TemplateGenerator
import app.mcreatormobile.workspace.elements.ElementCatalog
import app.mcreatormobile.workspace.elements.ModElement
import app.mcreatormobile.workspace.textures.ArmorLayers
import app.mcreatormobile.workspace.textures.PngCodec
import app.mcreatormobile.workspace.textures.Raster
import app.mcreatormobile.workspace.textures.TextureSlots
import app.mcreatormobile.workspace.textures.TextureStore
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipFile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The whole armor path without a phone: create armor, import layer 1/2, replace one, save and reload, generate, export. */
class ArmorImportEndToEndTest {
    private fun px(w: Int, h: Int, argb: Int, x1: Int = w, y1: Int = h, y0: Int = 0, x0: Int = 0) = Raster(w, h, IntArray(w * h) { i -> if (i % w in x0 until x1 && i / w in y0 until y1) argb else 0 })

    @Test fun importedLayersReachTheModAndTheExport() {
        val roots = System.getenv("MCREATOR_SAMPLE_PLUGINS")?.let(::File)?.takeIf { it.isDirectory }?.listFiles { f -> f.isDirectory }?.sortedBy { it.name } ?: return
        val own = roots.filter { File(File(it, "forge-1.20.1"), "generator.yaml").isFile }
        if (own.isEmpty()) return
        val ctx = GenContext("gsg", "Gsg", "com.real.gsg", "Me", "x", "1.0.0", "MIT", "1.20.1", "47.4.0")
        val armor = ElementCatalog.all.first { it.id == "armor" }.let { t -> ModElement("armor", "armor", t.fields.associate { it.key to it.default }) }

        // the slots the editor shows for this armor
        val slots = TextureSlots.forElement(armor).associateBy { it.labelKey }
        val layer1Key = slots.getValue("tex_armor_layer1").key; val layer2Key = slots.getValue("tex_armor_layer2").key
        assertEquals("armor", layer1Key); assertEquals("armor_leggings", layer2Key)

        // import layer 1 (a 64x64 file: fixed by cropping), layer 2 (64x32), then replace layer 2 with a 128x64 one
        val texDir = Files.createTempDirectory("tex").toFile(); val store = TextureStore(texDir)
        val l1 = ArmorLayers.prepare(px(64, 64, 0xFF3366CC.toInt(), y1 = 32), ArmorLayers.Target.LAYER1, fix = true)
        assertTrue(l1.ok); store.save(layer1Key, l1.raster!!)
        val l2 = ArmorLayers.prepare(px(64, 32, 0xFFCC3333.toInt(), x1 = 40, y0 = 16), ArmorLayers.Target.LAYER2, fix = false)
        assertTrue(l2.ok); store.save(layer2Key, l2.raster!!)
        val l2hd = ArmorLayers.prepare(px(128, 64, 0xFF33CC33.toInt(), x1 = 80, y0 = 32), ArmorLayers.Target.LAYER2, fix = false)
        assertTrue(l2hd.ok); store.save(layer2Key, l2hd.raster!!)

        // "save and reopen": a new store over the same folder sees the same pictures
        val reopened = TextureStore(texDir)
        assertEquals(l1.raster, reopened.load(layer1Key)); assertEquals(l2hd.raster, reopened.load(layer2Key))

        // generate the mod: the imported bytes (not placeholders) land where the template's getArmorTexture() points
        val out = Files.createTempDirectory("mod").toFile()
        val r = TemplateGenerator(GeneratorPack(own + roots.filter { it !in own }, "forge-1.20.1"), ctx, ClassIndex(), reopened).generate(listOf(armor), out)
        val a = ArmorLayers.resourcePath("armor", 1); val b = ArmorLayers.resourcePath("armor", 2)
        val f1 = File(out, "src/main/resources/assets/gsg/$a"); val f2 = File(out, "src/main/resources/assets/gsg/$b")
        assertTrue(PngCodec.encode(l1.raster!!).contentEquals(f1.readBytes())); assertTrue(PngCodec.encode(l2hd.raster!!).contentEquals(f2.readBytes()))
        assertFalse(r.placeholderTextures.any { it.endsWith("armor_layer_1.png") || it.endsWith("armor_layer_2.png") }, "imported layers are not placeholders")
        val java = File(out, r.files.single { it.endsWith("item/ArmorItem.java") }).readText()
        assertTrue(java.contains("gsg:$a"), "helmet/chestplate/boots read layer 1"); assertTrue(java.contains("gsg:$b"), "leggings read layer 2")

        // export keeps the resources
        val zip = File(out.parentFile, "export-${out.name}.zip")
        zip.outputStream().use { ZipSafe.zipDirectory(out, it) }
        ZipFile(zip).use { z ->
            assertNotNull(z.getEntry("src/main/resources/assets/gsg/$a")); assertNotNull(z.getEntry("src/main/resources/assets/gsg/$b"))
            assertTrue(f1.readBytes().contentEquals(z.getInputStream(z.getEntry("src/main/resources/assets/gsg/$a")).readBytes()))
        }
    }
}
