package app.mcreatormobile.workspace.codegen.ftl

/**
 * Custom block properties and block states (MCreator 2026.3 "block states" tab), written as plain text in the editor:
 *
 * properties, one per line:   `open logic false`   `power int 0 15 0`   `mode enum a,b,c a`   (name type [range / values] default)
 * states, one per line:       `open=true,power=3`  (the texture of the state is drawn in the Textures tab as `<block>_state<N>`)
 *
 * The classes below keep MCreator's names (`LogicType`, `IntegerType`, `StringType`) because the generator templates ask for them
 * by class name.
 */
abstract class PropType(private val customName: String) {
    /** Always `CUSTOM:<name>`; vanilla block state properties are not editable here. */
    fun getName() = "CUSTOM:$customName"
    fun getPrefixedName(prefix: String) = prefix + customName
    abstract fun defaultText(): String
    abstract fun accepts(v: String): Boolean
    abstract fun values(): List<String>
    override fun equals(other: Any?) = other is PropType && other.javaClass == javaClass && other.getName() == getName()
    override fun hashCode() = getName().hashCode()
    override fun toString() = getName()
}

class LogicType(name: String, private val default: Boolean) : PropType(name) {
    override fun defaultText() = default.toString()
    override fun accepts(v: String) = v == "true" || v == "false"
    override fun values() = listOf("false", "true")
}

class IntegerType(name: String, private val min: Int, private val max: Int, private val default: Int) : PropType(name) {
    fun getMin() = min
    fun getMax() = max
    override fun defaultText() = default.toString()
    override fun accepts(v: String) = v.toIntOrNull()?.let { it in min..max } == true
    override fun values() = (min..max).map { it.toString() }
}

class StringType(name: String, private val items: List<String>, private val default: String) : PropType(name) {
    fun getArrayData(): List<String> = items
    override fun defaultText() = default
    override fun accepts(v: String) = v in items
    override fun values() = items
}

/** A property of a block with its default value (`prop.property()` / `prop.value()` in the templates). */
class PropEntry(private val type: PropType, private val value: String) {
    fun property(): PropType = type
    fun getProperty(): PropType = type
    fun value(): String = value
    fun getValue(): String = value
}

/** One state (multipart: one part) of a block: the property values it applies to and its model. */
class StateModel(val stateMap: LinkedHashMap<PropType, String>, val renderType: Int, private val textureHolder: TextureHolder?, private val fallback: TextureHolder, private val shape: BoxShape? = null) {
    val texture: TextureHolder get() = textureHolder ?: fallback
    fun textureTop() = texture; fun textureLeft() = texture; fun textureFront() = texture
    fun textureRight() = texture; fun textureBack() = texture
    fun getParticleTexture() = texture
    fun getParticleTexture(x: Any?) = texture
    fun hasCustomShape() = shape != null
    fun isFullCube() = shape?.isFullCube() ?: true
    fun isBoundingBoxEmpty() = shape?.isBoundingBoxEmpty() ?: true
    fun positiveBoundingBoxes(): List<MBox> = shape?.positiveBoundingBoxes().orEmpty()
    fun negativeBoundingBoxes(): List<MBox> = shape?.negativeBoundingBoxes().orEmpty()
    val boundingBoxes: List<Any> get() = shape?.boxes.orEmpty()
}

/** One box of a collision / selection shape, in sixteenths of a block like Minecraft's `Block.box`. [subtract] cuts the box out of the others. */
class MBox(@JvmField val mx: Double, @JvmField val my: Double, @JvmField val mz: Double, @JvmField val Mx: Double, @JvmField val My: Double, @JvmField val Mz: Double, @JvmField val subtract: Boolean)

/**
 * The shape of a block or of one block state, written as text: boxes separated by new lines (block) or `;` (state),
 * each `x1 y1 z1 x2 y2 z2` with values 0 to 16, or `sub x1 y1 z1 x2 y2 z2` to cut a hole.
 */
