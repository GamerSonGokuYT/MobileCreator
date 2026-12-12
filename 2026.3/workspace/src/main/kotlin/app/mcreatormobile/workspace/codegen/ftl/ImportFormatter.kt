package app.mcreatormobile.workspace.codegen.ftl

import java.io.File
import java.util.zip.ZipFile

/** Simple class name -> packages that contain a public top-level class of that name. */
class ClassIndex {
    private val map = HashMap<String, MutableSet<String>>()

    fun add(pkg: String, simple: String) { map.getOrPut(simple) { LinkedHashSet() } += pkg; packages += pkg }
    fun packagesOf(simple: String): Set<String> = map[simple].orEmpty()
    val size get() = map.size
    private val packages = HashSet<String>()
    fun hasPackagePrefix(prefix: String) = packages.any { it == prefix || it.startsWith("$prefix.") }

    /**
     * Indexes at most [maxEntries] classes from one archive to bound memory on mobile devices.
     * The class list of a jar is remembered (keyed by path, size, modification time and limit) so the second index of a
     * build, and later builds of the same session, do not read the same large archives again.
     */
    fun addJar(jar: File, maxEntries: Int = 40_000): Int {
        val key = "${jar.path}|${jar.length()}|${jar.lastModified()}|$maxEntries"
        val cached = jarCache[key]
        if (cached != null) {
            for (e in cached) { val i = e.indexOf('|'); add(e.substring(0, i), e.substring(i + 1)) }
            return cached.size
        }
        val found = ArrayList<String>()
        ZipFile(jar).use { z ->
            val entries = z.entries()
            while (entries.hasMoreElements() && found.size < maxEntries) {
                val n = entries.nextElement().name
                if (!n.endsWith(".class") || '$' in n || n.startsWith("META-INF/") || n.endsWith("package-info.class") || n.endsWith("module-info.class")) continue
                val noExt = n.removeSuffix(".class")
                val slash = noExt.lastIndexOf('/')
                if (slash <= 0) continue
                val pkg = noExt.substring(0, slash).replace('/', '.')
                val simple = noExt.substring(slash + 1)
                add(pkg, simple)
                found += "$pkg|$simple"
            }
        }
        synchronized(jarCache) {
            if (cachedEntries + found.size <= CACHE_LIMIT) { jarCache[key] = found; cachedEntries += found.size }
        }
        return found.size
    }

    companion object {
        private const val CACHE_LIMIT = 700_000
        private val jarCache = java.util.concurrent.ConcurrentHashMap<String, List<String>>()
        private var cachedEntries = 0
        fun clearJarCache() = synchronized(jarCache) { jarCache.clear(); cachedEntries = 0 }
        fun cachedJars(): Int = jarCache.size
    }

    /** Adds `package.Class` lines (the bundled JDK class list). */
    fun addList(lines: Sequence<String>) {
        for (l in lines) { val t = l.trim(); val d = t.lastIndexOf('.'); if (d > 0) add(t.substring(0, d), t.substring(d + 1)) }
    }
}

/**
 * Adds the `import` lines the generator templates leave out (MCreator's own formatter does the same):
 * every capitalised identifier that is not declared in the file, not already imported, not a member access and
 * not in `java.lang` is looked up in the class index. Ambiguous names use the generator's `priority_imports`,
 * then its `duplicates_whitelist` package prefixes; still-ambiguous names stay unimported (the compiler reports them).
 */
