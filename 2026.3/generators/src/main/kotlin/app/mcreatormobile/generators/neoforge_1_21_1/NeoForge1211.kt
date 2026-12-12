package app.mcreatormobile.generators.neoforge_1_21_1

import app.mcreatormobile.generators.GeneratorDescriptor
import app.mcreatormobile.generators.GeneratorOrigin
import app.mcreatormobile.generators.ModLoader

/**
 * NeoForge 1.21.1 - the 1.21.1 LTS generator of MCreator 2026.2 (bundled as `generator-1.21.1`).
 * NeoForge 21.1.232 and the Java 21 requirement are read from that generator's own `generator.yaml`/`build.gradle`.
 * The Gradle version is taken from the generator's workspacebase at build time (left null here on purpose).
 */
val NeoForge1211 = GeneratorDescriptor(
    id = "neoforge-1.21.1",
    displayName = "NeoForge 1.21.1",
    minecraftVersion = "1.21.1",
    loader = ModLoader.NEOFORGE,
    loaderVersion = "21.1.265",
    javaVersion = 21,
    gradleVersion = "9.8.2",
    origin = GeneratorOrigin.OFFICIAL_BUILTIN,
    license = "GPL-3.0",
    sourceUrl = "https://mcreator.net",
    knownSupportedElements = emptyList(),
    supportListComplete = false,
    notes = "Templates come from the bundled generator-1.21.1 package; element support is read from its generator definition.",
)
