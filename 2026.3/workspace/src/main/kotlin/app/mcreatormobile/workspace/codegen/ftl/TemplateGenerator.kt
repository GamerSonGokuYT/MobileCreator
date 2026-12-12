package app.mcreatormobile.workspace.codegen.ftl

import app.mcreatormobile.workspace.codegen.GenSync
import app.mcreatormobile.workspace.codegen.CodeGenException
import app.mcreatormobile.workspace.codegen.GenContext
import app.mcreatormobile.workspace.codegen.GenResult
import app.mcreatormobile.workspace.codegen.MissingGeneratorException
import app.mcreatormobile.workspace.codegen.PlaceholderPng
import app.mcreatormobile.workspace.textures.TextureSlots
import app.mcreatormobile.workspace.textures.TextureStore
import app.mcreatormobile.workspace.codegen.UnsupportedFeatureException
import app.mcreatormobile.workspace.elements.ModElement
import app.mcreatormobile.workspace.procedures.GlobalVarInfo
import app.mcreatormobile.workspace.procedures.ProcedureScripts
import java.io.File

/**
 * A generator folder together with the generators it imports (e.g. fabric-26.1.2 -> datapack-26.1.x + neoforge-26.1.2).
 * Imports are looked up in every plugin directory in [roots] (the generator's own plugin first), because MCreator
 * generators commonly import generators that ship in a different plugin ZIP.
 */
class GeneratorPack(val roots: List<File>, val id: String) {
    constructor(pluginDir: File, id: String) : this(listOf(pluginDir), id)

    val folders: List<File>
    val config: Map<String, Any?>
    /** `import:` entries may carry `exclude:` lists (e.g. procedures, triggers); excluded parts of that folder are ignored. */
    private val excluded = HashMap<File, Set<String>>()

    private fun locate(name: String): File? = roots.map { File(it, name) }.firstOrNull { File(it, "generator.yaml").isFile }

    init {
        val order = ArrayList<File>()
        fun visit(name: String, exclude: Set<String>) {
            val dir = locate(name) ?: throw MissingGeneratorException(name, order.lastOrNull()?.name ?: id)
            if (order.any { it == dir }) return
            order += dir
            excluded[dir] = exclude
            val imports = (Yaml.parse(File(dir, "generator.yaml").readText()) as? Map<*, *>)?.get("import") as? List<*>
            imports.orEmpty().forEach { entry ->
                when (entry) {
                    is Map<*, *> -> entry.entries.forEach { (k, v) ->
                        val ex = ((v as? Map<*, *>)?.get("exclude") as? List<*>).orEmpty().map { it.toString() }.toSet()
                        // `- name:` followed by a sibling `exclude:` parses as {name: null, exclude: [...]}
                        if (k.toString() != "exclude") visit(k.toString(), ex + (entry["exclude"] as? List<*>).orEmpty().map { it.toString() })
                    }
                    else -> visit(entry.toString(), emptySet())
                }
            }
        }
        visit(id, emptySet())
        folders = order
        config = Yaml.parse(File(order.first(), "generator.yaml").readText()) as? Map<String, Any?> ?: emptyMap()
    }

    /** Folder of the generator this pack was built for. */
    val primary: File get() = folders.first()

    val templateRoots: List<File> get() = folders.flatMap { listOf(File(it, "templates"), File(it, "utils"), File(it, "aitasks"), it) }
    val mappingDirs: List<File> get() = folders.map { File(it, "mappings") }
    private fun skipped(dir: File, name: String) = name in excluded[dir].orEmpty()

    fun common(base: String): Map<String, Any?>? =
        folders.filter { !skipped(it, base) }.map { File(it, "common.$base.yaml") }.firstOrNull { it.isFile }
            ?.let { Yaml.parse(it.readText()) as? Map<String, Any?> }

    /** Element definitions this generator (and the generators it imports) provides, e.g. `item`, `block`, `livingentity`. */
    fun definitionNames(): Set<String> = folders.flatMap { dir ->
        dir.listFiles { f -> f.name.endsWith(".definition.yaml") }.orEmpty().map { it.name.removeSuffix(".definition.yaml") }.filter { !skipped(dir, it) }
    }.toSortedSet()

    /**
     * Element types this generator cannot write, with the reason: its definition lists a template the package does not
     * contain, or (Fabric 1.21 and newer) it needs a copy of Minecraft's own source. They are not offered and not generated.
     */
    fun unsupportedTypes(): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        fun templateNames(def: Map<String, Any?>): List<String> =
            listOf("templates", "list_templates").flatMap { key ->
                (def[key] as? List<*>).orEmpty().flatMap { t ->
                    val m = t as? Map<*, *> ?: return@flatMap emptyList<String>()
                    // a template under a condition may legitimately be absent (the condition keeps it from being used)
                    if (m["condition"] != null || m["condition_any"] != null) return@flatMap emptyList<String>()
                    listOfNotNull(m["template"]?.toString()) + (m["forEach"] as? List<*>).orEmpty().mapNotNull { (it as? Map<*, *>)?.get("template")?.toString() }
                }
            }
        for (name in definitionNames()) {
            val def = definition(name) ?: continue
            val missing = templateNames(def).firstOrNull { t -> folders.none { File(it, "templates/$t").isFile } }
            if (missing != null) out[name] = "this generator does not contain its own template '$missing'"
        }
        if (id.startsWith("fabric") && definitionNames().contains("fluid")) {
            val v = id.substringAfter('-').split('.').mapNotNull { it.toIntOrNull() }
            if (v.getOrElse(0) { 0 } >= 26 || (v.getOrElse(0) { 0 } == 1 && v.getOrElse(1) { 0 } >= 21)) out["fluid"] = "fluids on this Fabric version need a copy of Minecraft's source code, which this app cannot provide"
        }
        return out
    }

    /** What the element picker offers: the generator's definitions minus the types it cannot write. */
    fun usableDefinitionNames(): Set<String> = definitionNames() - unsupportedTypes().keys

    fun definition(type: String): Map<String, Any?>? =
        folders.filter { !skipped(it, type) }.map { File(it, "$type.definition.yaml") }.firstOrNull { it.isFile }
            ?.let { Yaml.parse(it.readText()) as? Map<String, Any?> }
}

/** A mod element as templates reach it through `w.getElementsOfType(...)` / `getModElementByName(...)`: its registry names and its data. */
class ModElementHandle(private val data: Any, private val ref: ModElementRef? = null) {
    fun getGeneratableElement(): Any = data
    fun getModElement(): Any? = ref
    fun getType(): Any? = ref?.getType()
    fun getName() = ref?.getName()
    fun getRegistryName() = ref?.getRegistryName()
    fun getRegistryNameUpper() = ref?.getRegistryNameUpper()
    /** Metadata is only set by MCreator's own editors (for example a feature built from an NBT structure); none is set here. */
    fun getMetadata(key: String): Any? = null
    fun getTypeString() = ref?.getTypeString()
}

/** `w` in templates. Holds the generatable elements of the workspace. */
class WorkspaceModel(
    private val byType: Map<String, List<Any>>,
    private val tabMap: Map<String, List<Any>> = emptyMap(),
    private val byName: Map<String, Any> = emptyMap(),
    private val mappings: Mappings? = null,
    private val modId: String = "",
    /** The mod's sound events (`sound` elements). */
    val sounds: List<Any> = emptyList(),
    /** The mod's Java entity models (`javamodel` elements). */
    val javaModels: List<Any> = emptyList(),
    /** The mod's global variables (`variable` elements). */
    val variables: List<MVariable> = emptyList(),
) {
    /** `w.hasProcedure(x)`: true when a procedure is selected. */
    fun hasProcedure(p: Any?): Boolean = ((p as? Wrapped)?.wrappedObject ?: p).let { (it as? Procedure)?.getName() }.isNullOrBlank().not()
    /** `w.resolveModNamespace("x")`: a name without a namespace belongs to this mod. */
    fun resolveModNamespace(name: String?): String = name.orEmpty().let { if (it.isEmpty() || ':' in it) it else "$modId:$it" }
    /** `w.itemBlock("Blocks.SAND#1")`: a vanilla block as an item/block reference. */
    fun itemBlock(b: MMappedBlock): Any = b
    fun itemBlock(raw: String): Any = MMappedBlock(raw, mappings ?: error("no mappings loaded"), emptySet())
    /** `w.getWorkspace().getModElementByName(n).getGeneratableElement()` as the tab template uses it. */
    fun getWorkspace(): Any = this
    private fun refOf(d: Any): ModElementRef? = (d as? MItem)?.getModElement() ?: (d as? MTool)?.getModElement() ?: (d as? MArmor)?.getModElement() ?: (d as? MBlock)?.getModElement() ?: (d as? MLivingEntity)?.getModElement() ?: (d as? ElementData)?.getModElement()
    fun getModElementByName(name: String): Any? = byName[name]?.let { ModElementHandle(it, refOf(it)) }
    fun getGElementsOfType(type: String): List<Any> = byType[type].orEmpty()
    fun elementTypes(): Set<String> = byType.keys
    fun hasElementsOfType(type: String) = byType[type].orEmpty().isNotEmpty()
    fun hasSounds() = sounds.isNotEmpty()
    fun hasVariables() = variables.isNotEmpty()
    fun hasModElement(name: Any?): Boolean = byName.containsKey(name.toString())
    fun hasVariablesOfScope(scope: Any?) = variables.any { it.getScope().name() == scope.toString() }
    fun filterBrokenReferences(list: Any?): Any? = list
    fun getCreativeTabMap(): Map<String, List<Any>> = tabMap
    fun hasItemsInTabs() = tabMap.values.any { it.isNotEmpty() }
    fun hasJavaModels() = javaModels.isNotEmpty()
    fun hasElementsOfBaseType(base: String) = false
    fun getModElements(): List<Any> = emptyList()
    fun getElementsOfType(type: String): List<Any> = byType[type].orEmpty().map { d -> ModElementHandle(d, refOf(d)) }
    fun getTabs(): List<Any> = emptyList()
}

