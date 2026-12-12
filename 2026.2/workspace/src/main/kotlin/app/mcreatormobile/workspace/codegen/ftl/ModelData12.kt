package app.mcreatormobile.workspace.codegen.ftl

import java.io.File

/** The scope of a variable as the generator's templates ask for it: `var.getScope().name() == "GLOBAL_WORLD"`. */
class MVarScope(private val n: String) {
    fun name() = n
    override fun toString() = n
}

/** A variable type (`variables/<type>.yaml` of the generator): how each scope declares, reads, writes, gets and sets it. */
class MVarType(private val id: String, private val javaType: String, private val default: String, private val scopes: Map<String, Map<String, String>>) {
    fun getName() = id
    fun getJavaType(workspace: Any?) = javaType
    fun getDefaultValue(workspace: Any?) = default
    /** The scope's code snippets (`init`, `read`, `write`, `get`, `set`); the templates run them with `?interpret`. */
    fun getScopeDefinition(workspace: Any?, scope: String): Map<String, String> = scopes[scope.lowercase()] ?: emptyMap()
    override fun toString() = id
}

/** One `variable` element. */
class MVariable(private val name: String, private val type: MVarType, private val scope: MVarScope, private val value: String) {
    fun getName() = name
    fun getType() = type
    fun getScope() = scope
    fun getValue() = value
}

/** `variable` elements: a type, a scope and a starting value, written through the generator's own `variableslist` template. */
object VariableSpec {
    val TYPES = listOf("logic", "number", "string", "itemstack", "vector")
    val SCOPES = listOf("GLOBAL_WORLD", "GLOBAL_MAP", "PLAYER_LIFETIME", "PLAYER_PERSISTENT", "GLOBAL_SESSION")
    private val JAVA = mapOf("logic" to ("boolean" to "false"), "number" to ("double" to "0"), "string" to ("String" to "\"\""), "itemstack" to ("ItemStack" to "ItemStack.EMPTY"), "vector" to ("Vec3" to "Vec3.ZERO"))
    private val NAME = Regex("^[a-z][a-z0-9_]*$")
    private val RESERVED = setOf("class", "int", "double", "boolean", "float", "long", "short", "byte", "char", "new", "this", "super", "static", "final", "public", "private", "protected", "return", "void", "null", "true", "false", "if", "else", "for", "while", "do", "switch", "case", "default", "break", "continue", "try", "catch", "finally", "throw", "throws", "import", "package", "interface", "enum", "extends", "implements", "instanceof", "abstract", "native", "synchronized", "transient", "volatile", "assert", "goto", "const", "strictfp", "var", "record", "yield", "world", "type")

    /** Reads the generator's `variables/<type>.yaml`; null when the generator has no such type. */
    fun loadType(folders: List<File>, type: String): MVarType? {
        val (java, default) = JAVA[type] ?: return null
        for (dir in folders) {
            val f = File(dir, "variables/$type.yaml")
            if (!f.isFile) continue
            val root = Yaml.parse(f.readText()) as? Map<*, *> ?: continue
            val scopes = (root["scopes"] as? Map<*, *>).orEmpty().entries.associate { (k, v) ->
                k.toString() to (v as? Map<*, *>).orEmpty().entries.associate { (a, b) -> a.toString() to b.toString().trimEnd('\n') }
            }
            return MVarType(type, java, default, scopes)
        }
        return null
    }

    /** The starting value as the generator's variable files want it (a number or true/false as written, a string unescaped), or the reason it is not valid. */
    fun literal(type: String, raw: String): Pair<String?, String?> = when (type) {
        "logic" -> when (raw.trim().lowercase()) { "", "false" -> "false" to null; "true" -> "true" to null; else -> null to "a logic variable starts as true or false" }
        "number" -> if (raw.isBlank()) "0" to null else raw.trim().toDoubleOrNull()?.takeIf { it.isFinite() }?.let { raw.trim() to null } ?: (null to "the starting value '$raw' is not a number")
        "itemstack", "vector" -> "" to null // always start empty / at zero; the generator's file ignores a starting value
        else -> raw to null // the generator's string.yaml puts the quotes and the escapes itself
    }

    fun parse(elementName: String, values: Map<String, String>, folders: List<File>): Pair<MVariable?, String?> {
        if (!NAME.matches(elementName) || elementName in RESERVED) return null to "the variable name must be lower case letters, digits and _, start with a letter, and not be a Java keyword"
        val type = values["variableType"].orEmpty().ifBlank { "number" }.lowercase()
        if (type !in TYPES) return null to "variable type '$type' is not one of ${TYPES.joinToString()}"
        val scope = values["variableScope"].orEmpty().ifBlank { "GLOBAL_WORLD" }.uppercase()
        if (scope !in SCOPES) return null to "variable scope '$scope' is not one of ${SCOPES.joinToString()}"
        val t = loadType(folders, type) ?: return null to "the generator has no variables/$type.yaml"
        if (t.getScopeDefinition(null, scope)["init"] == null) return null to "the generator cannot keep a $type variable with the scope $scope"
        val (lit, why) = literal(type, values["variableValue"].orEmpty())
        if (lit == null) return null to why
        return MVariable(elementName, t, MVarScope(scope), lit) to null
    }
}
