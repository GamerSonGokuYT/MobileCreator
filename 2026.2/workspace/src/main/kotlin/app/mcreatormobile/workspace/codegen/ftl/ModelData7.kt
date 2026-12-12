package app.mcreatormobile.workspace.codegen.ftl

import app.mcreatormobile.workspace.elements.ModElement

/**
 * One block of MCreator's feature block tree. The generators ship one template per block type in their `features`
 * folder; a block's template sees its fields as `field$name`, its lists as `field_list$name`, the rendered blocks plugged
 * into it as `input$name` (with the block type in `input_id$name` and lists in `input_list$name`) and the chain of
 * blocks below it as `statement$name`.
 */
class FeatureNode(
    val type: String,
    val fields: Map<String, Any> = emptyMap(),
    val inputs: Map<String, FeatureNode> = emptyMap(),
    val inputLists: Map<String, List<FeatureNode>> = emptyMap(),
    val statements: Map<String, List<FeatureNode>> = emptyMap(),
    /** Set for the block-state leaf `_mcitemblock`. */
    val block: Any? = null,
)

/** A generation step: JSON templates print it in lower case (`underground_ores`), code templates map the upper-case key. */
class MStep(val key: String) {
    override fun toString() = key.lowercase()
    override fun equals(other: Any?) = other is MStep && other.key == key
    override fun hashCode() = key.hashCode()
}

/** Renders a [FeatureNode] tree with the generator's own `features` templates. */
class FeatureComposer(private val engine: TemplateEngine, private val base: Map<String, Any?>) {
    fun render(n: FeatureNode): String {
        val m = HashMap<String, Any?>(base)
        n.block?.let { m["block"] = it }
        for ((k, v) in n.fields) m["field$$k"] = v.toString()
        for ((k, v) in n.inputs) { m["input$$k"] = render(v); m["input_id$$k"] = v.type }
        for ((k, v) in n.inputLists) m["input_list$$k"] = v.map { render(it) }
        for ((k, v) in n.statements) m["statement$$k"] = v.joinToString("\n") { render(it) }
        // blocks whose template looks up a field or input that was not given see an empty value, like MCreator's blocks
        return engine.render("${n.type}.json.ftl", m)
    }
}

/**
 * `feature` element: something placed while the world is generated. Two kinds are offered, each built from the block tree
 * that MCreator's own editor produces for it: an ore vein (`feature_ore`) and a patch of one block (`feature_random_patch_simple`).
 */
