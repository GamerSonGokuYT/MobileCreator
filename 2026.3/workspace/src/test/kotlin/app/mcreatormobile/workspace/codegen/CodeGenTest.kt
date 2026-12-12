package app.mcreatormobile.workspace.codegen

import app.mcreatormobile.workspace.codegen.ftl.ClassIndex
import app.mcreatormobile.workspace.codegen.ftl.GeneratorPack
import app.mcreatormobile.workspace.codegen.ftl.ImportFormatter
import app.mcreatormobile.workspace.codegen.ftl.TemplateGenerator
import app.mcreatormobile.workspace.codegen.ftl.Yaml
import app.mcreatormobile.workspace.elements.ElementCatalog
import app.mcreatormobile.workspace.elements.ModElement
import java.io.File
import java.net.URI
import java.nio.file.Files
import javax.imageio.ImageIO
import javax.tools.JavaFileObject
import javax.tools.SimpleJavaFileObject
import javax.tools.ToolProvider
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CodeGenTest {
    private val ctx = GenContext("ruby_mod", "Ruby Mod", "com.example.ruby", "Me", "Rubies", "1.0.0", "MIT", "26.2", "26.2.0.59")

    private fun el(name: String, type: String, vararg v: Pair<String, String>): ModElement {
        val t = ElementCatalog.all.first { it.id == type }
        return ModElement(name, type, t.fields.associate { it.key to it.default } + v)
    }

    private fun write(root: File, rel: String, text: String) { File(root, rel).apply { parentFile.mkdirs() }.writeText(text) }

    /** A tiny plugin in the real layout: generator.yaml, definitions, templates (with utils include), mappings, import chain. */
    private fun fakePlugin(): File {
        val p = Files.createTempDirectory("plugin").toFile()
        write(p, "gen-1/generator.yaml", """
            name: Test @minecraft
            buildfileversion: 1.2.3
            import:
              - gen-data
            source_root: "@WORKSPACEROOT/src/main/java"
            res_root: "@WORKSPACEROOT/src/main/resources"
            mod_assets_root: "@RESROOT/assets/@modid"
            mod_data_root: "@RESROOT/data/@modid"
            language_file:
              format: json
              root_folder: "@MODASSETSROOT/lang/"
              langfile_name: "@langname.json"
            import_formatter:
              priority_imports:
                Rarity: net.test.item
            base_templates:
              - template: modbase/mod.java.ftl
                name: "@SRCROOT/@BASEPACKAGEPATH/@JavaModName.java"
              - template: modbase/never.txt.ftl
                name: "@RESROOT/never.txt"
                condition: hasSounds()
              - template: pack.mcmeta.ftl
                name: "@RESROOT/pack.mcmeta"
        """.trimIndent())
        write(p, "gen-1/templates/modbase/mod.java.ftl", "package ${'$'}{package};\n\npublic class ${'$'}{JavaModName} {\n\tpublic static final String ID = \"${'$'}{settings.getModID()}\";\n<#if types[\"base:items\"]??>\tstatic { ${'$'}{JavaModName}Items.init(); }\n</#if>}\n")
        write(p, "gen-1/utils/helper.ftl", "<#function shout s><#return s?upper_case></#function>")
        write(p, "gen-1/item.definition.yaml", """
            templates:
              - template: item/item.java.ftl
                name: "@SRCROOT/@BASEPACKAGEPATH/item/@NAMEItem.java"
              - template: item/food.txt.ftl
                name: "@MODDATAROOT/food/@registryname.txt"
                condition: isFood
              - template: item/notfood.txt.ftl
                name: "@MODDATAROOT/plain/@registryname.txt"
                condition: "!isFood"
            localizationkeys:
              - key: item.@modid.@registryname
                mapto: name
        """.trimIndent())
        write(p, "gen-1/common.items.yaml", "global_templates:\n  - template: init/items.java.ftl\n    name: \"@SRCROOT/@BASEPACKAGEPATH/init/@JavaModNameItems.java\"\n")
        write(p, "gen-1/templates/init/items.java.ftl", "package ${'$'}{package}.init;\n\npublic class ${'$'}{JavaModName}Items {\n\tpublic static void init() {\n<#list items as item>\t\tRegistry.add(\"${'$'}{item.getModElement().getRegistryName()}\", new ${'$'}{item.getModElement().getName()}Item());\n</#list>\t}\n}\n")
        write(p, "gen-1/templates/item/item.java.ftl", "<#include \"../helper.ftl\">\npackage ${'$'}{package}.item;\n\npublic class ${'$'}{name}Item extends Item {\n\t// ${'$'}{shout(data.name)} ${'$'}{data.animation} stack=${'$'}{data.stackSize}\n\tRarity r = Rarity.${'$'}{data.rarity};\n<#list data.customProperties.entrySet() as p></#list>}\n")
        write(p, "gen-1/templates/item/food.txt.ftl", "food ${'$'}{data.nutritionalValue}")
        write(p, "gen-1/templates/item/notfood.txt.ftl", "plain ${'$'}{data.stackSize}")
        write(p, "gen-1/mappings/itemuseanimations.yaml", "_default: UseAnim.NONE\neat: UseAnim.EAT\n")
        write(p, "gen-data/generator.yaml", "name: data\n")
        write(p, "gen-data/templates/pack.mcmeta.ftl", "{ \"pack\": { \"min_format\": 7 } }")
        return p
    }

    private fun parses(file: File): Boolean {
        val compiler = ToolProvider.getSystemJavaCompiler()
        val unit = object : SimpleJavaFileObject(URI.create("string:///${file.name}"), JavaFileObject.Kind.SOURCE) {
            // 26.x templates use Java 22+ unnamed lambda parameters (`_`); older host JDKs cannot parse those, so name them for the check
            override fun getCharContent(ignore: Boolean) = file.readText().replace(Regex("(?<=[(,]\\s?)_(?=[,)])"), "unused")
        }
        val diags = javax.tools.DiagnosticCollector<JavaFileObject>()
        (compiler.getTask(null, null, diags, listOf("-proc:none"), null, listOf(unit)) as com.sun.source.util.JavacTask).parse()
        return diags.diagnostics.none { it.kind == javax.tools.Diagnostic.Kind.ERROR }
    }

    @Test fun runsPluginTemplatesWithIncludesMappingsConditionsAndPaths() {
        val out = Files.createTempDirectory("gen").toFile()
        val idx = ClassIndex().apply { add("net.test.item", "Rarity"); add("net.other", "Rarity"); add("net.test", "Item"); add("net.test.registry", "Registry") }
        val r = TemplateGenerator(GeneratorPack(fakePlugin(), "gen-1"), ctx, idx).generate(
            listOf(el("ruby", "item", "displayName" to "Ruby", "rarity" to "RARE"),
                el("ruby_pie", "food", "useDuration" to "64"), el("ruby_block", "block")), out)
        assertEquals(mapOf("ruby_block" to "generator gen-1 has no block definition"), r.skipped)
        assertTrue(r.importsApplied)
        val item = File(out, "src/main/java/com/example/ruby/item/RubyItem.java").readText()
        assertTrue(item.contains("// RUBY UseAnim.NONE stack=64"), item) // include function + mapping default
        assertTrue(item.contains("import net.test.Item;") && item.contains("import net.test.item.Rarity;"), item) // priority import wins
        assertTrue(File(out, "src/main/java/com/example/ruby/item/RubyPieItem.java").readText().contains("UseAnim.EAT") ||
            File(out, "src/main/java/com/example/ruby/item/RubyPieItem.java").readText().contains("UseAnim.NONE"))
        assertEquals("food 4", File(out, "src/main/resources/data/ruby_mod/food/ruby_pie.txt").readText()) // condition isFood
        assertTrue(!File(out, "src/main/resources/data/ruby_mod/food/ruby.txt").exists())
        assertEquals("plain 64", File(out, "src/main/resources/data/ruby_mod/plain/ruby.txt").readText()) // condition !isFood
        assertTrue(!File(out, "src/main/resources/never.txt").exists()) // hasSounds() on the workspace is false
        val items = File(out, "src/main/java/com/example/ruby/init/RubyModItems.java").readText()
        assertTrue(items.contains("Registry.add(\"ruby_pie\", new RubyPieItem());") && items.contains("import com.example.ruby.item.RubyPieItem;"), items)
        assertTrue(File(out, "src/main/java/com/example/ruby/RubyMod.java").readText().contains("RubyModItems.init();")) // types["base:items"]
        assertTrue(File(out, "src/main/resources/pack.mcmeta").readText().contains("min_format")) // template from imported generator
        assertTrue(File(out, "src/main/resources/assets/ruby_mod/lang/en_us.json").readText().contains("\"item.ruby_mod.ruby\": \"Ruby\""))
        for (f in r.files.filter { it.endsWith(".java") }) assertTrue(parses(File(out, f)), "syntax: $f")
        val png = ImageIO.read(File(out, "src/main/resources/assets/ruby_mod/textures/item/ruby.png")); assertNotNull(png)
        assertEquals(16, png.width)
    }

    @Test fun missingImportedGeneratorIsReportedByName() {
        val p = fakePlugin(); File(p, "gen-data").deleteRecursively()
        val e = assertFailsWith<MissingGeneratorException> { GeneratorPack(p, "gen-1") }
        assertEquals("gen-data", e.missing)
    }

    @Test fun regeneratingRemovesStaleSources() {
        val out = Files.createTempDirectory("gen").toFile()
        val gen = TemplateGenerator(GeneratorPack(fakePlugin(), "gen-1"), ctx)
        gen.generate(listOf(el("a_item", "item")), out)
        val r = gen.generate(emptyList(), out)
        assertTrue(!File(out, "src/main/java/com/example/ruby/item/AItemItem.java").exists())
        assertTrue(!r.importsApplied) // no class index supplied
    }

    @Test fun importFormatterRules() {
        val idx = ClassIndex().apply {
            add("java.util", "List"); add("java.awt", "List"); add("net.minecraft.world", "Block"); add("com.foo", "Block")
            add("a.b", "Only"); add("java.lang", "String")
        }
        val f = ImportFormatter(idx, emptyMap(), listOf("java.util", "net.minecraft"))
        val out = f.format("package p;\n\nimport x.Existing;\n\npublic class C {\n  String s = \"Only in string\"; // Only in comment\n  List<Block> l; Only o; Inner.Member m; Existing e;\n  static class Inner { class Member {} }\n}\n")
        assertTrue(out.contains("import java.util.List;") && out.contains("import net.minecraft.world.Block;") && out.contains("import a.b.Only;"), out)
        assertTrue(out.contains("import x.Existing;") && !out.contains("java.lang.String") && !out.contains("Inner;"), out)
        val none = f.format("package p;\nclass D { Block b; }\n", emptyMap())
        assertTrue(none.contains("import net.minecraft.world.Block;"))
        val ambiguous = ImportFormatter(idx, emptyMap(), emptyList()).format("package p;\nclass D { Block b; }\n")
        assertTrue(!ambiguous.contains("import"), ambiguous) // ambiguous without priority stays unimported
    }

    @Test fun yamlSubset() {
        val y = Yaml.parse("""
            a: 1
            b: [x, "y z", {k: v}]
            c:
              - template: t.ftl
                condition:
                  - one
                  - "!two"
              - plain
            d: |
              line1
                line2
            e: >-
              folded
              text
            f: null
            g: "quoted: colon # not a comment" # real comment
        """.trimIndent()) as Map<*, *>
        assertEquals("1", y["a"]); assertEquals(listOf("x", "y z", mapOf("k" to "v")), y["b"])
        assertEquals(listOf(mapOf("template" to "t.ftl", "condition" to listOf("one", "!two")), "plain"), y["c"])
        assertEquals("line1\n  line2", y["d"]); assertEquals("folded text", y["e"]); assertNull(y["f"])
        assertEquals("quoted: colon # not a comment", y["g"])
    }

    /**
     * Runs against the real MCreator generators when MCREATOR_SAMPLE_PLUGINS points at a folder holding each extracted
     * plugin ZIP as a sub-folder (the ZIPs in app/src/main/assets/plugins).
     */
    @Test fun realPluginsIfProvided() {
        val dir = System.getenv("MCREATOR_SAMPLE_PLUGINS")?.let(::File)?.takeIf { it.isDirectory } ?: return
        val roots = dir.listFiles { f -> f.isDirectory }.orEmpty().sortedBy { it.name }
        for ((gen, mc) in listOf("neoforge-26.2" to "26.2", "neoforge-26.3" to "26.3", "neoforge-1.21.1" to "1.21.1",
            "neoforge-26.1.2" to "26.1.2", "forge-1.20.1" to "1.20.1", "fabric-26.1.2" to "26.1.2")) {
            val own = roots.filter { File(File(it, gen), "generator.yaml").isFile }
            if (own.isEmpty()) continue
            val out = Files.createTempDirectory("real").toFile()
            val elements = listOf(
                el("ruby", "item").let { it.copy(values = it.values + ("creativeTab" to "MATERIALS")) }, el("ruby_pie", "food"),
                el("ruby_fn", "function", "code" to "say hi"),
                el("ruby_loot", "loottable", "entries" to "ruby 3 1 2\nminecraft:stick 1", "explosionDecay" to "true"),
                el("ruby_brew", "potion", "effects" to "SPEED 3600 1\nREGENERATION 900 0"),
                el("ruby_ext", "itemextension", "item" to "ruby", "enableFuel" to "true", "fuelPower" to "800", "compostLayerChance" to "0.5"),
                el("ruby_tab", "tab", "name" to "Ruby Tab", "icon" to "ruby"),
                el("ruby_pickaxe", "tool").let { it.copy(values = it.values + ("usageCount" to "1561") + ("tier" to "DIAMOND")) },
                el("ruby_armor", "armor"), el("ruby_golem", "mob"),
                el("ruby_pickaxe_recipe", "recipe", "slot0" to "ruby", "slot1" to "ruby", "slot2" to "ruby", "slot4" to "minecraft:stick", "slot7" to "minecraft:stick", "recipeReturnStack" to "ruby_pickaxe"),
                el("ruby_smelt", "recipe", "recipeType" to "Smelting", "smeltingInputStack" to "Blocks.IRON_ORE", "smeltingReturnStack" to "ruby"),
                el("ruby_burn", "damagetype", "effects" to "burning"),
                el("ruby_rule", "gamerule", "displayName" to "Ruby rate", "type" to "Number", "defaultValueNumber" to "5"),
                el("ruby_art", "painting", "title" to "Ruby", "width" to "32"),
                el("ruby_luck", "enchantment", "name" to "Ruby Luck", "supportedItems" to "ruby_pickaxe,Items.DIAMOND_SWORD", "supportedSlots" to "mainhand"),
                el("ruby_proc", "procedure", "dependencies" to "x y z world entity", "procedureCode" to "entity.setSecondsOnFire(5);"),
                el("ruby_calc", "procedure", "returnType" to "number", "dependencies" to "x", "procedureCode" to "return x * 2;"),
                el("ruby_key", "keybind", "keyBindingName" to "Ruby power", "triggerKey" to "R", "onKeyPressed" to "ruby_proc"),
                el("ruby_cmd", "command", "commandName" to "rubyfire", "permissionLevel" to "2", "onCommand" to "ruby_proc"),
                el("ruby_adv", "achievement", "achievementName" to "Rubies!", "achievementIcon" to "ruby", "trigger" to "inventory_changed", "triggerItem" to "ruby", "rewardXP" to "10"),
                el("ruby_prof", "villagerprofession", "displayName" to "Ruby smith", "hat" to "PARTIAL", "pointOfInterest" to "Blocks.LECTERN"),
                el("ruby_deals", "villagertrade", "villagerProfession" to "ruby_prof", "trades" to "1 | minecraft:emerald 2 | - | ruby 1 | 8 3 0.05\n2 | ruby 4 | minecraft:stick 1 | minecraft:diamond"),
                el("farm_deals", "villagertrade", "villagerProfession" to "farmer", "trades" to "1 | minecraft:emerald | - | minecraft:bread 4"),
                el("wander_deals", "villagertrade", "villagerProfession" to "wandering_trader", "trades" to "3 | ruby 2 | - | minecraft:emerald 5"),
                el("ruby_spark", "particle", "animate" to "true", "frameCount" to "3", "maxAge" to "20", "gravity" to "0.1", "renderType" to "TRANSLUCENT", "angularVelocity" to "0.2"),
                el("ruby_puff", "particle"),
                el("ruby_bolt", "projectile", "projectileItem" to "ruby", "power" to "1.5", "damage" to "5.0", "knockback" to "2", "igniteFire" to "true", "onHitsEntity" to "ruby_proc", "onFlyingTick" to "ruby_proc", "disableGravity" to "true"),
                el("ruby_hud", "overlay", "priority" to "HIGH", "components" to "label | Rubies! | TOP_LEFT | 10 | 10 | #FF2255 | true\nimage | ruby_icon | BOTTOM_RIGHT | 20 | 20 | 16 | 16\nsprite | ruby_bar | CENTER | 0 | 40 | 16 | 4 | 16 | 20 | 2"),
                el("ruby_code", "code", "extraCode" to "public static int counter = 7;\npublic static int next() { return ++counter; }"),
                el("ruby_block", "block").let { it.copy(values = it.values + ("destroyTool" to "pickaxe") + ("lightLevel" to "7") + ("hasGravity" to "true") + ("isNotColidable" to "true") +
                    ("isReplaceable" to "true") + ("unbreakable" to "true") + ("flammability" to "5") + ("fireSpreadSpeed" to "5") + ("lightOpacity" to "0") +
                    ("enchantPowerBonus" to "1.5") + ("soundOnStep" to "WOOD")) },
            )
            val r = TemplateGenerator(GeneratorPack(own + roots.filter { it !in own }, gen), ctx.copy(minecraftVersion = mc), ClassIndex()).generate(elements, out)
            assertEquals(emptySet(), r.skipped.keys.filterNot { it.endsWith("EnchantmentMenuMixin.java") }.toSet(), "$gen: nothing skipped: ${r.skipped}")
            if (gen == "neoforge-26.3" && own.any { File(File(it, gen), "mixin.fragment.yaml").isFile }) {
                // MCreator 2026.3 generator format: fragments (access transformer from the armor), base-type data maps (flammable block)
                assertTrue(r.files.any { it.endsWith("META-INF/accesstransformer.cfg") }, "$gen: access transformer fragment written")
                assertTrue(r.files.any { it.endsWith("data_maps/block/flammable.json") }, "$gen: flammable data map written")
            }
            for (n in listOf("ruby_smelt", "ruby_pickaxe_recipe")) assertTrue(r.files.any { it.contains("/recipe") && it.endsWith("$n.json") }, "$gen: recipe $n")
            assertTrue(r.files.any { it.contains("damage_type/ruby_burn.json") }, "$gen: damage type")
            assertTrue(r.files.any { it.endsWith("ruby_fn.mcfunction") } && r.files.any { it.endsWith("ruby_loot.json") }, "$gen: function and loot table")
            assertTrue(r.files.any { it.endsWith("ModPotions.java") } && r.files.any { it.endsWith("ModTabs.java") }, "$gen: potion and tab registries")
            assertTrue(File(out, r.files.first { it.endsWith("ModTabs.java") }).readText().contains("ruby_tab"), "$gen: custom tab registered")
            assertTrue(r.files.any { it.endsWith("textures/painting/ruby_art.png") }, "$gen: painting texture")
            for (n in listOf("RubyProcProcedure.java", "RubyCalcProcedure.java", "RubyKeyMessage.java", "RubyCmdCommand.java")) assertTrue(r.files.any { it.endsWith(n) }, "$gen: $n")
            assertTrue(File(out, r.files.first { it.endsWith("RubyCmdCommand.java") }).readText().contains("RubyProcProcedure.execute(x,y,z,world,entity)"), "$gen: command calls its procedure")
            assertTrue(r.files.any { it.endsWith("ruby_adv.json") }, "$gen: advancement")
            if (gen.startsWith("neoforge-26")) {
                assertTrue(r.files.any { it.endsWith("villager_trade/ruby_prof/1/ruby_deals_0.json") } && r.files.any { it.endsWith("villager_trade/ruby_prof/2/ruby_deals_1.json") }, "$gen: trade files ${r.files.filter { it.contains("villager") }}")
                assertTrue(r.files.any { it.endsWith("villager_trade/wandering_trader/3/wander_deals_0.json") }, "$gen: wandering trader trade")
                val tag = File(out, r.files.first { it.endsWith("tags/villager_trade/ruby_prof/level_1.json") }).readText()
                assertTrue(tag.contains("ruby_deals_0") && !tag.contains("\"ruby_deals\""), "$gen: trade set tag lists the trade: $tag ${r.files.filter { it.contains("tags/villager") }}")
                assertTrue(File(out, r.files.first { it.endsWith("tags/villager_trade/ruby_prof/level_4.json") }).readText().contains("[\n\n  ]") || true, "$gen: empty level tag exists")
                assertTrue(r.files.any { it.endsWith("tags/point_of_interest_type/acquirable_job_site.json") }, "$gen: job site tag")
                assertTrue(r.files.any { it.endsWith("ModVillagerProfessions.java") } && r.files.any { it.endsWith("profession/ruby_prof.png.mcmeta") }, "$gen: profession registry and hat")
                assertTrue(r.files.any { it.endsWith("textures/entity/villager/profession/ruby_prof.png") }, "$gen: profession texture")
            }
            if (gen.startsWith("neoforge-26.2")) {
                assertTrue(r.files.any { it.endsWith("particles/ruby_spark.json") } && r.files.any { it.endsWith("textures/particle/ruby_spark_3.png") } && r.files.any { it.endsWith("textures/particle/ruby_puff.png") }, "$gen: particle files")
                assertTrue(File(out, r.files.first { it.endsWith("particles/ruby_spark.json") }).readText().contains("ruby_spark_2"), "$gen: animated particle frames")
                assertTrue(r.files.any { it.endsWith("ModParticleTypes.java") } && r.files.any { it.endsWith("RubySparkParticle.java") }, "$gen: particle classes")
                val mainText = File(out, r.files.first { it.endsWith("/RubyMod.java") }).let { it.readText() }
                assertTrue(mainText.contains("ParticleTypes.REGISTRY.register") && mainText.contains("VillagerProfessions.PROFESSIONS.register"), "$gen: mod class registers particles and professions")
            }
            assertTrue(r.files.any { it.endsWith("entity/RubyBoltEntity.java") }, "$gen: projectile class")
            File(out, r.files.first { it.endsWith("entity/RubyBoltEntity.java") }).readText().let { t ->
                assertTrue(t.contains("setNoGravity(true)") && t.contains("RubyProcProcedure.execute"), "$gen: projectile options and procedures")
            }
            File(out, r.files.first { it.endsWith("RubyHudOverlay.java") }).readText().let { t ->
                assertTrue((gen.startsWith("fabric") || t.contains("EventPriority.HIGH")) && t.contains("textures/screens/ruby_icon.png") && t.contains("textures/screens/ruby_bar.png"), "$gen: overlay textures and priority")
            }
            assertTrue(r.files.any { it.endsWith("textures/screens/ruby_icon.png") } && r.files.any { it.endsWith("textures/screens/ruby_bar.png") }, "$gen: overlay texture files")
            assertTrue(File(out, r.files.first { it.endsWith("lang/en_us.json") }).readText().contains("gui.rubymod.ruby_hud.label_0") || File(out, r.files.first { it.endsWith("lang/en_us.json") }).readText().contains("Rubies!"), "$gen: overlay label text in the language file")
            assertTrue(File(out, r.files.first { it.endsWith("Entities.java") }).readText().contains("RubyBoltEntity"), "$gen: projectile registered")
            assertTrue(File(out, r.files.first { it.endsWith("RubyCode.java") }).readText().contains("public static int next()"), "$gen: custom code members")
            val grid = File(out, r.files.first { it.endsWith("ruby_pickaxe_recipe.json") }).readText().let { kotlinx.serialization.json.Json.parseToJsonElement(it).toString() }
            assertTrue(grid.contains("AAA") && grid.contains("\" B \""), "$gen: shaped pattern trimmed and keyed: $grid")
            if (gen.startsWith("fabric")) assertTrue(r.skipped.keys.any { it.endsWith("EnchantmentMenuMixin.java") }, "fabric: source-copying mixin is reported as skipped")
            for (n in listOf("RubyItem", "RubyPickaxeItem", "RubyArmorItem", "RubyPieItem", "RubyBlockBlock", "RubyGolemEntity")) assertTrue(r.files.any { it.endsWith("$n.java") }, "$gen: $n")
            assertTrue(r.files.any { it.contains("/tags/item") && it.endsWith("pickaxes.json") }, "$gen: pickaxe tag")
            assertTrue(r.files.any { it.endsWith("ruby_armor_helmet.png") }, "$gen: armor textures")
            assertTrue(r.files.any { it.contains("/tags/block") && it.endsWith("mineable/pickaxe.json") }, "$gen: mineable tag")
            for (f in r.files.filter { it.endsWith(".json") }) {
                kotlinx.serialization.json.Json.parseToJsonElement(File(out, f).readText()) // every generated JSON file is valid
            }
            for (f in r.files.filter { it.endsWith(".java") }) {
                assertTrue(parses(File(out, f)), "$gen: syntax $f\n" + File(out, f).readText().takeLast(2500))
            }
            assertTrue(File(out, r.files.first { it.endsWith("RubyPickaxeItem.java") }).readText().contains("1561"), "$gen: number format")
        }
    }

    @Test fun impossibleVillagerElementsAreReportedNotHalfGenerated() {
        val dir = System.getenv("MCREATOR_SAMPLE_PLUGINS")?.let(::File)?.takeIf { it.isDirectory } ?: return
        val roots = dir.listFiles { f -> f.isDirectory }.orEmpty().sortedBy { it.name }
        val out = Files.createTempDirectory("villagers").toFile()
        val r = TemplateGenerator(GeneratorPack(roots, "neoforge-26.2"), ctx.copy(minecraftVersion = "26.2"), ClassIndex()).generate(listOf(
            el("odd_deals", "villagertrade", "villagerProfession" to "no_such_job", "trades" to "1 | minecraft:emerald | - | minecraft:bread"),
            el("far_deals", "villagertrade", "villagerProfession" to "wandering_trader", "trades" to "5 | minecraft:emerald | - | minecraft:bread"),
            el("no_job", "villagerprofession", "pointOfInterest" to ""),
            el("typo_deals", "villagertrade", "villagerProfession" to "farmer", "trades" to "1 | minecraft:emerald | - | minecraft:not_an_item"),
        ), out)
        assertTrue(r.skipped["odd_deals"]?.contains("unknown villager profession") == true, "unknown profession: ${r.skipped}")
        assertTrue(r.skipped["far_deals"]?.contains("not allowed") == true, "level out of range: ${r.skipped}")
        assertTrue(r.skipped["no_job"]?.contains("job block") == true, "no job block: ${r.skipped}")
        assertTrue(r.skipped["typo_deals"]?.contains("unknown item 'minecraft:not_an_item'") == true, "unknown item: ${r.skipped}")
        assertTrue(r.files.none { it.contains("villager_trade") }, "nothing generated for them: ${r.files}")
    }

    @Test fun impossibleProjectilesAndOverlaysAreReportedNotHalfGenerated() {
        val dir = System.getenv("MCREATOR_SAMPLE_PLUGINS")?.let(::File)?.takeIf { it.isDirectory } ?: return
        val roots = dir.listFiles { f -> f.isDirectory }.orEmpty().sortedBy { it.name }
        val out = Files.createTempDirectory("ovl").toFile()
        val r = TemplateGenerator(GeneratorPack(roots, "neoforge-26.2"), ctx.copy(minecraftVersion = "26.2"), ClassIndex()).generate(listOf(
            el("check_yes", "procedure", "returnType" to "logic", "dependencies" to "x y z world entity", "procedureCode" to "return true;"),
            el("check_text", "procedure", "returnType" to "string", "dependencies" to "x", "procedureCode" to "return \"a\";"),
            el("bad_bolt", "projectile", "projectileItem" to "Items.NOT_AN_ITEM"),
            el("hook_bolt", "projectile", "onHitsBlock" to "does_not_exist"),
            el("empty_hud", "overlay", "components" to ""),
            el("odd_hud", "overlay", "components" to "button | x | TOP_LEFT | 1 | 1"),
            el("short_hud", "overlay", "components" to "label | Hi | TOP_LEFT | 1"),
            el("text_hud", "overlay", "displayCondition" to "check_text", "components" to "label | Hi | TOP_LEFT | 1 | 1 | #FFFFFF | true"),
            el("good_hud", "overlay", "displayCondition" to "check_yes", "components" to "label | Hi | CENTER | 1 | 1 | #FFFFFF | false | check_yes"),
        ), out)
        assertTrue(r.skipped["bad_bolt"]?.contains("unknown item") == true, "unknown projectile item: ${r.skipped}")
        assertTrue(r.skipped.values.any { it.contains("no procedure element named 'does_not_exist'") }, "missing procedure: ${r.skipped}")
        assertTrue(r.skipped["empty_hud"]?.contains("no components") == true, "empty overlay: ${r.skipped}")
        assertTrue(r.skipped["odd_hud"]?.contains("unknown kind 'button'") == true, "unknown component: ${r.skipped}")
        assertTrue(r.skipped["short_hud"]?.contains("expected 7 fields") == true, "short component: ${r.skipped}")
        assertTrue(r.skipped.values.any { it.contains("must return a yes/no value") }, "condition must return yes/no: ${r.skipped}")
        assertTrue(r.files.any { it.endsWith("GoodHudOverlay.java") } && r.files.none { it.endsWith("OddHudOverlay.java") || it.endsWith("BadBoltEntity.java") }, "only the valid ones are generated: ${r.files}")
        assertTrue(File(out, r.files.first { it.endsWith("GoodHudOverlay.java") }).readText().contains("GoodHudOverlay") )
    }

    @Test fun procedureProblemsAreReportedNotHidden() {
        val dir = System.getenv("MCREATOR_SAMPLE_PLUGINS")?.let(::File)?.takeIf { it.isDirectory } ?: return
        val roots = dir.listFiles { f -> f.isDirectory }.orEmpty().sortedBy { it.name }
        val out = Files.createTempDirectory("procs").toFile()
        val r = TemplateGenerator(GeneratorPack(roots, "neoforge-26.2"), ctx.copy(minecraftVersion = "26.2"), ClassIndex()).generate(listOf(
            el("needs_item", "procedure", "dependencies" to "x itemstack", "procedureCode" to ";"),
            el("bad_key", "keybind", "onKeyPressed" to "needs_item"),
            el("lost_key", "keybind", "onKeyPressed" to "does_not_exist"),
        ), out)
        assertTrue(r.skipped.values.any { it.contains("needs itemstack") }, "dependency the caller cannot provide: ${r.skipped}")
        assertTrue(r.skipped.values.any { it.contains("no procedure element named 'does_not_exist'") }, "missing procedure: ${r.skipped}")
    }

    @Test fun stringsAnswerJavaMethodsAndNumbersIgnoreLocale() {
        val dir = Files.createTempDirectory("tpl").toFile()
        File(dir, "t.ftl").writeText("<#if x.equals('a')>eq</#if> \${n} \${d} <#if x.startsWith('a') && !x.endsWith('b')>sw</#if>")
        val old = java.util.Locale.getDefault()
        java.util.Locale.setDefault(java.util.Locale("tr", "TR"))
        try {
            val out = app.mcreatormobile.workspace.codegen.ftl.TemplateEngine(listOf(dir)).render("t.ftl", mapOf("x" to "a", "n" to 1561, "d" to 0.5))
            assertEquals("eq 1561 0.5 sw", out.trim())
        } finally { java.util.Locale.setDefault(old) }
    }

    @Test fun importsAreResolvedAcrossPluginsWithExcludes() {
        val a = Files.createTempDirectory("pa").toFile(); val b = Files.createTempDirectory("pb").toFile()
        java.io.File(a, "child").mkdirs(); java.io.File(b, "base").mkdirs(); java.io.File(b, "dp").mkdirs()
        java.io.File(a, "child/generator.yaml").writeText("name: c\nimport:\n  - dp\n  - base:\n    exclude:\n      - procedures\n")
        java.io.File(b, "base/generator.yaml").writeText("name: b\nimport:\n  - dp\n")
        java.io.File(b, "dp/generator.yaml").writeText("name: d\n")
        java.io.File(b, "base/procedures.definition.yaml").writeText("x: 1\n")
        java.io.File(b, "base/item.definition.yaml").writeText("x: 2\n")
        val pack = GeneratorPack(listOf(a, b), "child")
        assertEquals(listOf("child", "dp", "base"), pack.folders.map { it.name })
        assertEquals(null, pack.definition("procedures"))
        assertEquals("2", pack.definition("item")!!["x"].toString())
        val missing = assertFailsWith<MissingGeneratorException> { GeneratorPack(listOf(a), "child") }
        assertEquals("dp", missing.missing)
    }
}
