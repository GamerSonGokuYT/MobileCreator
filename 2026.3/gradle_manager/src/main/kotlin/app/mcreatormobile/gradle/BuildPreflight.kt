package app.mcreatormobile.gradle

import java.io.File
import java.net.InetSocketAddress
import java.net.Socket

data class PreflightReport(
    val fatal: List<String>,
    val warnings: List<String>,
    /** True when no download host answers but the dependency cache already holds Minecraft: build with `--offline`. */
    val useOffline: Boolean,
    val memory: MemoryPlan,
    val notes: List<String>,
) {
    val ok get() = fatal.isEmpty()
    fun text() = buildString {
        notes.forEach { append(it).append('\n') }
        warnings.forEach { append("WARNING: ").append(it).append('\n') }
        fatal.forEach { append("STOP: ").append(it).append('\n') }
    }
}

/** Checks, before Gradle starts, the conditions that otherwise make a long build die half way. */
class BuildPreflight(
    private val layout: RuntimeLayout,
    private val availableMb: () -> Int,
    private val connect: (host: String, port: Int) -> Boolean = ::tcpReachable,
    private val hosts: List<String> = listOf("repo.maven.apache.org", "maven.neoforged.net", "maven.minecraftforge.net", "libraries.minecraft.net"),
    private val freeBytes: () -> Long = { layout.root.apply { mkdirs() }.usableSpace },
) {
    companion object {
        const val MIN_FREE_BYTES = 1_500L * 1024 * 1024
        fun tcpReachable(host: String, port: Int): Boolean = try {
            Socket().use { it.connect(InetSocketAddress(host, port), 5_000); true }
        } catch (_: Exception) { false }
    }

    private fun cachePopulated(): Boolean =
        File(layout.dependencyCache, "files-2.1").list()?.isNotEmpty() == true

    fun run(userHeapMb: Int, userWorkers: Int): PreflightReport {
        val fatal = ArrayList<String>(); val warnings = ArrayList<String>(); val notes = ArrayList<String>()
        val avail = availableMb()
        val plan = MemoryBudget.plan(avail, userHeapMb, userWorkers)
        warnings += plan.warnings
        notes += "Memory: " + plan.summary(avail)
        val free = freeBytes()
        notes += "Free storage: ${free / (1024 * 1024)} MB"
        if (free < MIN_FREE_BYTES) fatal += "Only ${free / (1024 * 1024)} MB of storage is free; a build needs at least ${MIN_FREE_BYTES / (1024 * 1024)} MB. Free some space and build again."
        val reachable = hosts.filter { connect(it, 443) }
        notes += "Reachable download hosts: ${reachable.size}/${hosts.size}"
        var offline = false
        if (reachable.isEmpty()) {
            if (cachePopulated()) {
                offline = true
                warnings += "No download host is reachable; building offline from the dependency cache."
            } else fatal += "No internet connection to the download servers and nothing cached yet. Connect to the network and build again."
        } else if (reachable.size < hosts.size) {
            warnings += "Some download hosts are not reachable (${(hosts - reachable.toSet()).joinToString()}); the build may fail while downloading."
        }
        return PreflightReport(fatal, warnings, offline, plan, notes)
    }
}
