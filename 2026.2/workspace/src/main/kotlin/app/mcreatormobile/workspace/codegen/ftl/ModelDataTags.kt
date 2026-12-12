package app.mcreatormobile.workspace.codegen.ftl

/** `tag` element: a data pack tag written by the user. */
object TagSpec {
    val TYPES = mapOf("items" to "ITEMS", "blocks" to "BLOCKS", "entity_types" to "ENTITIES")
    private val NAME = Regex("[a-z0-9_.-]+(/[a-z0-9_.-]+)*")
    private val NS = Regex("[a-z0-9_.-]+")

    class Result(val key: String, val values: List<String>, val replace: Boolean)

    fun parse(elementName: String, values: Map<String, String>, modId: String, ownNames: Set<String>): Pair<Result?, String?> {
        val type = TYPES[values["tagType"].orEmpty().ifEmpty { "items" }] ?: return null to "unknown tag type '${values["tagType"]}'"
        val ns = values["tagNamespace"].orEmpty().trim().ifEmpty { modId }
        val name = values["tagName"].orEmpty().trim().ifEmpty { elementName }
        if (!NS.matches(ns)) return null to "tag namespace '$ns' is not valid"
        if (!NAME.matches(name)) return null to "tag name '$name' is not valid"
        val out = ArrayList<String>()
        for (raw in values["tagValues"].orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() }) {
            val tagRef = raw.startsWith("#")
            val body = raw.removePrefix("#")
            val id = if (body.startsWith("CUSTOM:")) {
                val n = body.removePrefix("CUSTOM:").substringBefore('.')
                if (n !in ownNames) return null to "'$raw' is not an element of this workspace"
                "$modId:$n"
            } else if (':' in body) body else "minecraft:$body"
            if (!Regex("[a-z0-9_.-]+:[a-z0-9_./-]+").matches(id)) return null to "'$raw' is not a valid registry name"
            out += if (tagRef) "#$id" else id
        }
        if (out.isEmpty()) return null to "the tag has no values"
        return Result("$type:$ns:$name", out.distinct(), values["tagReplace"] == "true") to null
    }
}

/** One animation of a mob: the generator's templates read `animation`, `walking`, `speed`, `amplitude` and the optional conditions. */
class MAnimation(val animation: String, val walking: Boolean, val speed: Double, val amplitude: Double) {
    val condition = Procedure()
    val syncedDataCondition: String? = null
}

/** A Java entity model pasted from Blockbench (or written by hand): what `init/Models.java` registers. */
class MJavaModel(private val readableName: String, val code: String) {
    fun getReadableName() = readableName
    override fun toString() = readableName
}

/** `javamodel` / `javaanimation` elements: the code is checked here and written through the generator's own templates. */
object JavaModelSpec {
    private val CLASS = Regex("""public\s+(?:final\s+)?class\s+([A-Za-z_][A-Za-z0-9_]*)""")
    /** Names of the models of the workspace; a mob that names another custom model is reported. */
    var known: Set<String> = emptySet()
    /** Animation elements of the workspace: element name -> (class name, the AnimationDefinition fields it holds). */
    var animations: Map<String, Pair<String, List<String>>> = emptyMap()
    var packageName: String = ""
    private val DEFINITION = Regex("""AnimationDefinition\s+([A-Za-z_][A-Za-z0-9_]*)\s*=""")
    /** The generator writes its own `package` line, so a pasted one is dropped. */
    fun stripPackage(code: String) = code.lines().filterNot { it.trim().startsWith("package ") }.joinToString("\n").trim()
    fun definitionsOf(code: String): List<String> = DEFINITION.findAll(code).map { it.groupValues[1] }.toList()

    /** Parses the `mobAnimations` lines: `element[.NAME] [idle|walk] [speed] [amplitude]`. */
    fun parseMobAnimations(text: String): Pair<List<MAnimation>, String?> {
        val out = ArrayList<MAnimation>()
        for (raw in text.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }) {
            val w = raw.split(Regex("\\s+"))
            val (el, field) = w[0].let { if ('.' in it) it.substringBefore('.') to it.substringAfter('.') else it to null }
            val (cls, fields) = animations[el] ?: return emptyList<MAnimation>() to "animation '$el' is not an animation element of this workspace (line: $raw)"
            val name = field ?: fields.firstOrNull() ?: return emptyList<MAnimation>() to "animation '$el' defines no AnimationDefinition"
            if (name !in fields) return emptyList<MAnimation>() to "animation '$el' has no '$name' (it has: ${fields.joinToString()})"
            val mode = w.getOrNull(1)?.lowercase() ?: "idle"
            if (mode != "idle" && mode != "walk") return emptyList<MAnimation>() to "animation mode must be idle or walk (line: $raw)"
            val speed = w.getOrNull(2)?.let { it.toDoubleOrNull() ?: return emptyList<MAnimation>() to "speed is not a number (line: $raw)" } ?: 1.0
            val amp = w.getOrNull(3)?.let { it.toDoubleOrNull() ?: return emptyList<MAnimation>() to "amplitude is not a number (line: $raw)" } ?: 1.0
            out += MAnimation("$packageName.client.model.animations.$cls.$name", mode == "walk", speed, amp)
        }
        return out to null
    }
    val BUILT_IN = setOf("Default", "Biped", "Chicken", "Cod", "Cow", "Creeper", "Ghast", "Ocelot", "Pig", "Piglin", "Slime", "Salmon", "Spider", "Villager", "Silverfish", "Witch")

    fun parseModel(elementName: String, values: Map<String, String>): Pair<MJavaModel?, String?> {
        val code = stripPackage(values["modelCode"].orEmpty())
        if (code.isEmpty()) return null to "no model code pasted (export from Blockbench as Java, Mojang mappings)"
        val cls = CLASS.find(code)?.groupValues?.get(1) ?: return null to "no 'public class' found in the model code"
        if ("LAYER_LOCATION" !in code || "createBodyLayer" !in code || "ModelPart" !in code) return null to "the code is not an entity model (it needs LAYER_LOCATION, createBodyLayer and ModelPart; export from Blockbench as Java with Mojang mappings)"
        return MJavaModel(cls, code) to null
    }

    /** Returns the class name and code of an animation file. */
    fun parseAnimation(values: Map<String, String>): Pair<Pair<String, String>?, String?> {
        val code = stripPackage(values["animationCode"].orEmpty())
        if (code.isEmpty()) return null to "no animation code pasted (export from Blockbench as Java animation)"
        val cls = CLASS.find(code)?.groupValues?.get(1) ?: return null to "no 'public class' found in the animation code"
        if ("AnimationDefinition" !in code) return null to "the code is not an animation (it needs AnimationDefinition; export from Blockbench as Java animation)"
        return (cls to code) to null
    }
}
