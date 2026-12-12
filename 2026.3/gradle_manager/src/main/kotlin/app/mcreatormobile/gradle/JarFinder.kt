package app.mcreatormobile.gradle

import java.io.File
import java.util.jar.JarFile

/** Locates and validates the real mod JAR produced by a Gradle build (`build/libs`). */
object JarFinder {
    private val ignoredSuffixes = listOf("-sources", "-javadoc", "-dev", "-slim", "-all-dev")

    /** Newest structurally valid candidate JAR in [libsDir], or null if none exists. */
    fun find(libsDir: File): File? =
        libsDir.listFiles { f ->
            f.isFile && f.extension.equals("jar", ignoreCase = true) && f.length() > 0L &&
                ignoredSuffixes.none { f.nameWithoutExtension.endsWith(it) }
        }.orEmpty().asSequence()
            .sortedByDescending { it.lastModified() }
            .firstOrNull(::isValidJar)

    /** A zero-byte or truncated file must never be reported/exported as a successful mod. */
    fun isValidJar(file: File): Boolean {
        if (!file.isFile || file.length() < 22L) return false
        return runCatching {
            JarFile(file).use { jar -> jar.entries().hasMoreElements() }
        }.getOrDefault(false)
    }

    /**
     * Why [jar] is not a usable mod, or null when it looks like one: it must contain compiled classes and the loader's
     * mod description (a build that "succeeds" with an empty or description-less jar would crash the game or be ignored).
     */
    fun modProblem(jar: File): String? = runCatching {
        JarFile(jar).use { j ->
            val names = j.entries().asSequence().map { it.name }.toList()
            val meta = setOf("META-INF/mods.toml", "META-INF/neoforge.mods.toml", "fabric.mod.json", "quilt.mod.json")
            when {
                names.none { it.endsWith(".class") } -> "the jar contains no compiled classes"
                names.none { it in meta } -> "the jar has no mod description (mods.toml / neoforge.mods.toml / fabric.mod.json)"
                else -> null
            }
        }
    }.getOrElse { "the jar cannot be read: ${it.message}" }
}