/** Resolves bare condition names (`isFood`, `hasInventory()`), `a %= b`, `a #= 1` and `${freemarker}` conditions. */
class Conditions(private val engine: TemplateEngine) {
    fun matches(condition: Any?, target: Any, model: Map<String, Any?>): Boolean = when (condition) {
        null -> true
        is List<*> -> condition.all { matches(it, target, model) }
        else -> single(condition.toString().trim(), target, model)
    }

    fun matchesAny(any: Any?, target: Any, model: Map<String, Any?>): Boolean =
        (any as? List<*>)?.any { matches(it, target, model) } ?: true

    private fun single(c: String, target: Any, model: Map<String, Any?>): Boolean {
        if (c.startsWith("\${") && c.endsWith("}")) return engine.evaluateBoolean(c.substring(2, c.length - 1), model)
        if (c.startsWith("!")) return !single(c.substring(1).trim(), target, model)
        Regex("^(\\w+)(?:\\(\\))?\\s*([%#])(\\??)=\\s*(.*)$").find(c)?.let { m ->
            val v = lenient(target, m.groupValues[1])
            val wanted = m.groupValues[4].trim()
            val options = if (m.groupValues[3] == "?") wanted.split(',').map { it.trim() } else listOf(wanted)
            return if (m.groupValues[2] == "%") v.toString() in options
            else (v as? Number)?.toDouble()?.let { n -> options.any { it.toDoubleOrNull() == n } } ?: false
        }
        return lenient(target, c.removeSuffix("()")) == true
    }

    /** Properties the data models do not have (features not modelled yet); a condition on them is false. */
    val unmodelled = java.util.TreeSet<String>()

    private fun lenient(target: Any, name: String): Any? = try { read(target, name) } catch (e: CodeGenException) {
        unmodelled += "${target.javaClass.simpleName}.$name"; null
    }

    fun read(target: Any, name: String): Any? {
        val cls = target.javaClass
        runCatching { cls.getField(name) }.getOrNull()?.let { return it.get(target) }
        for (n in listOf(name, "get" + name.replaceFirstChar(Char::uppercaseChar), "is" + name.replaceFirstChar(Char::uppercaseChar))) {
            cls.methods.firstOrNull { it.name == n && it.parameterCount == 0 }?.let { return it.invoke(target) }
        }
        throw CodeGenException("Condition refers to unknown property '$name' of ${cls.simpleName}")
    }
}

/**
 * Generates a workspace by running the generator plugin's own FreeMarker templates, in the way the generator's
 * `generator.yaml` and `*.definition.yaml` files describe. Element types without a data model are reported, not faked.
 */
