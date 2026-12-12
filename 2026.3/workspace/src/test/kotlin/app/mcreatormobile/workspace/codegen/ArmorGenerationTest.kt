package app.mcreatormobile.workspace.codegen

import app.mcreatormobile.workspace.codegen.ftl.ClassIndex
import app.mcreatormobile.workspace.codegen.ftl.GeneratorPack
import app.mcreatormobile.workspace.codegen.ftl.ImportFormatter
import app.mcreatormobile.workspace.codegen.ftl.TemplateGenerator
import app.mcreatormobile.workspace.elements.ElementCatalog
import app.mcreatormobile.workspace.elements.ModElement
import java.io.File
import java.net.URI
import java.nio.file.Files
import javax.tools.JavaFileObject
import javax.tools.SimpleJavaFileObject
import javax.tools.ToolProvider
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * An element named like the Minecraft class its generated class extends ("armor" -> `ArmorItem extends ArmorItem`,
 * "pickaxe" -> `PickaxeItem extends PickaxeItem`) must still produce compilable Java.
 */
class ArmorGenerationTest {
    private class Src(name: String, val code: String) : SimpleJavaFileObject(URI.create("string:///" + name.replace('.', '/') + ".java"), JavaFileObject.Kind.SOURCE) {
        override fun getCharContent(ignore: Boolean) = code
    }

    private val minecraft = mapOf(
        "net.minecraft.world.item.Item" to "public class Item { public static class Properties { public Properties fireResistant() { return this; } public Properties rarity(Object r) { return this; } } public String getArmorTexture(ItemStack s, net.minecraft.world.entity.Entity e, net.minecraft.world.entity.EquipmentSlot slot, String type) { return null; } }",
        "net.minecraft.world.item.ItemStack" to "public class ItemStack {}",
        "net.minecraft.world.item.ArmorMaterial" to "public interface ArmorMaterial { int getDurabilityForType(ArmorItem.Type t); int getDefenseForType(ArmorItem.Type t); int getEnchantmentValue(); net.minecraft.sounds.SoundEvent getEquipSound(); net.minecraft.world.item.crafting.Ingredient getRepairIngredient(); String getName(); float getToughness(); float getKnockbackResistance(); }",
        "net.minecraft.world.item.ArmorItem" to "public abstract class ArmorItem extends Item { public enum Type { HELMET(net.minecraft.world.entity.EquipmentSlot.HEAD), CHESTPLATE(net.minecraft.world.entity.EquipmentSlot.CHEST), LEGGINGS(net.minecraft.world.entity.EquipmentSlot.LEGS), BOOTS(net.minecraft.world.entity.EquipmentSlot.FEET); private final net.minecraft.world.entity.EquipmentSlot s; Type(net.minecraft.world.entity.EquipmentSlot s) { this.s = s; } public net.minecraft.world.entity.EquipmentSlot getSlot() { return s; } } public ArmorItem(ArmorMaterial m, Type t, Item.Properties p) {} }",
        "net.minecraft.world.entity.Entity" to "public class Entity {}",
        "net.minecraft.world.entity.EquipmentSlot" to "public enum EquipmentSlot { FEET, LEGS, CHEST, HEAD; public int getIndex() { return ordinal(); } }",
        "net.minecraft.sounds.SoundEvent" to "public class SoundEvent {}",
        "net.minecraft.sounds.SoundEvents" to "public class SoundEvents { public static final SoundEvent EMPTY = null; }",
        "net.minecraft.world.item.crafting.Ingredient" to "public class Ingredient { public static Ingredient of() { return null; } }",
        "net.minecraft.client.model.Model" to "public class Model {}",
    )

    private fun stubSources() = minecraft.map { (fqn, body) ->
        val pkg = fqn.substringBeforeLast('.'); Src(fqn, "package $pkg;\n" + (if (pkg.endsWith("item")) "" else "") + body.replace("net.minecraft.sounds.SoundEvent ", "net.minecraft.sounds.SoundEvent ")) }

    private fun stubIndex() = ClassIndex().also { i -> minecraft.keys.forEach { i.add(it.substringBeforeLast('.'), it.substringAfterLast('.')) } }

    private fun compile(vararg extra: Src): String {
        val out = Files.createTempDirectory("javac").toFile()
        val log = java.io.StringWriter()
        val ok = ToolProvider.getSystemJavaCompiler().getTask(log, null, null, listOf("-d", out.path, "-proc:none"), null, stubSources() + extra).call()
        return if (ok == true) "" else log.toString()
    }

