package app.mcreatormobile.generators.neoforge_26_3

import app.mcreatormobile.generators.GeneratorDescriptor
import app.mcreatormobile.generators.GeneratorOrigin
import app.mcreatormobile.generators.ModLoader

/**
 * NeoForge 26.3 - bundled as `generator-26.3.x` (generator folder `neoforge-26.3`, plus `datapack-26.3.x` and `resourcepack-26.3.x`).
 *
 * Every value below was read from the bundled plugin itself, not guessed:
 *  - generator.yaml: `buildfileversion: 26.3.0.99`, status `stable`
 *  - workspacebase/build.gradle: ModDevGradle `net.neoforged.moddev` 2.0.148, Java toolchain 25
 *  - workspacebase/gradle/wrapper: Gradle 9.8.2
 * This is the same NeoForge build MCreator 2026.3 announces for Minecraft 26.3. The plugin declares no `supportedversions`.
 */
val NeoForge263 = GeneratorDescriptor(
    id = "neoforge-26.3",
    displayName = "NeoForge 26.3",
    minecraftVersion = "26.3",
    loader = ModLoader.NEOFORGE,
    loaderVersion = "26.3.0.99",
    javaVersion = 25,
    gradleVersion = "9.8.2",
    gradlePlugin = "ModDevGradle",
    gradlePluginVersion = "2.0.148",
    origin = GeneratorOrigin.OFFICIAL_BUILTIN,
    license = "GPL-3.0",
    sourceUrl = "https://github.com/MCreator/MCreator",
    knownSupportedElements = emptyList(),
    supportListComplete = false,
    notes = "Element list: see the *.definition.yaml files of the plugin (37 definitions). " +
        "Not run against real Minecraft 26.3 jars in this project.",
)