class BoxShape(val boxes: List<MBox>) {
    fun positiveBoundingBoxes() = boxes.filter { !it.subtract }
    fun negativeBoundingBoxes() = boxes.filter { it.subtract }
    fun isBoundingBoxEmpty() = boxes.isEmpty()
    fun isFullCube() = boxes.size == 1 && boxes[0].let { !it.subtract && it.mx == 0.0 && it.my == 0.0 && it.mz == 0.0 && it.Mx == 16.0 && it.My == 16.0 && it.Mz == 16.0 }

    companion object {
        /** Returns the shape (null when [text] is blank) or the reason it is wrong. */
        fun parse(text: String, separator: Regex): Pair<BoxShape?, String?> {
            val out = ArrayList<MBox>()
            for (raw in text.split(separator).map { it.trim() }.filter { it.isNotEmpty() }) {
                val t = raw.split(Regex("\\s+"))
                val sub = t[0].lowercase() == "sub"
                val n = (if (sub) t.drop(1) else t).map { it.toDoubleOrNull() }
                if (n.size != 6 || n.any { it == null || it < 0.0 || it > 16.0 }) return null to "shape box '$raw': use  x1 y1 z1 x2 y2 z2  with values from 0 to 16 (or  sub x1 y1 z1 x2 y2 z2  for a hole)"
                val v = n.map { it!! }
                if (v[0] == v[3] || v[1] == v[4] || v[2] == v[5]) return null to "shape box '$raw' has no volume (two corners share a coordinate)"
                out += MBox(v[0], v[1], v[2], v[3], v[4], v[5], sub)
            }
            if (out.isEmpty()) return null to null
            if (out.none { !it.subtract }) return null to "a shape needs at least one box that is not a hole"
            if (out.size > 32) return null to "a shape can have at most 32 boxes"
            return BoxShape(out) to null
        }
    }
}

/** Parsed `blockProperties` / `blockStates` text of a block. */
class BlockStates(propertyText: String, stateText: String, private val el: String, private val modId: String, private val own: TextureHolder, shapeText: String = "") {
    val problems = ArrayList<String>()
    val properties: List<PropType>
    /** Each state: the property conditions it lists (property -> value). */
    private val states: List<LinkedHashMap<PropType, String>>
    val defaults: List<PropEntry>
    /** Shape of each state line (same position as the state line); null = the block's own shape. */
    private val shapes = ArrayList<BoxShape?>()

