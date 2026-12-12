package app.mcreatormobile.core

enum class Field { NAME, MOD_ID, PACKAGE, VERSION, GENERATOR }

enum class ErrorCode { REQUIRED, INVALID_MOD_ID, INVALID_PACKAGE, UNKNOWN_GENERATOR }

class ValidationException(val errors: Map<Field, ErrorCode>) :
    Exception("Validation failed: " + errors.entries.joinToString { "${it.key}=${it.value}" })

object Validation {
    private val modIdRegex = Regex("^[a-z][a-z0-9_]{1,63}$")
    private val packageRegex = Regex("^[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+$")

    private val reservedModIds = setOf("minecraft", "neoforge", "forge", "fabric", "java")

    private val javaKeywords = setOf(
        "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const",
        "continue", "default", "do", "double", "else", "enum", "extends", "final", "finally", "float",
        "for", "goto", "if", "implements", "import", "instanceof", "int", "interface", "long", "native",
        "new", "package", "private", "protected", "public", "return", "short", "static", "strictfp",
        "super", "switch", "synchronized", "this", "throw", "throws", "transient", "try", "void",
        "volatile", "while", "true", "false", "null", "_",
    )

    fun isValidModId(value: String): Boolean = modIdRegex.matches(value) && value !in reservedModIds

    fun isValidPackage(value: String): Boolean =
        packageRegex.matches(value) && value.split('.').none { it in javaKeywords }

    /** Lower-cases, replaces invalid characters with '_' and guarantees a leading letter. */
    fun suggestModId(name: String): String {
        val cleaned = name.trim().lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
        if (cleaned.isEmpty()) return ""
        val withLetter = if (cleaned.first().isLetter()) cleaned else "mod_$cleaned"
        return withLetter.take(64)
    }
}
