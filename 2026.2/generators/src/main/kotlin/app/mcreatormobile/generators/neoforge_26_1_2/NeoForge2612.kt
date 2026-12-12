package app.mcreatormobile.generators.neoforge_26_1_2

import app.mcreatormobile.generators.GeneratorDescriptor
import app.mcreatormobile.generators.GeneratorOrigin
import app.mcreatormobile.generators.ModLoader

/**
 * NeoForge 26.1.2 - official built-in generator of MCreator 2026.2.
 *
 * Verified from the MCreator "1st 2026.2 snapshot" release notes: base support for NeoForge 26.1.2,
 * bundled Java 25.0.2. The element list below is the partial list printed in that changelog.
 * The NeoForge build number and Gradle version are NOT verified, so they are left null and must be
 * read from the generator template when the build pipeline is implemented.
 */
val NeoForge2612 = GeneratorDescriptor(
    id = "neoforge-26.1.2",
    displayName = "NeoForge 26.1.2",
    minecraftVersion = "26.1.2",
    loader = ModLoader.NEOFORGE,
    loaderVersion = null,
    javaVersion = 25,
    gradleVersion = null,
    origin = GeneratorOrigin.OFFICIAL_BUILTIN,
    license = "GPL-3.0",
    sourceUrl = "https://mcreator.net/news/123251/1st-20262-snapshot-minecraft-mod-maker-261x-support",
    knownSupportedElements = listOf(
        "functions", "custom code", "damage types", "sounds", "structures", "procedures",
        "global variables", "global triggers", "commands", "features", "paintings", "banner patterns",
        "potion items", "recipes", "enchantments", "loot tables", "tags", "key bindings", "attributes",
        "java models", "projectiles", "advancements", "game rules", "item extensions", "potion effects",
        "particles", "creative tabs", "overlays", "biomes", "items", "java animations", "obj models",
        "json models", "guis", "armor", "tools", "dimensions", "living entities",
    ),
    supportListComplete = false,
    notes = "Changelog list was truncated; verify the full element list against the generator template.",
)