class ImportFormatter(
    private val index: ClassIndex,
    private val priority: Map<String, String>,
    private val whitelist: List<String>,
) {
    /** Classes a file declares itself while a Minecraft/loader class has the same name (name -> owning package): their vanilla uses were written out in full. */
    val clashes = java.util.TreeMap<String, String>()

    /** Names used in the formatted files that no import was found for: name -> files using it. */
    val unresolved = java.util.TreeMap<String, MutableSet<String>>()
    var currentFile: String = ""

    fun format(source: String, samePackageClasses: Map<String, Set<String>> = emptyMap()): String {
        val pkg = Regex("(?m)^package\\s+([\\w.]+)\\s*;").find(source)?.groupValues?.get(1) ?: return source
        val existing = Regex("(?m)^import\\s+(static\\s+)?([\\w.*]+)\\s*;[ \\t]*\\r?\\n?").findAll(source).toList()
        val imported = existing.filter { it.groupValues[1].isEmpty() }.map { it.groupValues[2] }.toMutableSet()
        val statics = existing.filter { it.groupValues[1].isNotEmpty() }.map { it.groupValues[2] }
        var body = source.replace(Regex("(?m)^import\\s+[\\w.*\\s]+;[ \\t]*\\r?\\n?"), "")
        body = qualifyClashes(body, pkg, samePackageClasses)
        val code = stripLiterals(body)
        val declared = Regex("\\b(?:class|interface|enum|record)\\s+([A-Z]\\w*)").findAll(code).map { it.groupValues[1] }.toSet() +
            Regex("<\\s*([A-Z]\\w*)\\s+extends\\b").findAll(code).map { it.groupValues[1] }.toSet()
        val importedSimple = imported.filter { !it.endsWith("*") }.map { it.substringAfterLast('.') }.toSet()
        val used = Regex("(?<![\\w.])([A-Z]\\w*)\\b").findAll(code).map { it.groupValues[1] }.toCollection(LinkedHashSet())
        val add = sortedSetOf<String>()
        for (name in used) {
            if (name in declared || name in importedSimple || samePackageClasses[pkg]?.contains(name) == true) continue
            val owner = pick(name, pkg, samePackageClasses)
            if (owner == null) {
                // only things that look like class names (not generic parameters or constants)
                if (name.length >= 3 && name.any { it.isLowerCase() } && name !in JAVA_LANG && index.packagesOf(name).none { it == "java.lang" }) unresolved.getOrPut(name) { java.util.TreeSet() } += currentFile
                continue
            }
            if (owner == pkg || owner == "java.lang") continue
            add += "$owner.$name"
        }
        val all = (imported + add).toSortedSet()
        val header = StringBuilder()
        all.forEach { header.append("import ").append(it).append(";\n") }
        statics.sorted().forEach { header.append("import static ").append(it).append(";\n") }
        val pkgLine = Regex("(?m)^package\\s+[\\w.]+\\s*;[ \\t]*\\r?\\n?").find(body)!!
        val before = body.substring(0, pkgLine.range.last + 1)
        val after = body.substring(pkgLine.range.last + 1).trimStart('\n', '\r')
        return before.trimEnd() + "\n\n" + (if (header.isEmpty()) "" else header.toString() + "\n") + after
    }

    /**
     * A template may declare a class whose name is also a Minecraft class: an armor element called "armor" produces
     * `class ArmorItem extends ArmorItem`, which javac rejects ("cyclic inheritance") because the declared class hides
     * the Minecraft one. The uses that can only mean the Minecraft class are written with their full name:
     *  - the type after `extends`/`implements` in the declaration of the class itself (a class never extends itself), and
     *  - `Name.Member` where Member is a type the file does not declare (`ArmorItem.Type`).
     * Uses that mean the declared class (`Helmet extends ArmorItem`, `ArmorItem.Helmet::new`) stay as they are.
     */
    private fun qualifyClashes(source: String, pkg: String, same: Map<String, Set<String>>): String {
        val code = stripLiterals(source)
        val topLevel = Regex("(?m)^(?:(?:public|abstract|final|sealed)\\s+)*(?:class|interface|enum|record)\\s+([A-Z]\\w*)").findAll(code).map { it.groupValues[1] }.toList()
        if (topLevel.isEmpty()) return source
        val declared = Regex("\\b(?:class|interface|enum|record)\\s+([A-Z]\\w*)").findAll(code).map { it.groupValues[1] }.toSet()
        var out = source
        for (c in topLevel) {
            val owner = pick(c, pkg, same)?.takeIf { it != pkg && it != "java.lang" } ?: continue
            val full = "$owner.$c"
            var changed = false
            var skip = literalRanges(out)
            out = Regex("\\b((?:class|interface|enum)\\s+$c\\b)([^{;]*)\\{").replace(out) { m ->
                if (skip.any { m.range.first in it }) return@replace m.value
                val head = m.groupValues[2]
                val at = Regex("\\b(?:extends|implements)\\b").find(head)
                if (at == null) m.value else {
                    val fixed = head.substring(0, at.range.first) + head.substring(at.range.first).replace(Regex("(?<![\\w.])$c(?![\\w])"), full)
                    if (fixed != head) changed = true
                    m.groupValues[1] + fixed + "{"
                }
            }
            skip = literalRanges(out)
            out = Regex("(?<![\\w.])$c\\.([A-Z][a-z]\\w*)\\b").replace(out) { m ->
                if (m.groupValues[1] in declared || skip.any { m.range.first in it }) m.value else { changed = true; "$full.${m.groupValues[1]}" }
            }
            if (changed) clashes[c] = owner
        }
        return out
    }

    private fun pick(name: String, pkg: String, same: Map<String, Set<String>>): String? {
        priority[name]?.let { return it }
        val c = index.packagesOf(name).filter { it != "java.lang" }
        if (c.isEmpty()) return null
        if (c.size == 1) return c.first()
        val w = c.filter { p -> whitelist.any { p == it || p.startsWith("$it.") } }
        return if (w.size == 1) w.first() else null
    }

    /** Where string, char and comment text sits in [s] (same scanning rules as [stripLiterals]); code is never rewritten there. */
    private fun literalRanges(s: String): List<IntRange> {
        val out = ArrayList<IntRange>()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            val start = i
            when {
                s.startsWith("//", i) -> { while (i < s.length && s[i] != '\n') i++; out += start until i }
                s.startsWith("/*", i) -> { val e = s.indexOf("*/", i + 2); i = if (e < 0) s.length else e + 2; out += start until i }
                c == '"' -> {
                    if (s.startsWith("\"\"\"", i)) { val e = s.indexOf("\"\"\"", i + 3); i = if (e < 0) s.length else e + 3 }
                    else { i++; while (i < s.length && s[i] != '"') { if (s[i] == '\\') i++; i++ }; i++ }
                    out += start until minOf(i, s.length)
                }
                c == '\'' -> { i++; while (i < s.length && s[i] != '\'') { if (s[i] == '\\') i++; i++ }; i++; out += start until minOf(i, s.length) }
                else -> i++
            }
        }
        return out
    }

    private fun stripLiterals(s: String): String {
        val out = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                s.startsWith("//", i) -> { while (i < s.length && s[i] != '\n') i++ }
                s.startsWith("/*", i) -> { val e = s.indexOf("*/", i + 2); i = if (e < 0) s.length else e + 2; out.append(' ') }
                c == '"' -> {
                    if (s.startsWith("\"\"\"", i)) { val e = s.indexOf("\"\"\"", i + 3); i = if (e < 0) s.length else e + 3 }
                    else { i++; while (i < s.length && s[i] != '"') { if (s[i] == '\\') i++; i++ }; i++ }
                    out.append("\"\"")
                }
                c == '\'' -> { i++; while (i < s.length && s[i] != '\'') { if (s[i] == '\\') i++; i++ }; i++; out.append("' '") }
                else -> { out.append(c); i++ }
            }
        }
        return out.toString()
    }
}

