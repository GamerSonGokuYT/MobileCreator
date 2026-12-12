package app.mcreatormobile.gradle

data class TermuxPackage(
    val name: String,
    val version: String,
    val depends: List<String>,
    val filename: String,
    val size: Long,
    val sha256: String,
)

class PackageNotFoundException(val packageName: String) : Exception("Package not found in index: $packageName")

/** Parsed apt `Packages` index of the Termux repository (Android/bionic builds of OpenJDK). */
class TermuxIndex(private val packages: Map<String, TermuxPackage>) {

    fun find(name: String): TermuxPackage? = packages[name]

    /**
     * Returns [roots] plus all their dependencies, dependencies first, skipping names in [installed].
     * For `a | b` alternatives the first alternative is used.
     */
    fun resolve(roots: List<String>, installed: Set<String> = emptySet()): List<TermuxPackage> {
        val ordered = LinkedHashMap<String, TermuxPackage>()
        val visiting = HashSet<String>()
        fun visit(name: String) {
            if (name in installed || name in ordered || !visiting.add(name)) return
            val pkg = packages[name] ?: throw PackageNotFoundException(name)
            pkg.depends.forEach { visit(it) }
            ordered[name] = pkg
        }
        roots.forEach { visit(it) }
        return ordered.values.toList()
    }

    companion object {
        fun parse(text: String): TermuxIndex {
            val map = HashMap<String, TermuxPackage>()
            for (stanza in text.split(Regex("\\r?\\n\\r?\\n"))) {
                if (stanza.isBlank()) continue
                val fields = HashMap<String, String>()
                var last: String? = null
                for (line in stanza.lines()) {
                    if (line.isEmpty()) continue
                    if (line[0] == ' ' || line[0] == '\t') {
                        last?.let { fields[it] = fields[it] + "\n" + line.trim() }
                    } else {
                        val i = line.indexOf(':')
                        if (i <= 0) continue
                        last = line.substring(0, i)
                        fields[last] = line.substring(i + 1).trim()
                    }
                }
                val name = fields["Package"] ?: continue
                val filename = fields["Filename"] ?: continue
                val sha = fields["SHA256"] ?: continue
                val size = fields["Size"]?.toLongOrNull() ?: continue
                map[name] = TermuxPackage(
                    name = name,
                    version = fields["Version"].orEmpty(),
                    depends = parseDepends(fields["Depends"].orEmpty()),
                    filename = filename, size = size, sha256 = sha,
                )
            }
            return TermuxIndex(map)
        }

        internal fun parseDepends(raw: String): List<String> =
            raw.split(',').mapNotNull { entry ->
                val first = entry.split('|').first().trim()
                first.substringBefore('(').trim().takeIf { it.isNotEmpty() }
            }
    }
}