class TemplateGenerator(
    private val pack: GeneratorPack, private val ctx: GenContext, private val classIndex: ClassIndex? = null,
    /** Textures the user drew or imported; any texture not found here becomes a flat-colour placeholder. */
    private val textures: TextureStore? = null,
    /** The `.ogg` files the user imported; a sound element that lists a file not found here is reported and left out. */
    private val sounds: app.mcreatormobile.workspace.sounds.SoundStore? = null,
) {
    val mappings = Mappings.load(pack.mappingDirs).also { it.modId = ctx.modId }
    private val engine = TemplateEngine.shared(pack.templateRoots)
    private val conditions = Conditions(engine)
    /** The feature block templates include helpers by bare name, so they get their own template roots. */
    private val procedureEngine by lazy { TemplateEngine.shared(pack.folders.flatMap { listOf(File(it, "procedures"), File(it, "utils"), File(it, "procedures/utils")) }) }
    private val featureEngine = TemplateEngine.shared(pack.folders.flatMap { listOf(File(it, "features"), File(it, "utils")) })

    fun supportedTypes() = SUPPORTED_TYPES

    companion object {
        private val NATIVE_TYPES = setOf("sound", "tag", "javamodel", "javaanimation", "variable")
        private val TRIGGER_KEY = Regex("\"([a-z]+)\"\\s*:\\s*\"")
        /** Global triggers a generator offers: the file names in its triggers folder. */
        fun triggerNames(folders: List<File>): List<String> = folders.flatMap { f -> File(f, "triggers").listFiles { x -> x.name.endsWith(".java.ftl") }.orEmpty().map { it.name.removeSuffix(".java.ftl") } }.distinct().sorted()
        val SUPPORTED_TYPES = setOf("item", "food", "tool", "armor", "block", "mob", "recipe", "damagetype", "gamerule", "painting", "enchantment", "function", "loottable", "potion", "itemextension", "tab", "procedure", "keybind", "command", "achievement", "villagerprofession", "villagertrade", "particle", "code", "projectile", "overlay", "plant", "fluid", "biome", "dimension", "feature", "structure", "gui", "armortrim", "bannerpattern", "attribute", "potioneffect", "specialentity")
        /** Generator element type -> definition file / workspace type name used by the templates. */
        /** Types whose template failures are reported per file instead of aborting the build. */
        private val SOFT_TYPES = setOf("recipe", "damagetype", "gamerule", "painting", "enchantment", "function", "loottable", "potion", "itemextension", "tab", "procedure", "keybind", "command", "achievement", "villagerprofession", "villagertrade", "particle", "code", "projectile", "overlay", "plant", "fluid", "biome", "dimension", "feature", "structure", "gui", "armortrim", "bannerpattern", "attribute", "potioneffect", "specialentity")
        private fun definitionOf(type: String) = when (type) { "food" -> "item"; "mob" -> "livingentity"; else -> type }
    }

    private var baseModelCache: Map<String, Any?>? = null

    private class Gen(val el: ModElement, val data: Any, val def: String)

    /**
     * Generates the workspace. An element whose own templates need something this device cannot provide (for example a
     * Fabric fluid that copies vanilla source code) is reported and left out of the whole mod, because a mod missing one
     * of that element's classes would not compile; the others are generated again without it.
     */
    /**
     * Writes the elements' code into [projectDir]. It is first written to a staging folder and then synced, so files whose
     * content did not change keep their time and Gradle recompiles only what changed.
     */
    fun generate(elements: List<ModElement>, projectDir: File): GenResult {
        val stage = File(projectDir, ".mcm-stage")
        try {
            val r = generateStaged(elements, stage)
            return r.copy(sync = GenSync.apply(stage, projectDir))
        } finally { stage.deleteRecursively() }
    }

    private fun generateStaged(elements: List<ModElement>, projectDir: File): GenResult {
        val dropped = LinkedHashMap<String, String>()
        repeat(elements.size + 1) {
            val unsupported = LinkedHashMap<String, String>()
            projectDir.deleteRecursively(); projectDir.mkdirs()
            val r = generateOnce(elements.filter { it.name !in dropped }, projectDir, unsupported)
            val fresh = unsupported.filterKeys { it !in dropped }
            if (fresh.isEmpty()) return r.copy(skipped = r.skipped + dropped)
            dropped += fresh
        }
        throw CodeGenException("could not leave out the elements this device cannot generate: ${dropped.keys}")
    }

    private fun generateOnce(elements: List<ModElement>, projectDir: File, unsupportedElements: MutableMap<String, String>): GenResult {
        val src = File(projectDir, "src")
        if (src.exists()) src.deleteRecursively()
        val files = ArrayList<String>()
        val skipped = LinkedHashMap<String, String>()
        val placeholders = ArrayList<String>()

        // Loot tables made in the visual editor are written natively (multiple pools, conditions, functions, per-version format).
        val unsupportedByPack = pack.unsupportedTypes()
        val nativeLoot = elements.filter { it.typeId == "loottable" && it.values["lootSpec"].orEmpty().isNotBlank() }
        val nativeOther = elements.filter { it.typeId in NATIVE_TYPES }
        // model classes must be known before mobs are checked against them
        val javaModels = ArrayList<MJavaModel>()
        for (el in nativeOther.filter { it.typeId == "javamodel" }) {
            val (m, why) = JavaModelSpec.parseModel(el.name, el.values)
            if (m != null) javaModels += m else skipped[el.name] = why ?: "invalid model"
        }
        javaModels.groupBy { it.getReadableName() }.filter { it.value.size > 1 }.keys.forEach { n -> javaModels.removeAll { it.getReadableName() == n }; skipped["model $n"] = "two model elements define the class '$n'" }
        JavaModelSpec.known = javaModels.map { it.getReadableName() }.toSet()
        val variables = ArrayList<MVariable>()
        for (el in nativeOther.filter { it.typeId == "variable" }) {
            val (v, why) = VariableSpec.parse(el.name, el.values, pack.folders)
            if (v != null) variables += v else skipped[el.name] = why ?: "invalid variable"
        }
        JavaModelSpec.packageName = ctx.packageName
        JavaModelSpec.animations = nativeOther.filter { it.typeId == "javaanimation" }.mapNotNull { el ->
            JavaModelSpec.parseAnimation(el.values).first?.let { (cls, code) -> el.name to (cls to JavaModelSpec.definitionsOf(code)) }
        }.toMap()
        val supported = elements.filter { it !in nativeLoot && it !in nativeOther && it.typeId in supportedTypes() && pack.definition(definitionOf(it.typeId)) != null && definitionOf(it.typeId) !in unsupportedByPack }
        elements.filter { it !in supported && it !in nativeLoot && it !in nativeOther }.forEach {
            skipped[it.name] = if (it.typeId !in supportedTypes()) "element type '${it.typeId}' has no data model yet"
                else pack.unsupportedTypes()[definitionOf(it.typeId)]?.let { why -> "not supported by ${pack.id}: $why" } ?: "generator ${pack.id} has no ${definitionOf(it.typeId)} definition"
        }

        val own = elements.map { it.name }.toSet()
        // procedures first: other elements look their procedure slots up while their model is built
        val procData = supported.filter { it.typeId == "procedure" }.associate { it.name to MProcedure(it, ModElementRef(it.name, "procedure"), ctx.modId) }
        procData.values.forEach { p -> if (p.trigger != "none") p.triggerProvides = triggerFile(p.trigger)?.let { f -> TRIGGER_KEY.findAll(f.readText()).map { it.groupValues[1] }.toSet() } }
        ProcedureScripts.globals = variables.associate { v -> v.getName() to GlobalVarInfo(v.getType().getName(), v.getScope().name(), v.getType().getScopeDefinition(null, v.getScope().name())["get"].orEmpty(), v.getType().getScopeDefinition(null, v.getScope().name())["set"].orEmpty()) }
        val procScripts = ProcedureScripts.prepare(procData, own, { t -> pack.folders.any { File(it, "procedures/$t.java.ftl").isFile } })
        val procedureTable = ProcedureTable(procData.filter { it.value.problem() == null }, procData.filter { it.value.problem() != null }.mapValues { it.value.problem()!! })
        ProcedureTable.current = procedureTable
        val ownBiomes = elements.filter { it.typeId == "biome" }.map { it.name }.toSet()
        val ownMobs = elements.filter { it.typeId == "mob" }.map { it.name }.toSet()
        val ownParticles = elements.filter { it.typeId == "particle" }.map { it.name }.toSet()
        val ownFeatures = elements.filter { it.typeId == "feature" }.map { it.name }.toSet()
        val ownProfessions = elements.filter { it.typeId == "villagerprofession" }.map { it.name }.toSet()
        val allModels = supported.map { el ->
            val ref = ModElementRef(el.name, definitionOf(el.typeId))
            Gen(el, (when (el.typeId) {
                "recipe" -> MRecipe(el, mappings, ref, ctx.modId, own); "damagetype" -> MDamageType(el, ref, ctx.modId)
                "gamerule" -> MGameRule(el, ref, ctx.modId); "painting" -> MPainting(el, ref, ctx.modId)
                "enchantment" -> MEnchantment(el, mappings, ref, ctx.modId, own)
                "function" -> MFunction(el, ref, ctx.modId); "loottable" -> MLootTable(el, mappings, ref, ctx.modId, own)
                "potion" -> MPotion(el, mappings, ref, ctx.modId); "itemextension" -> MItemExtension(el, mappings, ref, ctx.modId, own)
                "tab" -> MTab(el, mappings, ref, ctx.modId, own)
                "armortrim" -> MArmorTrim(el, mappings, ref, ctx.modId, own); "bannerpattern" -> MBannerPattern(el, ref, ctx.modId)
                "attribute" -> MAttribute(el, mappings, ref, ctx.modId, own); "potioneffect" -> MMobEffect(el, ref, ctx.modId)
                "specialentity" -> MSpecialEntity(el, ref, ctx.modId)
                "procedure" -> procData[el.name] ?: MProcedure(el, ref, ctx.modId); "keybind" -> MKeyBind(el, ref, ctx.modId)
                "command" -> MCommand(el, ref, ctx.modId); "achievement" -> MAchievement(el, mappings, ref, ctx.modId, own)
                "villagerprofession" -> MVillagerProfession(el, mappings, ref, ctx.modId, own)
                "villagertrade" -> MVillagerTrade(el, mappings, ref, ctx.modId, own, ownProfessions)
                "particle" -> MParticle(el, ref, ctx.modId); "code" -> MCode(el, ref, ctx.modId)
                "projectile" -> MProjectile(el, mappings, ref, ctx.modId, own); "overlay" -> MOverlay(el, ref, ctx.modId)
                "plant" -> MPlant(el, mappings, ref, ctx.modId, own, ownBiomes, ownFeatures); "fluid" -> MFluid(el, mappings, ref, ctx.modId)
                "dimension" -> MDimension(el, mappings, ref, ctx.modId, own, ownBiomes)
                "feature" -> MFeature(el, mappings, ref, ctx.modId, own, ownBiomes)
                "gui" -> MGui(el, mappings, ref, ctx.modId, own)
                "structure" -> MStructure(el, mappings, ref, ctx.modId, own, ownBiomes, ctx.minecraftVersion)
                "biome" -> MBiome(el, mappings, ref, ctx.modId, own, ownMobs, ownParticles)
                "tool" -> MTool(el, ref, ctx.modId); "armor" -> MArmor(el, mappings, ref, ctx.modId); "block" -> MBlock(el, mappings, ref, ctx.modId, own, multipartSupported); "mob" -> MLivingEntity(el, mappings, ref, ctx.modId); else -> MItem(el, mappings, ref, ctx.modId) }).also { ref.generatable = it }, definitionOf(el.typeId))
        }
        // elements that can say up front they cannot be generated are reported and left out, not half-generated
        val models = allModels.filter { g -> ((g.data as? HasProblem)?.problem()?.also { skipped[g.el.name] = it }) == null }
        procedureTable.problems.forEach { (k, v) -> skipped[k] = v }
        models.forEach { g -> (g.data as? MDimension)?.portalNote()?.let { skipped["${g.el.name} (portal)"] = it } }
        val (tabMap, tabProblems) = creativeTabs(models.map { it.el })
        tabProblems.forEach { (k, v) -> skipped[k] = v }
        TabLookup.mappings = mappings
        TabLookup.keys = tabMap.flatMap { (key, refs) -> refs.mapNotNull { r -> (r as? MRecipeItem)?.getUnmappedValue()?.removePrefix("CUSTOM:")?.substringBefore('.')?.let { it to key } } }.toMap()
        // sounds and tags are not element models: they are checked here and written natively below
        val soundEvents = ArrayList<MSoundEvent>()
        for (el in nativeOther.filter { it.typeId == "sound" }) {
            val (ev, why) = SoundSpec.parse(el.name, el.values) { sounds?.has(it) == true }
            if (ev != null) soundEvents += ev else skipped[el.name] = why ?: "invalid sound"
        }
        soundEvents.groupBy { it.getName() }.filter { it.value.size > 1 }.keys.forEach { n -> soundEvents.removeAll { it.getName() == n }; skipped["sound $n"] = "two sound elements use the name '$n'" }
        val customTags = LinkedHashMap<String, TagSpec.Result>()
        for (el in nativeOther.filter { it.typeId == "tag" }) {
            val (t, why) = TagSpec.parse(el.name, el.values, ctx.modId, own)
            if (t == null) skipped[el.name] = why ?: "invalid tag" else if (customTags.put(t.key, t) != null) skipped[el.name] = "another tag element writes the same tag '${t.key}'"
        }
        val w = WorkspaceModel(models.groupBy { it.def }.mapValues { (_, v) -> v.map { it.data } }, tabMap, models.flatMap { listOf(it.el.name to it.data, ModElementRef(it.el.name, it.def).getName() to it.data) }.toMap(), mappings, ctx.modId, soundEvents, javaModels, variables)
        val notesOut: MutableMap<String, String> = LinkedHashMap()
        val base = baseModel(w, elements.filter { it.typeId == "block" || it.typeId == "plant" || it.typeId == "fluid" }.map { it.name }.toSet(), models)
        baseModelCache = base
        ProcedureScripts.compose(procData, procScripts, base, procedureEngine, own, { t -> pack.folders.any { File(it, "procedures/$t.java.ftl").isFile } }, skipped, notesOut)
        val composer = FeatureComposer(featureEngine, base)
        models.forEach { g -> (g.data as? MFeature)?.let { f -> try { f.compose(composer) } catch (e: Exception) { skipped[g.el.name] = "feature template failed: " + (e.message ?: e.toString()).lineSequence().filter { it.isNotBlank() }.take(3).joinToString(" | ").take(400) } } }

        fun emit(path: String, writer: Any? = null, soft: Boolean = false, element: String? = null, text: () -> String) {
            val body = try { text() } catch (e: Exception) {
                // A template that needs a capability this device lacks (e.g. copying Minecraft's source) is skipped, not fatal.
                val chain = generateSequence<Throwable>(e) { it.cause ?: (it as? java.lang.reflect.InvocationTargetException)?.targetException }
                val unsupported = chain.filterIsInstance<UnsupportedFeatureException>().firstOrNull()
                // a template that reads a model property this app does not provide (older or differently built generators) means the
                // element cannot be written with that generator: it is reported and left out instead of stopping the whole build
                val missing = chain.filterIsInstance<freemarker.template.TemplateException>().firstOrNull()
                if (unsupported == null && missing == null && !soft) throw e
                if (unsupported != null && element != null) unsupportedElements[element] = unsupported.message ?: "needs a capability this device does not have"
                else if (missing != null && element != null) unsupportedElements[element] = "the generator ${pack.id} has a template this app cannot fill for this element, so it cannot be generated with this generator: " + (missing.message ?: "").lineSequence().filter { it.isNotBlank() }.take(2).joinToString(" ").take(220)
                val notFound = chain.filterIsInstance<freemarker.template.TemplateNotFoundException>().firstOrNull()
                if (notFound != null && unsupported == null) { if (element != null) unsupportedElements[element] = "the generator ${pack.id} does not contain the template '${notFound.templateName}' that its own definition lists"; skipped[path] = "the generator package is missing the template '${notFound.templateName}'"; return }
                skipped[path] = unsupported?.message ?: ("template failed: " + (e.message ?: e.toString()).lineSequence().filter { it.isNotBlank() }.take(3).joinToString(" | ").take(400)); return
            }
            val f = File(projectDir, path); f.parentFile.mkdirs()
            f.writeText(if (writer == "json") JsonWriter.pretty(body) else body); files += path
        }

        // base templates
        for (t in pack.config["base_templates"] as? List<*> ?: emptyList<Any>()) {
            t as Map<*, *>
            if (!conditions.matches(t["condition"], w, base) || !conditions.matchesAny(t["condition_any"], w, base)) continue
            emit(resolvePath(t["name"].toString(), null), t["writer"]) { engine.render(t["template"].toString(), base) }
        }

        // 2026.3 fragment files (accesstransformer.cfg, mixins json): written when some element contributed a fragment of that type
        if (newStyle) {
            val frag = base["fragments"] as? Map<*, *> ?: emptyMap<Any, Any>()
            for (dir in pack.folders) for (ff in dir.listFiles { f -> f.name.endsWith(".fragment.yaml") }.orEmpty().sortedBy { it.name }) {
                if ((frag[ff.name.removeSuffix(".fragment.yaml")] as? List<*>).orEmpty().isEmpty()) continue
                for (t in (Yaml.parse(ff.readText()) as? Map<*, *>)?.get("templates") as? List<*> ?: emptyList<Any>()) {
                    t as Map<*, *>
                    if (!conditions.matches(t["condition"], w, base) || !conditions.matchesAny(t["condition_any"], w, base)) continue
                    emit(resolvePath(t["name"].toString(), null), t["writer"]) { engine.render(t["template"].toString(), base) }
                }
            }
        }

        // per-element templates
        for (g in models) {
            if (g.data is MProcedure && g.data.problem() != null) continue
            val def = pack.definition(g.def) ?: throw CodeGenException("No ${g.def}.definition.yaml in generator ${pack.id}")
            val model = base + elementVars(g.el.name) + mapOf("data" to g.data) + aiModel(g.data) + extraVars(g.data, base)
            for (t in def["templates"] as? List<*> ?: emptyList<Any>()) {
                t as Map<*, *>
                if (!conditions.matches(t["condition"], g.data, model) || !conditions.matchesAny(t["condition_any"], g.data, model)) continue
                val tpl = t["template"].toString()
                if (g.data is MDimension && (tpl.endsWith("dimension/portalshape.java.ftl") || tpl.endsWith("dimension/teleporter.java.ftl"))) continue
                if (g.data is MDimension && tpl.endsWith("dimension/blockportal.java.ftl")) {
                    emit(resolvePath(t["name"].toString(), g.el.name, g.data), t["writer"], soft = false, element = g.el.name) {
                        PortalJava.block(PortalJava.Params(ctx.packageName, g.el.name, ctx.modId, g.el.name, javaModName(ctx.modId) + "Blocks", g.el.name.uppercase(),
                            g.data.portalFrameId(), g.data.portalLuminance, g.data.portalParticles, g.data.portalSoundId, ctx.minecraftVersion.startsWith("26")))
                    }
                    continue
                }
                emit(resolvePath(t["name"].toString(), g.el.name, g.data), t["writer"], soft = g.def in SOFT_TYPES, element = g.el.name) {
                    val out = engine.render(t["template"].toString(), model + templateVariables(t["variables"]))
                    if (g.data is MCode) g.data.applyTo(out) else out
                }
            }
            // list templates: one file per entry of a list in the element's data (e.g. the trades of a villager trade)
            for (lt in def["list_templates"] as? List<*> ?: emptyList<Any>()) {
                lt as Map<*, *>
                // lists this app does not model (e.g. an item's custom models) are skipped like before, not guessed
                val list = runCatching { conditions.read(g.data, lt["listData"].toString().removePrefix("data.").removeSuffix("()")) }.getOrNull() as? List<*> ?: continue
                for (ft in lt["forEach"] as? List<*> ?: emptyList<Any>()) {
                    ft as Map<*, *>
                    for ((idx, item) in list.withIndex()) {
                        if (item == null) continue
                        if (!conditions.matches(ft["condition"], item, model) || !conditions.matchesAny(ft["condition_any"], item, model)) continue
                        emit(resolvePath(ft["name"].toString(), g.el.name, g.data, item, idx), ft["writer"], soft = g.def in SOFT_TYPES) {
                            engine.render(ft["template"].toString(), model + templateVariables(ft["variables"]) + mapOf("data" to item, "item" to item, "itemindex" to idx, "parentdata" to g.data, "parent" to g.data))
                        }
                    }
                }
            }
        }
        // structure files: the layout of each structure element, written as the binary .nbt the jigsaw pool points at
        for (g in models) (g.data as? MStructure)?.let { s ->
            val dir = pack.config["structures_dir"]?.toString() ?: throw CodeGenException("generator ${pack.id} does not say where structure files go (structures_dir)")
            val path = resolvePath(dir, null).trimEnd('/') + "/" + g.el.name + ".nbt"
            val f = File(projectDir, path); f.parentFile.mkdirs(); f.writeBytes(s.nbt()); files += path
        }
        // global templates once per element type
        for (defName in models.map { it.def }.distinct()) {
            val def = pack.definition(defName)
            for (t in def?.get("global_templates") as? List<*> ?: emptyList<Any>()) {
                t as Map<*, *>
                val ofDef = models.filter { it.def == defName }.map { it.data }
                // MCreator 2026.3 conditions may read the element list of the type, e.g. ${blocks?filter(e -> e.isSign())?size != 0}
                val condModel = if (newStyle) base + (plural(defName) to ofDef) else base
                if (!conditions.matches(t["condition"], w, condModel)) continue
                emit(resolvePath(t["name"].toString(), null), t["writer"], soft = defName in SOFT_TYPES) { engine.render(t["template"].toString(), base + templateVariables(t["variables"]) + (defName + "s" to ofDef) + (plural(defName) to ofDef)) }
            }
        }

        // base-type templates (the element registries), once per base type that has elements
        if (newStyle) for ((type, list) in baseLists(models)) {
            if (list.isEmpty()) continue
            val baseName = plural(type)
            val cfg = pack.common(baseName) ?: continue
            for (t in cfg["global_templates"] as? List<*> ?: emptyList<Any>()) {
                t as Map<*, *>
                val m = base + (baseName to list)
                if (!conditions.matches(t["condition"], w, m) || !conditions.matchesAny(t["condition_any"], w, m)) continue
                emit(resolvePath(t["name"].toString(), null), t["writer"]) { engine.render(t["template"].toString(), m) }
            }
        }
        if (!newStyle) for ((baseName, defs) in listOf("items" to setOf("item", "tool", "armor", "block", "plant", "fluid", "dimension"), "blocks" to setOf("block", "plant", "fluid", "dimension"), "entities" to setOf("livingentity", "projectile"), "features" to setOf("feature"))) {
            // a fluid only adds an item (its bucket) when it has one
            val list = models.filter { it.def in defs && !(baseName == "items" && ((it.data as? MFluid)?.generateBucket == false || (it.data as? MDimension)?.hasIgniter() == false)) && !(baseName == "blocks" && (it.data as? MDimension)?.enablePortal == false) && !(baseName == "features" && (it.data as? MFeature)?.hasGenerationConditions() == false) }.map { it.data }
            if (list.isEmpty()) continue
            for (t in pack.common(baseName)?.get("global_templates") as? List<*> ?: emptyList<Any>()) {
                t as Map<*, *>
                if (!conditions.matches(t["condition"], w, base) || !conditions.matchesAny(t["condition_any"], w, base)) continue
                emit(resolvePath(t["name"].toString(), null), t["writer"]) { engine.render(t["template"].toString(), base + (baseName to list)) }
            }
        }

        // tags (e.g. minecraft:pickaxes): a tag file lists the registry names of the elements that declare it
        val tags = LinkedHashMap<String, LinkedHashSet<String>>()
        for (g in models) {
            val def = pack.definition(g.def) ?: continue
            for (t in def["tags"] as? List<*> ?: emptyList<Any>()) {
                t as Map<*, *>
                val tagModel = base + ("data" to g.data)
                if (!conditions.matches(t["condition"], g.data, tagModel) || !conditions.matchesAny(t["condition_any"], g.data, tagModel)) continue
                val key = Regex("@\\[(\\w+)(?:\\(\\))?\\]").replace(t["tag"].toString()) { conditions.read(g.data, it.groupValues[1]).toString() }
                    .replace("@modid", ctx.modId).replace("@registryname", g.el.name)
                if (t["noentry"] == true || t["noentry"] == "true") { tags.getOrPut(key) { LinkedHashSet() }; continue }
                val provider = t["entryprovider"]?.toString()?.removeSuffix("()")
                val entries = if (provider != null) (runCatching { conditions.read(g.data, provider) }.getOrNull() as? List<*>).orEmpty().map { it.toString() }
                    else listOf("${ctx.modId}:${g.el.name}")
                if (entries.isNotEmpty()) tags.getOrPut(key) { LinkedHashSet() } += entries
            }
        }
        val replaceTags = HashSet<String>()
        for ((key, t) in customTags) { tags.getOrPut(key) { LinkedHashSet() } += t.values; if (t.replace) replaceTags += key }
        val tagCfg = pack.config["tags"] as? Map<*, *>
        if (tagCfg == null && customTags.isNotEmpty()) customTags.keys.forEach { k -> skipped["tag ${k.substringAfterLast(':')}"] = "generator ${pack.id} has no tag file layout" }
        if (tagCfg != null) for ((key, values) in tags) {
            val type = key.substringBefore(':'); val ns = key.substringAfter(':').substringBefore(':'); val name = key.substringAfterLast(':')
            val singular = mapOf("ITEMS" to "item", "BLOCKS" to "block", "ENTITIES" to "entity_type", "PAINTING_VARIANTS" to "painting_variant",
                "ENCHANTMENTS" to "enchantment", "VILLAGER_TRADES" to "villager_trade", "POINTS_OF_INTEREST" to "point_of_interest_type").getOrDefault(type, type.lowercase())
            val plural = mapOf("ITEMS" to "items", "BLOCKS" to "blocks", "ENTITIES" to "entity_types", "PAINTING_VARIANTS" to "painting_variant",
                "ENCHANTMENTS" to "enchantment", "VILLAGER_TRADES" to "villager_trade", "POINTS_OF_INTEREST" to "point_of_interest_type").getOrDefault(type, type.lowercase())
            val path = resolvePath(tagCfg["name"].toString().replace("@folder_pre21", plural).replace("@folder", singular)
                .replace("@namespace", ns).replace("@name", name), null)
            emit(path) { "{\n  \"replace\": ${key in replaceTags},\n  \"values\": [\n" + values.joinToString(",\n") { "    ${jsonString(it)}" } + "\n  ]\n}\n" }
        }

        // language file
        val lang = LinkedHashMap<String, String>()
        for (g in models) {
            val el = g.el; val data = g.data
            val def = pack.definition(g.def) ?: continue
            for (k in def["localizationkeys"] as? List<*> ?: emptyList<Any>()) {
                k as Map<*, *>
                val mapto = k["mapto"]?.toString() ?: continue
                if (!conditions.matches(k["condition"], data, base)) continue
                val key = k["key"].toString().replace("@modid", ctx.modId).replace("@registryname", el.name)
                val fromList = k["fromlist"]?.toString()
                if (fromList == null) { lang[key] = conditions.read(data, mapto.removeSuffix("()")).toString(); continue }
                // one entry per item of the list; `@[getName()]` in the key and `mapto` are read from the item
                val listExpr = fromList.removePrefix("data.").removeSuffix("()")
                val withArg = Regex("^(\\w+)\\('([^']*)'\\)$").matchEntire(listExpr)
                val source = if (withArg != null) data.javaClass.methods.firstOrNull { it.name == withArg.groupValues[1] && it.parameterCount == 1 }?.invoke(data, withArg.groupValues[2]) else conditions.read(data, listExpr)
                for (item in source as? List<*> ?: emptyList<Any>()) {
                    item ?: continue
                    val itemKey = Regex("@\\[([A-Za-z]+\\(\\))]").replace(key) { m -> conditions.read(item, m.groupValues[1].removeSuffix("()")).toString() }
                    lang[itemKey] = conditions.read(item, mapto.removeSuffix("()")).toString()
                }
            }
        }
        soundEvents.filter { it.getSubtitle().isNotEmpty() }.forEach { lang["subtitles.${it.getName()}"] = it.getSubtitle() }
        if (lang.isNotEmpty()) {
            val root = resolvePath(((pack.config["language_file"] as? Map<*, *>)?.get("root_folder") ?: "@MODASSETSROOT/lang/").toString(), null)
            val body = "{\n" + lang.entries.joinToString(",\n") { "  ${jsonString(it.key)}: ${jsonString(it.value)}" } + "\n}\n"
            emit(root.trimEnd('/') + "/en_us.json") { body }
        }

        // Java models and animations: the generator's own templates rewrite the pasted code (package, resource names, render state)
        fun javaSource(template: String, element: String, vars: Map<String, Any?>, className: String) {
            val task = (pack.config["sources_setup_tasks"] as? List<*>).orEmpty().map { it as? Map<*, *> }.firstOrNull { it?.get("template") == template }
            if (task == null) { skipped[element] = "generator ${pack.id} has no $template"; return }
            val path = resolvePath(task["to"].toString(), null).trimEnd('/') + "/$className.java"
            try {
                val text = engine.render(template, (baseModelCache ?: emptyMap()) + vars)
                File(projectDir, path).apply { parentFile.mkdirs(); writeText(text) }; files += path
            } catch (e: Exception) { skipped[element] = "the generator's $template could not rewrite this code: " + (e.message ?: e.toString()).lineSequence().firstOrNull { it.isNotBlank() }.orEmpty() }
        }
        for (el in nativeOther) {
            when (el.typeId) {
                "javamodel" -> javaModels.firstOrNull { it.code == JavaModelSpec.stripPackage(el.values["modelCode"].orEmpty()) }?.let { javaSource("javamodel.java.ftl", el.name, mapOf("model" to it.code, "modelregistryname" to el.name), it.getReadableName()) }
                "javaanimation" -> {
                    val (a, why) = JavaModelSpec.parseAnimation(el.values)
                    if (a == null) skipped[el.name] = why ?: "invalid animation" else javaSource("javaanimation.java.ftl", el.name, mapOf("animation" to a.second), a.first)
                }
            }
        }

        // sound files: copied next to the sounds.json the generator's own template writes
        if (soundEvents.isNotEmpty() && sounds != null) {
            val dir = pack.config["sounds_dir"]?.toString()
            if (dir == null) soundEvents.forEach { skipped["sound ${it.getName()}"] = "generator ${pack.id} does not say where sound files go" }
            else for (f in soundEvents.flatMap { it.getFiles() }.distinct()) {
                val path = resolvePath(dir, null).trimEnd('/') + "/$f.ogg"
                File(projectDir, path).apply { parentFile.mkdirs(); writeBytes(sounds.bytes(f)!!) }; files += path
            }
        }

        // textures: the user's own PNG when there is one, a flat-colour placeholder otherwise
        fun texture(path: String, key: String, w: Int = 16, h: Int = w) {
            val p = resolvePath(path, null)
            val own = textures?.bytes(key)
            File(projectDir, p).apply { parentFile.mkdirs(); writeBytes(own ?: PlaceholderPng.generate(PlaceholderPng.colorFor(key), w, h)) }
            files += p
            if (own == null) placeholders += p
        }
        for (g in models) {
            val n = g.el.name
            if (g.data is MArmor) {
                for (piece in g.data.enabledPieces()) texture("@MODASSETSROOT/textures/item/${n}_$piece.png", TextureSlots.itemKey(n, piece))
                // armor worn on the body: 26.x generators use equipment assets, older ones the layer_1/layer_2 files
                if (files.any { it.endsWith("/equipment/$n.json") }) {
                    texture("@MODASSETSROOT/textures/entity/equipment/humanoid/$n.png", n, 64, 32)
                    texture("@MODASSETSROOT/textures/entity/equipment/humanoid_leggings/$n.png", "${n}_leggings", 64, 32)
                } else {
                    texture("@MODASSETSROOT/textures/models/armor/${n}_layer_1.png", n, 64, 32)
                    texture("@MODASSETSROOT/textures/models/armor/${n}_layer_2.png", "${n}_leggings", 64, 32)
                }
            } else if (g.data is MLivingEntity) {
                texture("@MODASSETSROOT/textures/entities/$n.png", n, 64)
                texture("@MODASSETSROOT/textures/item/${n}_spawn_egg.png", "${n}_spawn_egg")
            } else if (g.data is MPainting) texture("@MODASSETSROOT/textures/painting/$n.png", n, g.data.width, g.data.height)
            else if (g.data is MOverlay) {
                for (c in g.data.components.filter { it.type != "Label" }.distinctBy { it.file })
                    texture("@MODASSETSROOT/textures/screens/${c.file}.png", "${n}_${c.file}", c.getTextureWidth(null).coerceAtLeast(1), c.getTextureHeight(null).coerceAtLeast(1))
            }
            else if (g.data is MPlant) {
                texture("@MODASSETSROOT/textures/block/$n.png", n)
                if (g.data.isDoubleBlock()) texture("@MODASSETSROOT/textures/block/${n}_bottom.png", "${n}_bottom")
            } else if (g.data is MDimension) {
                if (g.data.enablePortal) {
                    val frames = g.data.portalFrames
                    texture("@MODASSETSROOT/textures/block/${n}_portal.png", "${n}_portal", 16, 16 * frames)
                    if (frames > 1) {
                        val meta = resolvePath("@MODASSETSROOT/textures/block/${n}_portal.png.mcmeta", null)
                        File(projectDir, meta).apply { parentFile.mkdirs(); writeText("{\"animation\":{\"frametime\":${g.data.portalFrameTime}}}\n") }; files += meta
                    }
                }
                if (g.data.hasIgniter()) texture("@MODASSETSROOT/textures/item/$n.png", n)
            } else if (g.data is MBiome || g.data is MFeature || g.data is MStructure) { /* no texture */ } else if (g.data is MGui) {
                if (g.data.renderBgLayer) texture("@MODASSETSROOT/textures/screens/$n.png", "${n}_gui", g.data.width, g.data.height)
                for (c in g.data.getComponentsOfType("Image").distinctBy { it.image }) texture("@MODASSETSROOT/textures/screens/${c.image}", "${n}_${c.image.removeSuffix(".png")}", c.width.coerceAtLeast(1), c.height.coerceAtLeast(1))
            } else if (g.data is MFluid) {
                texture("@MODASSETSROOT/textures/block/${n}_still.png", "${n}_still")
                texture("@MODASSETSROOT/textures/block/${n}_flowing.png", "${n}_flowing")
                if (g.data.generateBucket) texture("@MODASSETSROOT/textures/item/${n}_bucket.png", "${n}_bucket")
            }
            else if (g.data is MParticle) {
                val frames = g.data.getTextureTileCount()
                if (frames > 1) for (f in 1..frames) texture("@MODASSETSROOT/textures/particle/${n}_$f.png", "${n}_$f")
                else texture("@MODASSETSROOT/textures/particle/$n.png", n)
            } else if (g.data is MVillagerProfession) texture("@MODASSETSROOT/textures/entity/villager/profession/$n.png", n, 64)
            else if (g.data is MArmorTrim) {
                texture("@MODASSETSROOT/textures/trims/entity/humanoid/$n.png", n, 64, 32)
                texture("@MODASSETSROOT/textures/trims/entity/humanoid_leggings/$n.png", "${n}_leggings", 64, 32)
            } else if (g.data is MBannerPattern) {
                texture("@MODASSETSROOT/textures/entity/banner/$n.png", n, 64, 64)
                texture("@MODASSETSROOT/textures/entity/shield/$n.png", "${n}_shield", 64, 64)
            } else if (g.data is MSpecialEntity) {
                texture("@MODASSETSROOT/textures/item/$n.png", n)
                texture("@MODASSETSROOT/textures/entity/${if (g.data.isBoatChestVariant()) "chest_boat" else "boat"}/$n.png", "${n}_boat", 128, if (g.data.isBoatChestVariant()) 128 else 64)
            }
            else if (g.data is MMobEffect) texture((pack.config["effect_textures_dir"]?.toString() ?: "@MODASSETSROOT/textures/mob_effect").trimEnd('/') + "/$n.png", n)
            else if (g.data is MVillagerTrade || g.data is MCode) { /* no texture */ }
            else if (g.data !is MItem && g.data !is MTool && g.data !is MBlock) { /* data-only element: no texture */ }
            else if (g.data is MBlock) {
                texture("@MODASSETSROOT/textures/block/$n.png", n)
                for (k in g.data.faceTextureKeys()) texture("@MODASSETSROOT/textures/block/$k.png", k)
                for (k in g.data.stateTextureKeys()) texture("@MODASSETSROOT/textures/block/$k.png", k)
            }
            else texture("@MODASSETSROOT/textures/item/$n.png", n)
        }
        val unresolved = HashMap<String, List<String>>()
        writeNativeLoot(nativeLoot, elements, projectDir, files, skipped)
        val importsDone = classIndex != null && formatImports(projectDir, files, unresolved)
        val loader = app.mcreatormobile.workspace.codegen.LoaderPurity.loaderOf(pack.id)
        val mixing = if (loader == null) emptyMap() else app.mcreatormobile.workspace.codegen.LoaderPurity.violations(loader,
            files.filter { it.endsWith(".java") }.associateWith { File(projectDir, it).readText() })
        return GenResult(files, skipped, placeholders, importsDone, unresolved, mixing, notesOut)
    }

    private fun writeNativeLoot(loot: List<ModElement>, all: List<ModElement>, projectDir: File, files: MutableList<String>, skipped: MutableMap<String, String>) {
        if (loot.isEmpty()) return
        val itemLike = all.filter { it.typeId in setOf("item", "food", "tool", "armor", "block", "plant", "fluid") }.map { it.name }.toSet()
        val specs = LinkedHashMap<String, app.mcreatormobile.workspace.loot.LootSpec>()
        val plain = app.mcreatormobile.workspace.loot.LootRenderer(ctx.modId, ctx.minecraftVersion, itemLike)
        for (el in loot) {
            val spec = app.mcreatormobile.workspace.loot.LootSpec.parse(el.values["lootSpec"].orEmpty())
            if (spec == null) { skipped[el.name] = "loot table data is not readable; open it in the loot editor and save it again"; continue }
            specs[plain.selfPath(el.values["lootType"] ?: "Block", el.name)] = spec
        }
        val renderer = app.mcreatormobile.workspace.loot.LootRenderer(ctx.modId, ctx.minecraftVersion, itemLike, specs)
        for (el in loot) {
            val spec = app.mcreatormobile.workspace.loot.LootSpec.parse(el.values["lootSpec"].orEmpty()) ?: continue
            val (file, problems) = renderer.render(el.name, el.values["lootType"] ?: "Block", spec)
            if (file == null) { skipped[el.name] = problems.joinToString(" ") { it.message }.take(600); continue }
            val out = File(projectDir, "src/main/resources/${file.relativePath}")
            out.parentFile.mkdirs(); out.writeText(file.text)
            files += "src/main/resources/${file.relativePath}"
        }
    }

    /** Adds missing imports to every generated Java file. Returns false when no class index was available. */
    private fun formatImports(projectDir: File, files: List<String>, unresolvedOut: MutableMap<String, List<String>>): Boolean {
        val index = classIndex ?: return false
        val fmt = (pack.config["import_formatter"] as? Map<*, *>)
        val priority = (fmt?.get("priority_imports") as? Map<*, *>).orEmpty().entries.associate { it.key.toString() to it.value.toString() }
        val whitelist = (fmt?.get("duplicates_whitelist") as? List<*>).orEmpty().map { it.toString() }
        val javaFiles = files.filter { it.endsWith(".java") }
        val same = HashMap<String, MutableSet<String>>()
        for (f in javaFiles) {
            val text = File(projectDir, f).readText()
            val pkg = Regex("(?m)^package\\s+([\\w.]+)\\s*;").find(text)?.groupValues?.get(1) ?: continue
            same.getOrPut(pkg) { HashSet() } += File(f).nameWithoutExtension
            index.add(pkg, File(f).nameWithoutExtension)
        }
        val formatter = ImportFormatter(index, priority, whitelist)
        for (f in javaFiles) {
            val file = File(projectDir, f)
            formatter.currentFile = f
            file.writeText(formatter.format(file.readText(), same))
        }
        formatter.unresolved.forEach { (n, fs) -> unresolvedOut[n] = fs.toList() }
        return true
    }

    /**
     * MCreator builds a mob's goal code from Blockly AI blocks. There is no AI editor yet, so mobs get a default set of
     * goals chosen by category, rendered from the generator's own `aitasks` folder templates.
     */
    private fun aiModel(data: Any): Map<String, Any?> {
        if (data !is MLivingEntity) return emptyMap()
        val monster = data.spawnTypeRaw == "monster"
        val water = data.waterMob
        val custom = data.customAi()
        val sp = data.aiSpeedValue.toString()
        val goals: List<Pair<String, Map<String, String>>> = buildList {
            if (!data.hasAI) return@buildList
            if (custom != null) {
                if ("swim" in custom) add((if (water) "swim" else "swim_in_water") to (if (water) mapOf("speed" to sp) else emptyMap()))
                if ("melee" in custom) add("attack_on_collide" to mapOf("speed" to sp, "longmemory" to "FALSE"))
                if ("panic" in custom) add("panic_when_attacked" to mapOf("speed" to sp))
                if ("avoid" in custom) add("avoid_entity" to mapOf("entity" to "EntityPlayer", "radius" to "8", "farspeed" to sp, "nearspeed" to sp))
                if ("leap" in custom) add("leap_at_target" to mapOf("speed" to "0.4"))
                if ("eat" in custom) add("eat_grass" to emptyMap())
                if ("wander" in custom) add("wander" to mapOf("speed" to sp))
                if ("watch" in custom) add("watch_closest_entity" to mapOf("entity" to "EntityPlayer", "radius" to "8"))
                if ("look" in custom) add("look_around" to emptyMap())
                if ("melee" in custom) add("attack_entity" to mapOf("entity" to "EntityPlayer", "insight" to "FALSE", "nearby" to "FALSE"))
                return@buildList
            }
            if (water) add("swim" to mapOf("speed" to "1")) else add("swim_in_water" to emptyMap())
            if (monster) add("attack_on_collide" to mapOf("speed" to "1.2", "longmemory" to "FALSE"))
            else add("panic_when_attacked" to mapOf("speed" to "1.2"))
            if (!water) add("wander" to mapOf("speed" to "1"))
            add("watch_closest_entity" to mapOf("entity" to "EntityPlayer", "radius" to "8"))
            add("look_around" to emptyMap())
            if (monster) add("attack_entity" to mapOf("entity" to "EntityPlayer", "insight" to "FALSE", "nearby" to "FALSE"))
        }
        val code = goals.mapIndexed { i, (task, fields) ->
            val vars = HashMap<String, Any?>(baseModelCache ?: emptyMap())
            vars["cbi"] = i; vars["name"] = data.getModElement().getName(); vars["data"] = data
            vars["field\$condition"] = ""
            fields.forEach { (k, v) -> vars["field\$$k"] = v }
            engine.render("$task.java.ftl", vars)
        }
        return mapOf("aicode" to code.joinToString("\n"), "aiblocks" to goals.map { it.first }, "extra_templates_code" to "")
    }

    /**
     * Creative tab -> items map from each element's `creativeTab` field: a vanilla tab key (`MATERIALS`) or the name of one of
     * this mod's `tab` elements. Unknown tab names are reported, and the element is left out of every tab.
     */
    private fun creativeTabs(els: List<ModElement>): Pair<Map<String, List<Any>>, Map<String, String>> {
        val map = LinkedHashMap<String, MutableList<Any>>()
        val problems = LinkedHashMap<String, String>()
        val own = els.map { it.name }.toSet()
        els.filter { it.typeId == "tab" }.forEach { map["CUSTOM:" + ModElementRef(it.name, "tab").getName()] = mutableListOf() }
        for (el in els) {
            val raw = el.values["creativeTab"]?.trim().orEmpty()
            if (raw.isEmpty()) continue
            val key = when {
                raw in els.filter { it.typeId == "tab" }.map { it.name } -> "CUSTOM:" + ModElementRef(raw, "tab").getName()
                mappings.has("tabs") && runCatching { mappings.require(raw.uppercase(), "tabs") }.isSuccess -> raw.uppercase()
                else -> { problems["creative tab of '${el.name}'"] = "unknown tab '$raw' (use a vanilla tab like MATERIALS or the name of one of your tab elements)"; continue }
            }
            val refs = when (el.typeId) {
                "armor" -> listOf("helmet" to "enableHelmet", "body" to "enableBody", "leggings" to "enableLeggings", "boots" to "enableBoots")
                    .filter { el.values[it.second] != "false" }.map { "CUSTOM:${el.name}.${it.first}" }
                "item", "food", "tool", "block", "plant" -> listOf("CUSTOM:${el.name}")
                else -> emptyList()
            }
            refs.forEach { map.getOrPut(key) { mutableListOf() }.add(MRecipeItem(it, mappings, own)) }
        }
        return map to problems
    }

    /** Template variables MCreator computes elsewhere that the new element types need. */
    private fun extraVars(data: Any, base: Map<String, Any?>): Map<String, Any?> =
        when (data) {
            is MEnchantment -> mapOf("effectblocks" to emptyList<Any>(), "effectcode" to "")
            is MProcedure -> mapOf("dependencies" to data.dependencies, "procedurecode" to data.procedurecode, "additional_code" to "", "extra_templates_code" to "", "localvariables" to emptyList<Any>(), "trigger_code" to triggerCode(data, base)) +
                (data.returnType?.let { mapOf("return_type" to it) } ?: emptyMap())
            is MFeature -> mapOf("featuretype" to data.featuretype, "configurationcode" to data.configurationcode, "placementcode" to data.placementcode)
            is MAchievement -> mapOf("triggercode" to data.triggerCode())
            is MCommand -> mapOf("argscode" to commandArgs(data, base), "extra_templates_code" to "")
            else -> emptyMap()
        }

    private fun triggerFile(name: String): File? =
        if (!name.matches(Regex("[a-z0-9_]+"))) null else pack.folders.map { File(it, "triggers/$name.java.ftl") }.firstOrNull { it.isFile }

    private val triggerEngine by lazy { TemplateEngine.shared(pack.folders.flatMap { listOf(File(it, "triggers"), File(it, "utils"), File(it, "templates")) }) }

    /** The event handler a global trigger puts in front of the procedure's own method; empty when the procedure has no trigger. */
    private fun triggerCode(data: MProcedure, base: Map<String, Any?>): String {
        if (data.trigger == "none") return ""
        val f = triggerFile(data.trigger) ?: return ""
        return triggerEngine.renderSource(f.name, f.readText(), base + elementVars(data.elementName) + mapOf("data" to data, "dependencies" to data.dependencies))
    }

    /** The `.executes(...)` part of a command: run its procedure, or do nothing when it has none. */
    private fun commandArgs(c: MCommand, base0: Map<String, Any?>): String {
        val proc = c.onCommand
        val deps = proc.getDependencies(null)
        val name = proc.getName()
        return if (name == null) ".executes(arguments -> 0)"
        else {
            val src = pack.folders.map { File(it, "cmdargs/_call_procedure.java.ftl") }.firstOrNull { it.isFile }
                ?: throw UnsupportedFeatureException("this generator has no command argument templates")
            engine.renderSource("_call_procedure.java.ftl", src.readText(), base0 + mapOf("procedure" to name, "dependencies" to deps))
        }
    }

    /** `variables: "item=helmet;x=1"` becomes the template variables `var_item`, `var_x`. */
    private fun templateVariables(spec: Any?): Map<String, Any?> =
        spec?.toString().orEmpty().split(';').filter { '=' in it }.associate { "var_" + it.substringBefore('=').trim() to it.substringAfter('=').trim() }

    private fun jsonString(s: String) = kotlinx.serialization.json.JsonPrimitive(s).toString()

    private fun baseModel(w: WorkspaceModel, blockNames: Set<String>, models: List<Gen> = emptyList()): Map<String, Any?> {
        val generator = GeneratorFacade(ctx, mappings, w, pack.id.lowercase().let { if (it.startsWith("datapack")) "DATAPACK" else if (it.startsWith("neoforge")) "NEOFORGE" else if (it.startsWith("fabric")) "FABRIC" else if (it.startsWith("forge")) "FORGE" else "NEOFORGE" }, blockNames)
        val m = baseModelEntries(w, generator, blockNames, models) + mapOf("sounds" to w.sounds, "javamodels" to w.javaModels, "variables" to w.variables)
        if (!newStyle) return m
        // 2026.3: conditions such as ${blocks?filter(e -> e.isSign())?size != 0} read the element list of each type
        val withLists = LinkedHashMap(m)
        for (d in pack.definitionNames()) withLists.putIfAbsent(plural(d), models.filter { it.def == d }.map { it.data })
        // custom Java mob models are not edited in this app: the list is empty
        withLists.putIfAbsent("javamodels", emptyList<Any>())
        return withLists + ("fragments" to fragmentsOf(w, withLists, models))
    }

    /**
     * 2026.3 generator fragments (access transformers, mixins): each `<type>.definition.yaml` may list `fragments:` with a type, an
     * optional condition and content (one entry or a list); templates read the merged, de-duplicated lists as `fragments.<type>`.
     */
    private fun fragmentsOf(w: WorkspaceModel, model: Map<String, Any?>, models: List<Gen>): Map<String, List<String>> {
        val out = LinkedHashMap<String, LinkedHashSet<String>>()
        for (dir in pack.folders) dir.listFiles { f -> f.name.endsWith(".fragment.yaml") }.orEmpty().forEach { out.getOrPut(it.name.removeSuffix(".fragment.yaml")) { LinkedHashSet() } }
        for (d in models.map { it.def }.distinct()) for (f in pack.definition(d)?.get("fragments") as? List<*> ?: emptyList<Any>()) {
            f as? Map<*, *> ?: continue
            if (!conditions.matches(f["condition"], w, model) || !conditions.matchesAny(f["condition_any"], w, model)) continue
            val content = f["content"].let { if (it is List<*>) it.map { x -> x.toString() } else listOf(it.toString()) }
            out.getOrPut(f["type"].toString()) { LinkedHashSet() } += content
        }
        return out.mapValues { it.value.toList() }
    }

    private fun baseModelEntries(w: WorkspaceModel, generator: GeneratorFacade, blockNames: Set<String>, models: List<Gen>): Map<String, Any?> {
        return mapOf(
            "w" to w, "fp" to FileProvider(pack.folders), "settings" to Settings(ctx), "generator" to generator, "modid" to ctx.modId,
            "package" to ctx.packageName, "JavaModName" to javaModName(ctx.modId), "StringUtils" to StringUtils,
            "JavaConventions" to JavaConventions, "opt" to Opt, "thelper" to TemplateHelper, "mcc" to McCodeCopier(ctx.minecraftVersion), "hasProcedure" to HasProcedure, "hasReturnValueOf" to HasReturnValueOf,
            "types" to (if (newStyle) typeLists(models) else typeFlags(w)), "cleanVersion" to ctx.version, "version" to ctx.version,
        )
    }

    /** True for generators written for MCreator 2026.3 (templates read `types.base_items` etc. as element lists). */
    private val newStyle: Boolean by lazy {
        runCatching { File(pack.primary, "templates/modbase/mod.java.ftl").readText().contains("types.base_") }.getOrDefault(false)
    }

    /** True when the generator's block state template knows 2026.3 multipart models. */
    private val multipartSupported: Boolean by lazy {
        runCatching { File(pack.primary, "templates/json/block_states.json.ftl").readText().contains("multipartModel") }.getOrDefault(false)
    }

    private fun plural(s: String) = if (s.endsWith("y")) s.dropLast(1) + "ies" else s + "s"

    /**
     * 2026.3: every definition lists the base types its elements also are (`base_types:` in `<type>.definition.yaml`), optionally under
     * a condition on the element. Returns base type (singular, e.g. `item`, `blockentity`) -> elements.
     */
    private fun baseLists(models: List<Gen>): Map<String, List<Any>> {
        val out = LinkedHashMap<String, MutableList<Any>>()
        for (defName in pack.definitionNames()) for (e in pack.definition(defName)?.get("base_types") as? List<*> ?: emptyList<Any>()) {
            val (type, cond) = if (e is Map<*, *>) e["type"].toString() to e["condition"] else e.toString() to null
            out.getOrPut(type) { ArrayList() }
        }
        for (g in models) for (e in pack.definition(g.def)?.get("base_types") as? List<*> ?: emptyList<Any>()) {
            val (type, cond) = if (e is Map<*, *>) e["type"].toString() to e["condition"] else e.toString() to null
            if (cond == null || conditions.matches(cond, g.data, mapOf("data" to g.data))) out.getOrPut(type) { ArrayList() }.add(g.data)
        }
        return out
    }

    /** 2026.3 `types`: element lists by plural type name (`types.blocks`) and by base type (`types.base_items`); always present, possibly empty. */
    private fun typeLists(models: List<Gen>): Map<String, Any> {
        val out = LinkedHashMap<String, Any>()
        for (d in pack.definitionNames()) out[plural(d)] = models.filter { it.def == d }.map { it.data }
        for ((type, list) in baseLists(models)) out["base_" + plural(type)] = list
        return out
    }

    /** `types["base:items"]` etc.: present (with the element count) only when the workspace has such elements. */
    private fun typeFlags(w: WorkspaceModel): Map<String, Any> {
        val out = LinkedHashMap<String, Any>()
        val baseOf = mapOf("item" to "base:items", "tool" to "base:items", "armor" to "base:items", "block" to "base:blocks", "plant" to "base:blocks", "fluid" to "base:blocks", "livingentity" to "base:entities")
        for ((type, base) in baseOf) {
            val n = w.getGElementsOfType(type).size
            if (n > 0) { out[base] = (out[base] as? Int ?: 0) + n; out[type] = n }
        }
        val boats = w.getGElementsOfType("specialentity").size
        if (boats > 0) { out["base:items"] = (out["base:items"] as? Int ?: 0) + boats; out["base:entities"] = (out["base:entities"] as? Int ?: 0) + boats; out["specialentity"] = boats }
        // plants have a block item and fluids with a bucket have a bucket item, so they are items as well
        val itemLike = w.getGElementsOfType("plant").size + w.getGElementsOfType("fluid").count { (it as? MFluid)?.generateBucket == true }
        val portals = w.getGElementsOfType("dimension").filterIsInstance<MDimension>()
        val itemLike2 = itemLike + portals.count { it.hasIgniter() }
        if (portals.any { it.enablePortal }) out["base:blocks"] = (out["base:blocks"] as? Int ?: 0) + portals.count { it.enablePortal }
        val conditional = w.getGElementsOfType("feature").count { (it as? MFeature)?.hasGenerationConditions() == true }
        if (conditional > 0) out["base:features"] = conditional
        if (itemLike2 > 0) out["base:items"] = (out["base:items"] as? Int ?: 0) + itemLike2
        // MCreator also flags every element type under its plural, e.g. types["particles"]; the mod class reads these
        for (type in w.elementTypes()) out.putIfAbsent(type + "s", w.getGElementsOfType(type).size)
        return out
    }

    private fun elementVars(name: String) = mapOf(
        "name" to name.split('_').joinToString("") { it.replaceFirstChar(Char::uppercaseChar) },
        "registryname" to name, "REGISTRYNAME" to name.uppercase(),
    )

    /** Replaces the path placeholders of the generator files (`@SRCROOT`, `@MODASSETSROOT`, ...). */
    fun resolvePath(template: String, element: String?, data: Any? = null, item: Any? = null, index: Int = -1): String {
        val cfg = pack.config
        var s = template
        // `@[getName()]`: a value read from the element's data model
        if (item != null) s = Regex("@\\[item\\.(\\w+)\\]").replace(s) { conditions.read(item, it.groupValues[1]).toString() }
        if (index >= 0) s = s.replace("@itemindex", index.toString())
        if (data != null) s = Regex("@\\[(\\w+)(?:\\(\\))?\\]").replace(s) { conditions.read(data, it.groupValues[1]).toString() }
        fun cfgStr(k: String) = cfg[k]?.toString() ?: error("generator.yaml has no '$k'")
        val vars = LinkedHashMap<String, String>()
        vars["@SRCROOT"] = cfgStr("source_root"); vars["@RESROOT"] = cfgStr("res_root")
        vars["@MODASSETSROOT"] = cfgStr("mod_assets_root"); vars["@MODDATAROOT"] = cfgStr("mod_data_root")
        for (round in 0..3) {
            for ((k, v) in vars) s = s.replace(k, v)
            s = s.replace("@WORKSPACEROOT/", "").replace("@WORKSPACEROOT", "")
        }
        s = s.replace("@BASEPACKAGEPATH", ctx.packageName.replace('.', '/')).replace("@JavaModName", javaModName(ctx.modId))
            .replace("@modid", ctx.modId)
        if (element != null) {
            s = s.replace("@registryname", element).replace("@REGISTRYNAME", element.uppercase())
                .replace("@NAME", element.split('_').joinToString("") { it.replaceFirstChar(Char::uppercaseChar) })
        }
        if (s.contains('@')) throw CodeGenException("Unresolved placeholder in path: $s")
        return s
    }
}