object ClassIndexBuilder {
    private const val CLASSPATH_ENTRY_LIMIT = 450_000

    /**
     * Builds a bounded index for Android. The previous implementation walked the entire Gradle
     * cache and could inspect hundreds of large archives in the app process, causing Android to
     * kill the app before Gradle even started. Candidate discovery, archive size, archive count,
     * and classes per archive are now all capped. More relevant Minecraft/loader jars are scanned
     * first; unrelated Gradle implementation jars are never considered.
     */
    fun build(
        jdkList: Sequence<String>,
        jarRoots: List<File>,
        maxJars: Int = 60,
        maxJarBytes: Long = 64L * 1024 * 1024,
        maxEntriesPerJar: Int = 10_000,
        maxTotalEntries: Int = 120_000,
        /** the project's real compile classpath (from Gradle): indexed first and without the discovery limits */
        classpathJars: List<File> = emptyList(),
    ): ClassIndex {
        val idx = ClassIndex()
        idx.addList(jdkList)
        var cpEntries = 0
        for (jar in classpathJars) {
            if (cpEntries >= CLASSPATH_ENTRY_LIMIT) break
            cpEntries += runCatching { idx.addJar(jar, minOf(80_000, CLASSPATH_ENTRY_LIMIT - cpEntries)) }.getOrDefault(0)
        }
        val skip = listOf("/jars-", "/transforms-", "/kotlin-dsl", "/generated-gradle-jars", "/daemon/", "/wrapper/", "/modules-2/metadata-")
        val wanted = listOf(
            "/net.minecraft/", "/net.neoforged/", "/net.minecraftforge/", "/net.fabricmc/", "/net.fabricmc.fabric-api/",
            "/com.mojang/", "/org.spongepowered/", "/org.jetbrains/", "/dev.architectury/"
        )
        // Loader build caches hold the Minecraft jar itself (and the remapped Fabric API): every jar there is relevant.
        // Fabric Loom keeps them in `caches/fabric-loom` or the project's `.gradle/loom-cache`, ForgeGradle in `forge_gradle`.
        val trusted = listOf("/fabric-loom/", "/loom-cache/", "/forge_gradle/", "/neoformruntime/", "/minecraftMaven/", "/remapped_mods/", "/build/moddev", "/build/loom")
        fun isTrusted(path: String) = trusted.any { path.contains(it) }
        val candidates = LinkedHashMap<String, File>()
        for (root in jarRoots.filter { it.isDirectory }) {
            val rootPath = root.path.replace('\\', '/')
            val isProjectModdevRoot = rootPath.contains("/build/moddev")
            val walk = root.walkTopDown().maxDepth(9)
                .onEnter { d -> skip.none { d.path.replace('\\', '/').contains(it) } }
            for (f in walk) {
                if (candidates.size >= maxJars * 8) break
                if (!f.isFile || f.extension != "jar" || f.name.endsWith("-sources.jar") || f.name.endsWith("-javadoc.jar")) continue
                val path = f.path.replace('\\', '/')
                val isTrusted = isTrusted(path)
                if (f.length() !in 1..(if (isTrusted) maxOf(maxJarBytes, 200L * 1024 * 1024) else maxJarBytes)) continue
                if (isProjectModdevRoot || isTrusted || wanted.any { path.contains(it) }) candidates[path] = f
            }
        }
        val ordered = candidates.values.sortedWith(
            compareByDescending<File> { f -> if (isTrusted(f.path.replace('\\', '/'))) 1 else 0 }
                .thenByDescending { f -> wanted.count { f.path.replace('\\', '/').contains(it) } }
                .thenBy { it.length() }
                .thenBy { it.path }
        )
        var totalEntries = 0
        for (jar in ordered.take(maxJars)) {
            val remaining = maxTotalEntries - totalEntries
            if (remaining <= 0) break
            // The Minecraft jar alone has far more than 10,000 classes; jars from loader caches get a larger share.
            val perJar = if (isTrusted(jar.path.replace('\\', '/'))) maxOf(maxEntriesPerJar, 60_000) else maxEntriesPerJar
            val added = runCatching { idx.addJar(jar, minOf(perJar, remaining)) }.getOrDefault(0)
            totalEntries += added
        }
        return idx
    }

}

/** java.lang needs no import, and the class index holds Minecraft/mod-loader jars, not the JDK. */
private val JAVA_LANG = setOf("String", "Object", "Class", "Thread", "Runnable", "Math", "StrictMath", "Integer", "Long", "Double", "Float", "Boolean", "Byte",
            "Short", "Character", "Number", "Void", "StringBuilder", "StringBuffer", "System", "Runtime", "Process", "Iterable", "Comparable", "Enum", "Record",
            "CharSequence", "AutoCloseable", "Cloneable", "Throwable", "Exception", "Error", "RuntimeException", "IllegalArgumentException", "IllegalStateException",
            "NullPointerException", "UnsupportedOperationException", "InterruptedException", "ClassCastException", "ArithmeticException", "NumberFormatException",
            "IndexOutOfBoundsException", "ArrayIndexOutOfBoundsException", "CloneNotSupportedException", "AssertionError", "StackTraceElement", "ThreadLocal",
            "ClassLoader", "Override", "Deprecated", "FunctionalInterface", "SuppressWarnings", "SafeVarargs")
