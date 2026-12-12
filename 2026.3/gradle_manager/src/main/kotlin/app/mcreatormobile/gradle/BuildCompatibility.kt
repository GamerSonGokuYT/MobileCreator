package app.mcreatormobile.gradle

/** The Java and Gradle versions a build will use, and why they differ from what the generator declares. */
data class ResolvedToolchain(val java: Int, val gradle: String, val notes: List<String>)

/**
 * Picks a Java and Gradle version that fit the Minecraft version, whatever the generator package declares.
 * Generator packages are written by many people: some declare nothing, some declare Java 21 for a Minecraft version
 * that needs 17, some use Fabric-style build scripts without `JavaLanguageVersion`. This keeps the choice inside
 * what Minecraft and Gradle actually support, and tells the user when it overrides the generator.
 */
object BuildCompatibility {
    /** Java versions Minecraft supports: 1.18–1.20.4 = 17, 1.20.5–1.21.x = 21, 26.x and newer = 25. */
    fun minecraftJava(mc: String): Int? {
        val p = mc.split('.').mapNotNull { it.toIntOrNull() }
        if (p.size < 2) return null
        val (a, b) = p[0] to p[1]; val c = p.getOrNull(2) ?: 0
        return when {
            a >= 26 -> 25
            a != 1 -> null
            b <= 16 -> 8
            b == 17 -> 16
            b in 18..19 -> 17
            b == 20 -> if (c <= 4) 17 else 21
            b >= 21 -> 21
            else -> null
        }
    }

    /** Java version named by a build script (`build.gradle`/`.kts`) or `gradle.properties`; null when none is stated. */
    fun declaredJava(buildScript: String?, gradleProperties: String?): Int? {
        buildScript?.let { s ->
            Regex("JavaLanguageVersion\\.of\\(\\s*(\\d+)\\s*\\)").find(s)?.groupValues?.get(1)?.toIntOrNull()?.let { return it }
            val found = ArrayList<Int>()
            Regex("release(?:\\.set\\()?\\s*=?\\s*(\\d{1,2})\\b").findAll(s).forEach { found += it.groupValues[1].toInt() }
            Regex("VERSION_(1_)?(\\d+)").findAll(s).forEach { found += it.groupValues[2].toInt() }
            Regex("(?:source|target)Compatibility\\s*=\\s*['\"]?(\\d{1,2})['\"]?\\s*$", RegexOption.MULTILINE).findAll(s).forEach { found += it.groupValues[1].toInt() }
            found.filter { it in 8..40 }.maxOrNull()?.let { return it }
        }
        return gradleProperties?.let { Regex("(?m)^\\s*java[_.]?version\\s*=\\s*(\\d{1,2})\\b").find(it)?.groupValues?.get(1)?.toIntOrNull() }
    }

    fun declaredGradle(wrapperProperties: String?): String? =
        wrapperProperties?.let { Regex("gradle-(\\d+(?:\\.\\d+){1,2}(?:-[A-Za-z0-9.]+)?)-(?:bin|all)\\.zip").find(it)?.groupValues?.get(1) }

    private fun gradleAtLeast(v: String, major: Int, minor: Int): Boolean {
        val p = v.split('.', '-').mapNotNull { it.toIntOrNull() }
        val a = p.getOrElse(0) { 0 }; val b = p.getOrElse(1) { 0 }
        return a > major || (a == major && b >= minor)
    }

    fun resolve(minecraft: String, declaredJava: Int?, declaredGradle: String?, profile: GeneratorProfile? = null): ResolvedToolchain {
        val notes = ArrayList<String>()
        val need = minecraftJava(minecraft)
        var java = declaredJava ?: need ?: 21.also { notes += "Java version unknown for Minecraft $minecraft; using 21." }
        if (declaredJava == null && need != null) notes += "The generator does not state a Java version; Minecraft $minecraft needs Java $need."
        if (need != null) {
            if (java < need) { notes += "The generator declares Java $java but Minecraft $minecraft needs Java $need; using $need."; java = need }
            val upper = when (need) { 17 -> 17; 21 -> 21; else -> null }
            if (upper != null && java > upper) { notes += "The generator declares Java $java but Minecraft $minecraft is built with Java $upper; using $upper."; java = upper }
        }
        var gradle = declaredGradle
        if (gradle == null) {
            gradle = profile?.fallbackGradle ?: if (java >= 25) "9.7.0" else "8.14.3"
            notes += "The generator has no Gradle wrapper version; using Gradle $gradle (${profile?.buildTool?.let { "fits $it and " } ?: "fits "}Java $java)."
        } else {
            if (java >= 25 && !gradleAtLeast(gradle, 9, 1)) { notes += "Gradle $gradle cannot run Java $java; using Gradle 9.7.0."; gradle = "9.7.0" }
            else if (java < 17 && gradleAtLeast(gradle, 9, 0)) { notes += "Gradle $gradle needs Java 17+; using Gradle 8.14.3 for Java $java."; gradle = "8.14.3" }
        }
        profile?.let { notes += "Profile: ${it.label}, Java $java, Gradle $gradle; first build may take ${it.coldBuildMinutes.first}-${it.coldBuildMinutes.last} minutes (estimate)." ; notes += it.notes }
        return ResolvedToolchain(java, gradle, notes)
    }

    /** Rewrites the Java version in a build script to [java], so the project asks for the Java that will be installed. */
    fun patchBuildScript(script: String, java: Int): String = script
        .replace(Regex("JavaLanguageVersion\\.of\\(\\s*\\d+\\s*\\)"), "JavaLanguageVersion.of($java)")
        .replace(Regex("(release(?:\\.set\\()?\\s*=?\\s*)\\d{1,2}\\b")) { it.groupValues[1] + java }
        .replace(Regex("VERSION_(?:1_)?\\d+"), "VERSION_$java")

    /**
     * Generator settings scripts apply the foojay resolver, which downloads a JDK when Gradle finds no matching one.
     * On Android that download can never work (and the failure hides the real cause), so the plugin and any
     * `toolchainManagement` block are removed: Gradle then only uses the JDK this app installed.
     */
    fun patchSettingsScript(script: String): String {
        var out = script.lines().filterNot { l -> l.contains("foojay-resolver") }.joinToString("\n")
        // toolchainManagement { jvm { javaRepositories { repository('foojay') { resolverClass = ... } } } }
        out = removeBlock(out, "toolchainManagement")
        return out
    }

    private fun removeBlock(text: String, name: String): String {
        val m = Regex("(?m)^[ \\t]*" + name + "\\s*\\{").find(text) ?: return text
        var depth = 0; var i = m.range.last
        while (i < text.length) {
            when (text[i]) { '{' -> depth++; '}' -> { depth--; if (depth == 0) return removeBlock(text.substring(0, m.range.first) + text.substring(i + 1).trimStart('\n', '\r'), name) } }
            i++
        }
        return text
    }

    /** Gradle properties that make Gradle use exactly one JDK and never try to download another. */
    fun toolchainProperties(javaHome: String, otherHomes: List<String> = emptyList()): Map<String, String> = mapOf(
        "org.gradle.java.installations.auto-download" to "false",
        "org.gradle.java.installations.auto-detect" to "false",
        // every installed JDK, not only the one that runs Gradle: build tools often ask for a newer Java than the mod needs
        // (a Java 17 mod whose Minecraft tooling runs on Java 21), and Gradle can only use what it is told about
        "org.gradle.java.installations.paths" to (listOf(javaHome) + otherHomes).distinct().joinToString(","),
    )
}