    private fun generate(elementName: String, vararg v: Pair<String, String>): String {
        val roots = System.getenv("MCREATOR_SAMPLE_PLUGINS")?.let(::File)?.takeIf { it.isDirectory }?.listFiles { f -> f.isDirectory }?.sortedBy { it.name } ?: return ""
        val ctx = GenContext("gsg", "Gsg", "com.real.gsg", "Me", "x", "1.0.0", "MIT", "1.20.1", "47.4.0")
        val t = ElementCatalog.all.first { it.id == "armor" }
        val el = ModElement(elementName, "armor", t.fields.associate { it.key to it.default } + v)
        val own = roots.filter { File(File(it, "forge-1.20.1"), "generator.yaml").isFile }
        val out = Files.createTempDirectory("armorgen").toFile()
        val r = TemplateGenerator(GeneratorPack(own + roots.filter { it !in own }, "forge-1.20.1"), ctx, stubIndex()).generate(listOf(el), out)
        assertEquals(emptyMap(), r.skipped)
        val cls = elementName.split('_').joinToString("") { it.replaceFirstChar { c -> c.uppercase() } } + "Item"
        val rel = r.files.single { it.endsWith("item/$cls.java") }
        return File(out, rel).readText()
    }

    @Test fun stubsAndCheckWork() {
        // control: the broken shape javac reported on the device really fails against these stubs
        val broken = "package com.real.gsg.item;\nimport net.minecraft.world.item.Item;\npublic abstract class ArmorItem extends ArmorItem { public ArmorItem(ArmorItem.Type type, Item.Properties p) { super(null, type, p); } }"
        val log = compile(Src("com.real.gsg.item.ArmorItem", broken))
        assertTrue(log.contains("cyclic inheritance"), log)
    }

    @Test fun armorNamedLikeMinecraftsArmorItemCompiles() {
        for (name in listOf("armor", "steel", "item_armor")) {
            val code = generate(name)
            if (code.isEmpty()) return
            val cls = name.split('_').joinToString("") { it.replaceFirstChar { c -> c.uppercase() } } + "Item"
            if (name == "armor") {
                assertTrue(code.contains("class ArmorItem extends net.minecraft.world.item.ArmorItem"), code.lines().first { "class ArmorItem" in it })
                assertFalse(Regex("extends ArmorItem\\s*\\{\\s*\\n\\s*public ArmorItem\\(").containsMatchIn(code))
                assertTrue(code.contains("static class Helmet extends ArmorItem"), "nested pieces still extend the generated class")
            }
            val log = compile(Src("com.real.gsg.item.$cls", code))
            assertEquals("", log, "element '$name':\n$log\n$code")
        }
    }

    @Test fun everyPieceCanBeSwitchedOffAndStillCompiles() {
        for (off in listOf("enableHelmet", "enableBody", "enableLeggings", "enableBoots")) {
            val code = generate("armor", off to "false")
            if (code.isEmpty()) return
            assertEquals("", compile(Src("com.real.gsg.item.ArmorItem", code)), "without $off:\n$code")
        }
    }

    @Test fun formatterOnlyQualifiesTheVanillaUses() {
        val idx = ClassIndex().apply { add("net.minecraft.world.item", "ArmorItem"); add("net.minecraft.world.item", "Item") }
        val f = ImportFormatter(idx, emptyMap(), emptyList())
        val src = "package a.b;\n\npublic abstract class ArmorItem extends ArmorItem {\n\tString s = \"ArmorItem.Type\";\n\tvoid m(ArmorItem.Type t) {}\n\tstatic class Helmet extends ArmorItem { Object o = ArmorItem.MAX; }\n}\n"
        val out = f.format(src)
        assertTrue(out.contains("class ArmorItem extends net.minecraft.world.item.ArmorItem {"), out)
        assertTrue(out.contains("m(net.minecraft.world.item.ArmorItem.Type t)"), out)
        assertTrue(out.contains("\"ArmorItem.Type\""), "string literals are left alone")
        assertTrue(out.contains("static class Helmet extends ArmorItem {"), out)
        assertTrue(out.contains("ArmorItem.MAX"), out)
        assertEquals("net.minecraft.world.item", f.clashes["ArmorItem"])
        assertFalse(out.contains("import net.minecraft.world.item.ArmorItem;"), "importing it would clash with the declared class")
    }

    @Test fun nothingChangesWhenNoMinecraftClassHasThatName() {
        val f = ImportFormatter(ClassIndex().apply { add("net.minecraft.world.item", "Item") }, emptyMap(), emptyList())
        val src = "package a.b;\n\npublic class RubyItem extends Item {\n}\n"
        val out = f.format(src)
        assertTrue(f.clashes.isEmpty()); assertTrue(out.contains("import net.minecraft.world.item.Item;"), out)
    }
}