object HasProcedure : freemarker.template.TemplateMethodModelEx {
    override fun exec(args: MutableList<Any?>): Any? {
        val o = (args.firstOrNull() as? Wrapped)?.wrappedObject as? Procedure
        return !o?.getName().isNullOrBlank()
    }
}

object HasReturnValueOf : freemarker.template.TemplateMethodModelEx {
    override fun exec(args: MutableList<Any?>): Any? = false
}

/** Normalises generated JSON like MCreator's `writer: json` (Gson-lenient input, pretty output); invalid JSON is kept as written. */
object JsonWriter {
    private val lenient = kotlinx.serialization.json.Json { isLenient = true }
    private val pretty = kotlinx.serialization.json.Json { prettyPrint = true }

    /** Turns 'single quoted' strings into "double quoted" ones and drops trailing commas; strings are left untouched. */
    internal fun normalize(text: String): String {
        val out = StringBuilder()
        var quote = 0.toChar(); var i = 0
        while (i < text.length) {
            val c = text[i]
            if (quote != 0.toChar()) {
                when {
                    c == '\\' && i + 1 < text.length -> { out.append(c).append(text[i + 1]); i += 2; continue }
                    c == quote -> { out.append('"'); quote = 0.toChar() }
                    c == '"' && quote == '\'' -> out.append("\\\"")
                    else -> out.append(c)
                }
            } else when {
                c == '"' || c == '\'' -> { quote = c; out.append('"') }
                c == ',' -> {
                    var j = i + 1
                    while (j < text.length && text[j].isWhitespace()) j++
                    if (j < text.length && (text[j] == '}' || text[j] == ']')) { /* trailing comma */ } else out.append(c)
                }
                else -> out.append(c)
            }
            i++
        }
        return out.toString()
    }

    fun pretty(text: String): String = try {
        if (text.isBlank()) text else pretty.encodeToString(kotlinx.serialization.json.JsonElement.serializer(), lenient.parseToJsonElement(normalize(text))) + "\n"
    } catch (e: Exception) { text }
}


/** `fp.file("utils/x.json")` in templates: the text of a file of the generator (the most specific generator wins). */
class FileProvider(private val folders: List<File>) {
    fun file(relative: String): String {
        require(!relative.startsWith("/") && ".." !in relative.split('/')) { "file path leaves the generator: $relative" }
        val f = folders.asReversed().map { File(it, relative) }.firstOrNull { it.isFile } ?: throw CodeGenException("generator file not found: $relative")
        return f.readText()
    }
}
