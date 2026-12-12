package app.mcreatormobile.gradle

import java.io.File

/**
 * A build that was killed (low memory, app closed, power) can leave half-written files in Gradle's cache. Gradle then keeps
 * failing on them until they are removed. The healer reads the failed log, removes exactly the broken files (never the whole
 * cache, so completed downloads stay) and reports what it removed so the build can be retried.
 */
object CacheHealer {
    private val CORRUPT_METADATA = Regex("Could not read workspace metadata|Could not read entry|metadata\\.bin|Failed to (?:load|read) (?:cache|snapshot)|Corrupt(?:ed)? (?:cache|index|entry)|Timeout waiting to lock .*(?:transforms|jars)", RegexOption.IGNORE_CASE)
    private val BROKEN_ZIP = Regex("zip END header not found|ZipException|error in opening zip file|Not in GZIP format|Premature end of (?:Content-Length|chunk)|Unexpected end of ZLIB|Checksum (?:mismatch|failed)|invalid (?:LOC|CEN) header", RegexOption.IGNORE_CASE)
    private val PATH = Regex("/[^\\s'\"():<>]+")

    /** Removes what the log shows to be broken and returns the removed paths (empty when nothing was wrong that this can fix). */
    fun heal(log: String, gradleUserHome: File): List<String> {
        val root = gradleUserHome.absoluteFile
        val caches = File(root, "caches")
        if (!caches.isDirectory) return emptyList()
        val removed = LinkedHashSet<String>()
        fun inside(f: File) = f.absoluteFile.path.startsWith(root.path + File.separator)

        val lines = log.lineSequence().toList()
        var zipProblem = false
        lines.forEach { line ->
            if (BROKEN_ZIP.containsMatchIn(line)) zipProblem = true
            if (CORRUPT_METADATA.containsMatchIn(line)) {
                PATH.findAll(line).map { File(it.value) }.filter { inside(it) }.forEach { p ->
                    // the cache entry is the folder holding the damaged file (transforms-4/<hash>/metadata.bin)
                    val target = if (p.isFile || p.name.contains('.')) p.parentFile else p
                    if (target != null && inside(target) && target.parentFile?.name?.let { it.startsWith("transforms-") || it.startsWith("jars-") || it == "generated-gradle-jars" || it.startsWith("modules-2") } == true && target.deleteRecursively()) removed += target.path
                }
            }
        }
        if (zipProblem) {
            // named files first, then any jar in the dependency cache that is empty or cut off
            lines.filter { BROKEN_ZIP.containsMatchIn(it) || it.contains(".jar") }.flatMap { l -> PATH.findAll(l).map { File(it.value) }.toList() }
                .filter { inside(it) && it.isFile && it.extension in setOf("jar", "zip") && !JarFinder.isValidJar(it) }
                .forEach { if (it.delete()) removed += it.path }
            File(caches, "modules-2/files-2.1").takeIf { it.isDirectory }?.walkTopDown()?.maxDepth(5)?.take(60_000)
                ?.filter { it.isFile && it.extension == "jar" && !JarFinder.isValidJar(it) }?.toList()
                ?.forEach { if (it.delete()) removed += it.path }
        }
        return removed.toList()
    }
}
