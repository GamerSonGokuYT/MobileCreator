# MobileCreator

An independent, open-source Android app for creating Minecraft mods directly on a phone or tablet.
You design the mod in the app; MobileCreator generates the Java source code and Minecraft resource files and builds the mod JAR on the device.

> MobileCreator is **not** affiliated with, endorsed by, or associated with Pylo or the official MCreator project.
> Minecraft is a trademark of Mojang Studios. MobileCreator is not an official Mojang or Microsoft product.

## Versions

This repository holds two independent Android apps. Each folder is a complete Gradle project with its own application ID and version.

| Folder | Application ID | Version | Version code | Bundled NeoForge generators |
|---|---|---|---|---|
| [`2026.2`](2026.2) | `app.mobilecreator.v2026_2` | 2026.2 | 2 | Minecraft 1.21.1, 26.1.x |
| [`2026.3`](2026.3) | `app.mobilecreator.v2026_3` | 2026.3 | 3 | Minecraft 1.21.1, 26.3.x |

Release tags: `v2026.2` and `v2026.3`.

## Features

- Create, duplicate, import, export, back up and restore mod workspaces.
- Create items, blocks (including per-face textures), food, tools, armor and living entities.
- Mob AI editor (automatic preset or individual behaviors) and mob immunities.
- Dimensions with custom portals, an optional igniter item and animated portal textures.
- Recipes, loot tables, enchantments, potions and creative tabs.
- Functions, damage types, game rules and other supported elements.
- Procedure editor and loot table editor.
- Pixel texture editor (drawing, zoom, grid, undo/redo, transparency), bundled texture library, 3D previews, mob painting and recoloring.
- Armor layer texture import.
- Readable build error reports tied to the element that caused them.
- Generate Java source code and resource files, then build the mod JAR with Java and Gradle.
- Import additional generator plugins from ZIP files.
- Manage Java runtimes and Gradle distributions.
- Interface in 20 languages.

## Requirements

- Android 11 or newer (minSdk 30), ARM64 or x86_64.
- Internet access for the first runtime setup and for downloading Minecraft development dependencies.
- Enough free storage and RAM to build mods.

## How building works

To build mods on the device, MobileCreator downloads a Java runtime (OpenJDK packages from the Termux package repository, matching the device architecture) and an official Gradle distribution (services.gradle.org). Every download is checked with SHA-256 before use. The app then runs this Java and Gradle from its own storage to compile your mod. Nothing is downloaded or executed at install time.

The app uses `targetSdk 28` on purpose: Android 10+ blocks executing files from app-private storage for apps that target a newer SDK.

## Building the app from source

You need a JDK and the Android SDK. In either version folder:

```
cd 2026.3        # or 2026.2
gradle assembleDebug      # debug APK
gradle assembleRelease    # unsigned release APK
gradle test               # unit tests
```

The Gradle wrapper (`gradlew`) is pinned to Gradle 9.9.4. Output APKs are in `app/build/outputs/apk/`.

Project layout (inside each version folder):

| Module | Purpose |
|---|---|
| `app` | Android UI (Jetpack Compose, Material 3) |
| `core` | Shared basics |
| `generators` | Generator definitions |
| `workspace` | Mod project model and code generation |
| `gradle_manager` | Java/Gradle download, verification and build running |
| `plugin_api` | Generator plugin import and compatibility checks |

## Licenses

- **Application source code:** GPL-3.0-or-later (`LICENSE`, `LICENSES/GPL-3.0.txt`).
- **Bundled generator plugins** (`app/src/main/assets/bundled_plugins/`): GPL-3.0, from the [MCreator](https://github.com/MCreator/MCreator) project.
- **Texture pack** (`app/src/main/assets/texture_pack.zip`): MIT (`LICENSES/MIT.txt`).
- **Third-party libraries:** their own licenses (AndroidX/Compose, Kotlin, kotlinx, FreeMarker: Apache-2.0; XZ for Java: public domain/0BSD).

Details: `LICENSE`, `LICENSES/`, `ASSETS_LICENSE.md` and `THIRD_PARTY_NOTICES.md` in each version folder.

## Status

- F-Droid: a request for packaging has been submitted and is waiting for review. The app is not yet available there.
- Generated portals and mob AI are covered by unit tests, but have not yet been verified by playing a built mod in Minecraft.

## Contributing

Bug reports and pull requests are welcome. Please open an issue first for larger changes, say which version (2026.2 or 2026.3) you are using, and include the build log when a build fails.
