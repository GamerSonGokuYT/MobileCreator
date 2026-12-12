package app.mcreatormobile.generators

import kotlinx.serialization.Serializable

enum class ModLoader { FORGE, FABRIC, NEOFORGE }

enum class GeneratorOrigin {
    /** Ships as a built-in generator plugin (MCreator 2026.x generator format). */
    OFFICIAL_BUILTIN,

    /** Community plugin, not maintained by the MCreator team (installed as a generator plugin). */
    COMMUNITY_PLUGIN,
}

/**
 * Describes one Minecraft/mod-loader target. Every generator is configured independently:
 * Minecraft/loader/Java/Gradle versions, element support and licensing live here and nowhere else.
 *
 * Fields that could not be verified from official sources are `null` on purpose and must be resolved
 * from the generator's own template files (e.g. its gradle wrapper) by the build pipeline, never guessed.
 */
@Serializable
data class GeneratorDescriptor(
    val id: String,
    val displayName: String,
    val minecraftVersion: String,
    val loader: ModLoader,
    /** Mod loader version (NeoForge/Forge/Fabric Loader), null when not verified. */
    val loaderVersion: String?,
    /** Java the generated project needs; null when it cannot be determined (then it cannot be built). */
    val javaVersion: Int?,
    val gradleVersion: String?,
    /** Gradle plugin the generated project uses (ModDevGradle, ForgeGradle, NeoGradle, Fabric Loom), null if unverified. */
    val gradlePlugin: String? = null,
    val gradlePluginVersion: String? = null,
    val origin: GeneratorOrigin,
    val license: String,
    val sourceUrl: String,
    /** Mod element types confirmed by the official changelog for this generator. */
    val knownSupportedElements: List<String> = emptyList(),
    /** False when [knownSupportedElements] is only a partial list. */
    val supportListComplete: Boolean = false,
    /** Developer notes (English, not shown as UI text). */
    val notes: String = "",
)
