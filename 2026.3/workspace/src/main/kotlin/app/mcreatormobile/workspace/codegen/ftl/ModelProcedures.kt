package app.mcreatormobile.workspace.codegen.ftl

import app.mcreatormobile.workspace.elements.ModElement

/** A value a procedure can receive. The caller (key bind, command, ...) must have a variable with the same name in scope. */
class MDependency(private val name: String) {
    private val spec = TYPES.getValue(name)
    fun getName() = name
    fun getRawType() = spec.first
    fun getType(workspace: Any?) = spec.second
    companion object {
        val TYPES: Map<String, Pair<String, String>> = linkedMapOf(
            "x" to ("number" to "double"), "y" to ("number" to "double"), "z" to ("number" to "double"),
            "world" to ("world" to "LevelAccessor"), "entity" to ("entity" to "Entity"), "sourceentity" to ("entity" to "Entity"),
            "itemstack" to ("itemstack" to "ItemStack"), "blockstate" to ("blockstate" to "BlockState"), "direction" to ("direction" to "Direction"),
            "amplifier" to ("number" to "double"), "duration" to ("number" to "double"), "amount" to ("number" to "double"), "damagesource" to ("damagesource" to "DamageSource"),
            // values only global triggers provide (the Java type of each is what the trigger's event returns; numbers widen to double)
            "px" to ("number" to "double"), "py" to ("number" to "double"), "pz" to ("number" to "double"),
            "event" to ("event" to "Event"), "immediatesourceentity" to ("entity" to "Entity"), "placedagainst" to ("blockstate" to "BlockState"),
            "text" to ("string" to "String"), "command" to ("string" to "String"),
            "originalexperience" to ("number" to "double"), "droppedexperience" to ("number" to "double"), "distance" to ("number" to "double"),
            "falldistance" to ("number" to "double"), "damagemultiplier" to ("number" to "double"), "damagemodifier" to ("number" to "double"),
            "blockedamount" to ("number" to "double"), "originalblockedamount" to ("number" to "double"), "equipmentslot" to ("number" to "double"),
            "olditemstack" to ("itemstack" to "ItemStack"), "newitemstack" to ("itemstack" to "ItemStack"),
            "newmainhanditem" to ("itemstack" to "ItemStack"), "newoffhanditem" to ("itemstack" to "ItemStack"),
            "isvanillacritical" to ("logic" to "boolean"), "endconquered" to ("logic" to "boolean"),
        )
    }
}

/** What a procedure returns: `number`, `logic`, `string` or `itemstack`. */
class MReturnType(private val raw: String) {
    fun getJavaType(workspace: Any?) = when (raw) { "number" -> "double"; "logic" -> "boolean"; "string" -> "String"; else -> "ItemStack" }
    fun getDefaultValue(workspace: Any?) = when (raw) { "number" -> "0"; "logic" -> "false"; "string" -> "\"\""; else -> "ItemStack.EMPTY" }
    fun raw() = raw
}

/** `procedure` element: a Java method body written by the user, with the listed values passed in. */
class MProcedure(el: ModElement, ref: ModElementRef, modId: String) : ElementData(el, ref, modId), HasProblem {
    /** The stored block script (JSON); empty when the procedure is written as Java code. */
    val blocksJson: String = s("procedureBlocks")
    val usesBlocks: Boolean get() = blocksJson.isNotBlank()
    /** Why the block script cannot be generated; the procedure is then left out and anything calling it is reported. */
    var blockProblem: String? = null
    /** Java written from the block script. */
    var generatedCode: String? = null
    /** The global trigger (an event such as `block_break`) that runs this procedure by itself; `none` when other elements call it. */
    val elementName: String = el.name
    val trigger: String = s("trigger", "none").trim().ifEmpty { "none" }
    /** What the chosen trigger can hand to the procedure; set by the generator after it has read the trigger template. */
    var triggerProvides: Set<String>? = null
    private fun triggerProblem(): String? {
        if (trigger == "none") return null
        val provides = triggerProvides ?: return "the generator has no global trigger '$trigger'"
        val extra = dependencyNames.filter { it !in provides }
        return if (extra.isEmpty()) null else "trigger '$trigger' does not provide ${extra.joinToString()} (it provides ${provides.filter { it in MDependency.TYPES }.joinToString(" ")})"
    }
    override fun problem(): String? = blockProblem ?: triggerProblem() ?: dependencyNames.firstOrNull { it !in MDependency.TYPES }?.let { "unknown dependency '$it' (known: ${MDependency.TYPES.keys.joinToString(" ")})" }
    val dependencyNames: List<String> = s("dependencies").split(Regex("\\s+")).filter { it.isNotEmpty() }.distinct()
    val dependencies: List<MDependency> = dependencyNames.filter { it in MDependency.TYPES }.map { MDependency(it) }
    val returnType: MReturnType? = s("returnType", "none").takeIf { it != "none" }?.let { MReturnType(it) }
    val procedurecode: String get() = generatedCode ?: s("procedureCode")
    val skipDependencyNullCheck = false
    /** Procedures here have no event triggers (they are only called by other elements). */
    val procedurexml: String get() = if (trigger == "none") "no_ext_trigger" else trigger
}

/** A call of a [MProcedure] from another element's slot. */
class ProcedureRef(name: String, private val target: MProcedure) : Procedure(name) {
    override fun getDependencies(workspace: Any?): List<Any> = target.dependencies
    override fun getReturnValueType(workspace: Any?): String = target.returnType?.raw() ?: ""
}

/** All procedures of the workspace; elements look their procedure slots up here while their model is built. */
class ProcedureTable(private val byName: Map<String, MProcedure> = emptyMap(), private val broken: Map<String, String> = emptyMap()) {
    val problems = LinkedHashMap<String, String>()

    /** [raw] is the typed procedure name; [allowed] the dependencies the calling element can provide. */
    fun ref(owner: String, raw: String, allowed: Set<String>, returns: String? = null): Procedure {
        val n = raw.trim()
        if (n.isEmpty()) return Procedure()
        val p = byName[n] ?: run { problems["procedure of '$owner'"] = broken[n]?.let { "procedure '$n' cannot be generated: $it" } ?: "there is no procedure element named '$n'"; return Procedure() }
        val extra = p.dependencyNames.filter { it !in allowed }
        if (extra.isNotEmpty()) {
            problems["procedure of '$owner'"] = "procedure '$n' needs ${extra.joinToString()} but '$owner' only provides ${allowed.joinToString()}"
            return Procedure()
        }
        if (returns != null && p.returnType?.raw() != returns) {
            problems["procedure of '$owner'"] = "procedure '$n' must return ${if (returns == "logic") "a yes/no value" else returns}"
            return Procedure()
        }
        return ProcedureRef(ModElementRef(n, "procedure").getName(), p)
    }

    companion object { var current = ProcedureTable() }
}

/** Shared by the models of elements that can call a procedure. */
fun ElementData.procedure(key: String, owner: String, vararg allowed: String): Procedure =
    ProcedureTable.current.ref(owner, valueOf(key), allowed.toSet())

/** Like [procedure], for a slot that needs the procedure to return a value of type [returns] ("logic", "number", "string"). */
fun ElementData.procedureReturning(key: String, owner: String, returns: String, vararg allowed: String): Procedure =
    ProcedureTable.current.ref(owner, valueOf(key), allowed.toSet(), returns)