class MFeature(
    el: ModElement, private val mappings: Mappings, ref: ModElementRef, modId: String, private val own: Set<String>, ownBiomes: Set<String>,
) : ElementData(el, ref, modId), HasProblem {
    override fun getName(): String = s("displayName").ifBlank { el.name }
    val kind: String = s("featureKind", "Ore")
    val generationStep = MStep(s("generationStep", "UNDERGROUND_ORES").ifBlank { "UNDERGROUND_ORES" })
    val restrictionBiomes: List<String> = biomeIds(s("restrictionBiomes"), modId, ownBiomes)
    val generateCondition = procedureReturning("generateCondition", el.name, "logic", "x", "y", "z", "world")
    fun hasGenerationConditions() = generateCondition.getName() != null
    fun hasConfiguredFeature() = true
    fun hasPlacedFeature() = true

    var featuretype = ""; private set
    var configurationcode = ""; private set
    var placementcode = ""; private set

    private val oreBlock = mappedBlock(s("oreBlock", "Blocks.IRON_ORE"), mappings, own)
    private val patchBlock = mappedBlock(s("patchBlock", "Blocks.POPPY"), mappings, own)
    private val oreSize = i("oreSize", 9)
    private val veins = i("veinsPerChunk", 10)
    private val minY = i("oreMinHeight", -64)
    private val maxY = i("oreMaxHeight", 64)
    private val airDiscard = d("discardOnAirChance", 0.0)
    private val replaces = s("replaceTarget", "stone")
    private val tries = i("patchTries", 32)
    private val spreadXZ = i("patchSpreadXZ", 7)
    private val spreadY = i("patchSpreadY", 3)
    private val rarity = i("patchRarity", 0)
    private val perChunk = i("patchPerChunk", 1)
    private val condition = s("patchCondition", "Air only")
    private val heightmap = s("patchHeightmap", "MOTION_BLOCKING")

    override fun problem(): String? {
        val blk = if (kind == "Ore") oreBlock else patchBlock
        if (blk.isEmpty()) return "the feature needs a block to place"
        unknownBlock(listOf(blk))?.let { return "unknown block '$it' (use Blocks.NAME, minecraft:name or one of your block names)" }
        if (kind == "Ore" && minY > maxY) return "the lowest ore height ($minY) is above the highest ($maxY)"
        return null
    }

    private fun f(type: String, vararg fields: Pair<String, Any>, inputs: Map<String, FeatureNode> = emptyMap(), lists: Map<String, List<FeatureNode>> = emptyMap(), statements: Map<String, List<FeatureNode>> = emptyMap()) =
        FeatureNode(type, mapOf(*fields), inputs, lists, statements)
    private fun blockState(b: MRecipeItem) = FeatureNode("_mcitemblock", block = MMappedBlock(b.getUnmappedValue(), mappings, own))
    private fun int(v: Int) = f("int_provider_constant", "value" to v)
    private fun anchor(v: Int) = f("vertical_anchor_absolute", "value" to v)

    /** Builds the block tree and renders it with the generator's templates. */
    fun compose(composer: FeatureComposer) {
        val placement = ArrayList<FeatureNode>()
        val root: FeatureNode
        if (kind == "Ore") {
            fun target(rule: FeatureNode) = f("ore_target", inputs = mapOf("target" to rule, "state" to blockState(oreBlock)))
            val targets = when (replaces) {
                "deepslate" -> listOf(target(f("rule_test_tag_match", "tag" to "minecraft:deepslate_ore_replaceables")))
                "stone and deepslate" -> listOf(target(f("rule_test_tag_match", "tag" to "minecraft:stone_ore_replaceables")), target(f("rule_test_tag_match", "tag" to "minecraft:deepslate_ore_replaceables")))
                "netherrack" -> listOf(target(f("rule_test_tag_match", "tag" to "minecraft:base_stone_nether")))
                "end stone" -> listOf(target(f("rule_test_block_match", "block" to "Blocks.END_STONE")))
                else -> listOf(target(f("rule_test_tag_match", "tag" to "minecraft:stone_ore_replaceables")))
            }
            root = f("feature_ore", "size" to oreSize, "discardOnAirChance" to airDiscard, lists = mapOf("target" to targets))
            placement += f("placement_count", inputs = mapOf("count" to int(veins)))
            placement += f("placement_in_square")
            placement += f("placement_height_range", inputs = mapOf("height" to f("height_provider_uniform", inputs = mapOf("min" to anchor(minY), "max" to anchor(maxY)))))
        } else {
            val cond = when (condition) { "Anywhere" -> "block_predicate_true"; "Replaceable" -> "block_predicate_replaceable"; else -> "block_predicate_is_air" }
            root = f("feature_random_patch_simple", "tries" to tries, "xzSpread" to spreadXZ, "ySpread" to spreadY, "schedule_tick" to "FALSE",
                inputs = mapOf("block" to blockState(patchBlock), "condition" to f(cond, "x" to 0, "y" to 0, "z" to 0)))
            if (perChunk > 1) placement += f("placement_count", inputs = mapOf("count" to int(perChunk)))
            if (rarity > 1) placement += f("placement_rarity", "rarity" to rarity)
            placement += f("placement_in_square")
            placement += f("placement_heightmap", "heightmap" to heightmap)
        }
        placement += f("placement_biome_filter")
        featuretype = root.type
        configurationcode = composer.render(root)
        placementcode = placement.joinToString("\n") { composer.render(it) }
    }
}
