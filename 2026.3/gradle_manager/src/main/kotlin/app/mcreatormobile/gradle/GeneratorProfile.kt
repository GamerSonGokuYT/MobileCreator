package app.mcreatormobile.gradle

enum class ModLoader { FORGE, NEOFORGE, FABRIC, OTHER }

/**
 * What the build needs from the selected generator: which loader and Minecraft version it targets, the Java and Gradle
 * that fit, how much memory it wants and how long a cold first build may take. Detected from the generator id
 * (`forge-1.20.1`, `neoforge-1.21.8`, `fabric-26.2`), so choosing another generator switches the whole profile.
 *
 * The Gradle fallbacks and time budgets come from what each loader's build plugin supports and are estimates: they are
 * used only when the generator does not declare its own Gradle version, and none has been confirmed by a build on a phone.
 */
data class GeneratorProfile(
    val generatorId: String, val loader: ModLoader, val minecraft: String, val java: Int,
    val fallbackGradle: String, val buildTool: String, val wantedHeapMb: Int,
    /** the cold first build (downloads, decompiling and remapping Minecraft) may legitimately run this long */
    val timeoutMinutes: Int, val coldBuildMinutes: IntRange, val notes: List<String>,
) {
    val timeoutMs: Long get() = timeoutMinutes * 60_000L
    val label: String get() = "${loader.name.lowercase().replaceFirstChar { it.uppercase() }} $minecraft ($buildTool)"
}

object GeneratorProfiles {
    private val VERSION = Regex("(\\d+\\.\\d+(?:\\.\\d+|\\.x)?)$")

    fun loaderOf(id: String): ModLoader = when {
        id.startsWith("neoforge") -> ModLoader.NEOFORGE
        id.startsWith("forge") -> ModLoader.FORGE
        id.startsWith("fabric") -> ModLoader.FABRIC
        else -> ModLoader.OTHER
    }

    /** Minecraft version named by the generator id (`forge-1.20.1` -> `1.20.1`), or [fallback] when the id has none. */
    fun minecraftOf(id: String, fallback: String?): String = VERSION.find(id)?.groupValues?.get(1)?.takeIf { it.count { c -> c == '.' } >= 1 } ?: fallback.orEmpty()

    private fun parts(mc: String) = mc.split('.').map { it.toIntOrNull() ?: 0 }

    fun detect(generatorId: String, minecraftFallback: String? = null): GeneratorProfile {
        val loader = loaderOf(generatorId)
        val mc = minecraftOf(generatorId, minecraftFallback)
        val p = parts(mc); val a = p.getOrElse(0) { 0 }; val b = p.getOrElse(1) { 0 }
        val java = BuildCompatibility.minecraftJava(mc) ?: 21
        val notes = ArrayList<String>()
        val modern = a >= 26
        val (gradle, tool) = when (loader) {
            ModLoader.FORGE -> when {
                a == 1 && b <= 19 -> "7.6.4" to "ForgeGradle 5"
                else -> "8.8" to "ForgeGradle 6"
            }
            ModLoader.NEOFORGE -> if (modern) "9.7.0" to "ModDevGradle" else "8.14.3" to "ModDevGradle"
            ModLoader.FABRIC -> when {
                modern -> "9.7.0" to "Fabric Loom"
                a == 1 && b <= 20 -> "8.8" to "Fabric Loom"
                else -> "8.14.3" to "Fabric Loom"
            }
            ModLoader.OTHER -> (if (java >= 25) "9.7.0" else "8.14.3") to "custom"
        }
        if (loader == ModLoader.FORGE && a == 1 && b <= 19) notes += "Old ForgeGradle needs Gradle 7.x; newer Gradle versions break its Minecraft setup."
        if (loader == ModLoader.FORGE) notes += "Forge decompiles and remaps Minecraft on the first build; expect a long wait."
        if (loader == ModLoader.FABRIC) notes += "Fabric Loom downloads Minecraft and maps it on the first build."
        if (modern) notes += "Minecraft 26.x needs Java 25."
        val heap = when (loader) { ModLoader.FORGE -> if (b <= 19) 3072 else 3072; ModLoader.FABRIC -> 2048; ModLoader.NEOFORGE -> 2048; ModLoader.OTHER -> 2048 }
        val (timeout, cold) = when (loader) {
            ModLoader.FORGE -> 120 to (30..90)
            ModLoader.FABRIC -> 90 to (15..60)
            ModLoader.NEOFORGE -> 90 to (15..60)
            ModLoader.OTHER -> 60 to (10..40)
        }
        return GeneratorProfile(generatorId, loader, mc, java, gradle, tool, heap, timeout, cold, notes)
    }
}