    init {
        val props = ArrayList<PropType>()
        val defs = ArrayList<PropEntry>()
        val ident = Regex("^[a-z][a-z0-9_]{0,31}$")
        for (raw in propertyText.lines().map { it.trim() }.filter { it.isNotEmpty() }) {
            val t = raw.split(Regex("\\s+"))
            val name = t[0]
            fun bad(why: String) { problems += "block property '$raw': $why" }
            if (!ident.matches(name)) { bad("the name must be lowercase letters, digits and _ (starting with a letter)"); continue }
            if (props.any { it.getName() == "CUSTOM:$name" }) { bad("the name is used twice"); continue }
            val type: PropType? = when (t.getOrNull(1)) {
                "logic" -> if (t.size == 3 && (t[2] == "true" || t[2] == "false")) LogicType(name, t[2] == "true") else { bad("use: name logic true|false"); null }
                "int" -> {
                    val n = t.drop(2).map { it.toIntOrNull() }
                    if (t.size == 5 && n.none { it == null } && n[0]!! < n[1]!! && n[2]!! in n[0]!!..n[1]!! && n[1]!! - n[0]!! <= 31 && n[0]!! >= 0) IntegerType(name, n[0]!!, n[1]!!, n[2]!!)
                    else { bad("use: name int MIN MAX DEFAULT (MIN 0 or more, MIN below MAX, at most 32 values, DEFAULT in range)"); null }
                }
                "enum" -> {
                    val vals = t.getOrNull(2)?.split(",").orEmpty()
                    if (t.size == 4 && vals.size in 2..16 && vals.all { Regex("^[a-z0-9_]+$").matches(it) } && vals.distinct().size == vals.size && t[3] in vals) StringType(name, vals, t[3])
                    else { bad("use: name enum value1,value2,... DEFAULT (2 to 16 different lowercase values, DEFAULT one of them)"); null }
                }
                else -> { bad("the type must be logic, int or enum"); null }
            }
            if (type != null) { props += type; defs += PropEntry(type, type.defaultText()) }
        }
        properties = props
        defaults = defs
        val parsed = ArrayList<LinkedHashMap<PropType, String>>()
        for (raw in stateText.lines().map { it.trim() }.filter { it.isNotEmpty() }) {
            val m = LinkedHashMap<PropType, String>()
            var ok = true
            for (pair in raw.split(",").map { it.trim() }) {
                val name = pair.substringBefore("=", "").trim(); val v = pair.substringAfter("=", "").trim()
                val p = props.firstOrNull { it.getName() == "CUSTOM:$name" }
                if (p == null) { problems += "block state '$raw': there is no property '$name'"; ok = false; break }
                if (!p.accepts(v)) { problems += "block state '$raw': '$v' is not a value of '$name'"; ok = false; break }
                if (p in m) { problems += "block state '$raw': '$name' is listed twice"; ok = false; break }
                m[p] = v
            }
            if (ok) parsed += m
        }
        // per-state shapes: line N of the shape text belongs to line N of the state text (a blank line = no own shape)
        val stateLines = stateText.lines().map { it.trim() }.filter { it.isNotEmpty() }.size
        val shapeLines = if (shapeText.isBlank()) emptyList() else shapeText.lines().map { it.trim() }
        if (shapeLines.count { it.isNotEmpty() } > 0 && shapeLines.size > stateLines) problems += "block state shapes: there are more shape lines (${shapeLines.size}) than state lines ($stateLines)"
        for (i in 0 until stateLines) {
            val line = shapeLines.getOrNull(i).orEmpty()
            val (sh, why) = BoxShape.parse(line, Regex(";"))
            if (why != null) problems += "block state ${i + 1}: $why"
            shapes += sh
        }
        states = parsed
        if (parsed.size > 64) problems += "a block can have at most 64 states"
    }

    val usedProperties: List<PropType> get() = properties.filter { p -> states.any { p in it } }

    /** Texture key of state number [index] (0-based); drawn in the Textures tab. */
    fun stateTextureKey(index: Int) = "${el}_state${index + 1}"
    val stateCount: Int get() = states.size

    private fun holder(i: Int) = TextureHolder(stateTextureKey(i), modId)

    /** Multipart: one part per state line, in order. */
    fun parts(): List<StateModel> = states.mapIndexed { i, m -> StateModel(m, 10, holder(i), own, shapes.getOrNull(i)) }

    /**
     * Not multipart: every combination of the properties the states use (in file order); a combination takes the model of the LAST state whose
     * conditions it satisfies, otherwise it uses the block's own model (render type -1).
     */
    fun combinations(): List<StateModel> {
        val used = usedProperties
        if (used.isEmpty()) return emptyList()
        var combos: List<LinkedHashMap<PropType, String>> = listOf(LinkedHashMap())
        for (p in used) combos = combos.flatMap { c -> p.values().map { v -> LinkedHashMap(c).also { it[p] = v } } }
        if (combos.size > 512) { problems += "the block states give ${combos.size} property combinations; at most 512 are allowed"; return emptyList() }
        return combos.map { c ->
            val hit = states.indexOfLast { s -> s.all { (p, v) -> c[p] == v } }
            // the shape comes from the last matching state line that has its own shape
            val shapeHit = states.indices.lastOrNull { i -> shapes.getOrNull(i) != null && states[i].all { (p, v) -> c[p] == v } }
            val shape = shapeHit?.let { shapes[it] }
            if (hit >= 0) StateModel(c, 10, holder(hit), own, shape) else StateModel(c, -1, null, own, shape)
        }
    }
}
