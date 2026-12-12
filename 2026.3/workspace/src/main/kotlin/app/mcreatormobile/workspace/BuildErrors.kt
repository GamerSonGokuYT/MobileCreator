package app.mcreatormobile.workspace

/** One compiler error from a build log, tied to the element whose generated class it is in (when that can be told). */
data class BuildError(val element: String?, val file: String, val line: Int, val message: String)

/**
 * Reads `javac` errors (`/path/File.java:12: error: message`) out of a Gradle log and names the element each one belongs to,
 * by matching the CamelCase of the element names against the class file name (`RubyBlockBlock.java` -> `ruby_block`).
 */
object BuildErrors {
    private val LINE = Regex("""([^\s:]+\.java):(\d+): error: (.+)""")

    private fun camel(n: String) = n.split('_', '-', ' ').filter { it.isNotEmpty() }.joinToString("") { it.replaceFirstChar { c -> c.uppercase() } }

    fun parse(log: String, elementNames: Collection<String>, limit: Int = 12): List<BuildError> {
        val byLength = elementNames.sortedByDescending { it.length }
        val seen = HashSet<String>()
        val out = ArrayList<BuildError>()
        for (m in LINE.findAll(log)) {
            val file = m.groupValues[1].substringAfterLast('/').substringAfterLast('\\')
            val msg = m.groupValues[3].trim()
            if (!seen.add("$file:${m.groupValues[2]}:$msg")) continue
            val cls = file.removeSuffix(".java")
            val el = byLength.firstOrNull { cls.contains(camel(it)) }
            out += BuildError(el, file, m.groupValues[2].toInt(), msg)
            if (out.size >= limit) break
        }
        return out
    }
}
