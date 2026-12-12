package app.mcreatormobile.gradle

enum class DiagnosisKind { OUT_OF_MEMORY, KILLED, CERTIFICATE, NETWORK, DISK_FULL, JAVA_VERSION, SOURCE_ERROR, DEPENDENCY, UNKNOWN }

/** A finding in a failed build log: what it probably is, a one-line explanation and what the user can do. */
data class Diagnosis(val kind: DiagnosisKind, val title: String, val advice: String, val evidence: String = "")

/**
 * Reads a Gradle log and names the most likely cause. Matching is on the real messages the JVM, Gradle and javac print;
 * if nothing matches it says so instead of guessing.
 */
object BuildDiagnosis {
    private val rules: List<Triple<DiagnosisKind, Regex, Pair<String, String>>> = listOf(
        Triple(DiagnosisKind.OUT_OF_MEMORY, Regex("OutOfMemoryError|GC overhead limit|Java heap space|Metaspace|Could not reserve enough space|insufficient memory", RegexOption.IGNORE_CASE),
            "Out of memory" to "Raise the Gradle heap in Settings (2048 MB or more), close other apps, then build again."),
        Triple(DiagnosisKind.KILLED, Regex("Gradle build daemon disappeared|daemon.*(was killed|unexpectedly)|\\bKilled\\b|exit(?:ed)? (?:with )?(?:code|value) 137|signal 9", RegexOption.IGNORE_CASE),
            "Android stopped the build process" to "Keep the app open on screen during the build, disable battery optimisation for this app and close other apps. On Android 12+ also turn off 'Disable child process restrictions' under Developer options if available."),
        Triple(DiagnosisKind.CERTIFICATE, Regex("PKIX path building failed|unable to find valid certification path|trustAnchors parameter must be non-empty|SSLHandshakeException|CertificateException|SSLException", RegexOption.IGNORE_CASE),
            "HTTPS certificate problem" to "The Java runtime did not trust the download server. Check that the phone date and time are correct and that no VPN/proxy rewrites HTTPS, then build again."),
        Triple(DiagnosisKind.DISK_FULL, Regex("No space left on device|ENOSPC|disk quota", RegexOption.IGNORE_CASE),
            "Storage is full" to "Free several GB of storage (a Minecraft build needs about 3 GB) and build again."),
        Triple(DiagnosisKind.NETWORK, Regex("UnknownHostException|Connection (?:timed out|reset|refused)|SocketTimeoutException|Read timed out|Could not GET|Network is unreachable|ConnectException", RegexOption.IGNORE_CASE),
            "Network problem" to "A download failed. Check the connection (try Wi-Fi) and build again; completed downloads are kept."),
        Triple(DiagnosisKind.JAVA_VERSION, Regex("Unsupported class file major version|invalid source release|invalid target release|requires Java \\d+|UnsupportedClassVersionError|Toolchain installation|No matching toolchains|Cannot find a Java installation|JavaToolchain(?:Query|Provisioning)Service|ToolchainDownload|Toolchain auto-provisioning|Toolchain download repositories", RegexOption.IGNORE_CASE),
            "Java version mismatch" to "Gradle asked for a Java version it could not use and cannot download one on Android. Re-run the environment setup for this generator; if it repeats, send the full report (it names the Java version Gradle asked for)."),
        Triple(DiagnosisKind.SOURCE_ERROR, Regex("error: (?:cannot find symbol|package .* does not exist|incompatible types|';' expected|class, interface, enum, or record expected)|Compilation failed|compileJava FAILED|What went wrong:\\s*Execution failed for task ':compileJava'", RegexOption.IGNORE_CASE),
            "Generated code does not compile" to "See the first 'error:' lines below for the file and line. Copy the report and send it so the generator template can be fixed."),
        Triple(DiagnosisKind.DEPENDENCY, Regex("Could not resolve|Could not find [\\w.:-]+|Plugin .* was not found|Could not download", RegexOption.IGNORE_CASE),
            "A dependency could not be resolved" to "Gradle could not fetch a library or plugin. Check the connection and build again."),
    )

    fun diagnose(log: String): List<Diagnosis> {
        val found = ArrayList<Diagnosis>()
        for ((kind, re, text) in rules) {
            val m = re.find(log) ?: continue
            val start = log.lastIndexOf('\n', m.range.first).let { if (it < 0) 0 else it + 1 }
            val end = log.indexOf('\n', m.range.last).let { if (it < 0) log.length else it }
            found += Diagnosis(kind, text.first, text.second, log.substring(start, end).trim().take(300))
        }
        return found
    }

    /** First javac error lines (`File.java:12: error: …`) to show which generated file broke. */
    fun javacErrors(log: String, max: Int = 8): List<String> =
        Regex("^.*\\.java:\\d+: error: .*$", RegexOption.MULTILINE).findAll(log).map { it.value.trim().take(300) }.distinct().take(max).toList()

    /** Many "cannot find symbol" errors for well-known Minecraft classes mean imports are missing, not that the code is wrong. */
    fun missingImports(log: String): Boolean {
        val known = setOf("Player", "BlockPos", "BlockState", "Entity", "ItemStack", "Level", "Event", "EventFactory", "ResourceLocation")
        val symbols = Regex("symbol:\\s+class (\\w+)").findAll(log).map { it.groupValues[1] }.toList()
        return symbols.size >= 5 && symbols.count { it in known } >= 3
    }

    fun report(log: String): String {
        val ds = diagnose(log)
        val errs = javacErrors(log)
        val imports = if (missingImports(log))
            "Missing imports: the generator could not find the Minecraft/loader classes to import (class index was empty). This is a build-tool problem, not a mistake in your elements.\n" else ""
        if (ds.isEmpty() && errs.isEmpty()) return imports +  "Diagnosis: no known cause matched. Copy this whole report and send it."
        return buildString {
            append(imports)
            append("Diagnosis\n")
            ds.forEachIndexed { i, d ->
                append("${i + 1}. ${d.title}: ${d.advice}\n")
                if (d.evidence.isNotEmpty()) append("   > ${d.evidence}\n")
            }
            if (errs.isNotEmpty()) { append("Compile errors:\n"); errs.forEach { append("  $it\n") } }
        }
    }
}
