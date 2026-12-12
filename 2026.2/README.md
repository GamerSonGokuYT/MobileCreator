# Mobile Creator

> **English** — Mobile Creator is an independently developed open-source project. It is not affiliated with, endorsed by, or associated with Pylo or the official MCreator project. Minecraft is a trademark of Mojang Studios.
>
> **Türkçe** — Mobile Creator bağımsız olarak geliştirilmiş açık kaynaklı bir projedir. Pylo veya resmi MCreator projesi ile hiçbir bağlantısı yoktur. Minecraft, Mojang Studios'un ticari markasıdır.

## 1. What is Mobile Creator?

An Android (Kotlin, Jetpack Compose, multi-module Gradle) Minecraft mod studio. You create a workspace, edit mod
elements, generate the mod's Java/resource files from generator plugins (FreeMarker templates), and build the mod JAR
with a Java runtime and Gradle that the app manages itself. It is **not** a port of desktop MCreator and does not
claim feature parity.

## 2. Independent development

See the notice above. Compatibility with MCreator's generator-plugin format is a technical interface; internal names
such as `mcreator.gradle`, `MCreatorVersion` or plugin manifest fields stay as they are for that reason.

## 3. Features (what exists in the code)

| Area | Status | How it is verified |
|---|---|---|
| Workspaces: create, duplicate, backup/restore, import/export | implemented | JVM tests |
| Elements: item, food, tool, armor, block, living entity, recipe, loot table, enchantment, potion, creative tab, painting, function, damage type, game rule, item extension and others the generators support | implemented per generator | JVM tests (templates rendered and compiled against API stubs) |
| Procedure editor, loot table editor | implemented | JVM tests; UI not device-tested |
| Texture editor: pixel drawing, zoom/pan, grid, undo/redo, alpha, PNG import | implemented | core JVM tests; Compose UI not compiled in the authoring environment |
| Texture library (bundled pack, favorites, recent, own images), 3D preview, 3D mob painting, recolor tools | implemented | JVM tests for the data side; UI not compiled in the authoring environment |
| Armor layer import (layer 1 / layer 2 PNG, validation, controlled crop/scale, copied into the project, exported to `assets/<modid>/textures/models/armor/`) | implemented | JVM tests incl. generation + export; UI not compiled in the authoring environment |
| Plugin import (ZIP, read as data only) | implemented | JVM tests |
| Real Gradle mod build on a phone | implemented | **not verified on a real device** |

## 4. Minecraft versions and 5. loaders

NeoForge **1.21.1** and NeoForge **26.1.2** generators are bundled (`generators/`). Other generators can be imported
as plugins; support is per generator (a Forge 1.20.1 generator plugin has been used in JVM tests only).

## 6. Generator system

`:workspace` renders the generator's FreeMarker templates; `ImportFormatter` adds imports and qualifies a Minecraft
class whose name equals a generated class (e.g. the mod's `ArmorItem` vs `net.minecraft.world.item.ArmorItem`).
Generated Java is syntax-checked in tests; compiling against the real Minecraft jars is not done by the test suite.

## 7. Android requirements

Android 11+ (minSdk 30). `targetSdk` is **28 on purpose**: Android 10+ blocks executing files from app-private
storage for newer targets, and the downloaded Java/Gradle must be executed. Consequence: sideload / F-Droid style
distribution only, not Google Play.

## 8. Java and Gradle runtime

Mod builds need a JDK and Gradle. The app detects the Android device ABI (`arm64-v8a` or `x86_64`) and downloads the matching Android/Bionic OpenJDK packages. The ARM64 device uses Termux `binary-aarch64/Packages`; an x86_64 Android Studio AVD uses `binary-x86_64/Packages`. Both variants are handled by the same APK and source tree. Gradle's official `-bin.zip` distribution is architecture-neutral; it is run with the Java runtime selected for the device ABI. The Gradle wrapper of this repository (8.10.2) only builds the app itself.

## 9. Runtime downloads and network transparency

| Component | Why | Source (from the code) | Verification | Stored in |
|---|---|---|---|---|
| Java runtime (OpenJDK 17/21/25, bionic build) | compile and run Gradle | Termux apt repository `https://packages.termux.dev/apt/termux-main/`, fallback mirror `https://cdimage.debian.org/mirror/termux.dev/termux-main/`; `binary-aarch64` on ARM64 and `binary-x86_64` on x86_64 | SHA-256 from the selected architecture's `Packages` index; then `java -version` is actually run before the runtime is marked ready | app-private ABI-specific runtime dir |
| Termux library packages the JDK depends on | shared libraries the bionic JDK needs | same architecture-specific Termux repository | SHA-256 from the same index | app-private ABI-specific runtime dir |
| Gradle distribution | run the mod build | `https://services.gradle.org/distributions/` (same `-bin.zip` on both ABIs) | SHA-256 file published with the distribution; then `GradleMain --version` is run on the ABI-matched JDK | app-private ABI-specific runtime dir |
| Minecraft/Forge/NeoForge dependencies | compile the mod | fetched by Gradle itself from the repositories in the generated build files | Gradle's own mechanisms | Gradle cache in the app |

* If a download fails or is cut off, the partial file is not accepted; setup can be retried and resumes where possible.
* Existing verified files are reused. The repository index itself is only protected by HTTPS (the apt Release signature is not checked) — see `docs/KNOWN_ISSUES.md`.
* Without an internet connection: first-time setup, dependency download and builds that need new dependencies do not work. Editing workspaces, elements and textures does.

## 10. First launch and architecture selection

The single APK detects the preferred supported 64-bit ABI from Android's `Build.SUPPORTED_ABIS` list. It does not use
the display language for architecture selection: app language follows Android's locale setting, while Java package
selection follows the CPU ABI. After the user grants the requested all-files access, the first launch shows a circular
"Preparing configurations" screen for at least 10 seconds while local folders and the device profile are prepared.
Only then does the normal setup screen start Java and Gradle downloads. If access is denied, setup and downloads do
not begin. The app uses separate private runtime folders (`runtime-arm64` or `runtime-x86_64`) so binaries and caches
from different architectures are never mixed.

Build the single APK yourself (section 11) and install it.

## 11. Build the app

1. Open the folder in Android Studio (JDK 17+).
2. The Gradle wrapper (`gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`; distribution 8.10.2) is included. The jar was generated by Gradle 8.14.3's `wrapper` task and has not been run against a download here.
3. `./gradlew test`, then `./gradlew :app:assembleDebug`, then `./gradlew :app:lintDebug`.

AGP 8.7.3, Kotlin 2.0.21, compileSdk 35.

## 12. Workspace management / 13. Plugin management

Workspaces live in the app's private storage and can be exported/imported as ZIP. Plugins are imported as ZIP files and
analyzed; desktop Java plugin classes are listed but **never executed**.

## 14. Known limitations

See `docs/KNOWN_ISSUES.md`. Main ones: the app module has not been compiled or run on a device by the authoring side;
real Minecraft compilation of generated mods is unverified; builds can fail on low-memory phones.

## 15. Security

ZIP extraction rejects path traversal, absolute paths, duplicate names and suspicious compression ratios
(`ZipSafe`); file writes are atomic (`AtomicFiles`); downloads are SHA-256-checked; plugin code is never executed.

## 16. License

* **Source code and logo/icons:** GNU General Public License 3.0 or later (GPL-3.0-or-later) — `LICENSE`.
* **Texture pack:** MIT — `LICENSES/MIT.txt`.
* **Bundled generator plugins (from MCreator):** GPL-3.0 — `LICENSES/GPL-3.0.txt`.
* Details and open items: `ASSETS_LICENSE.md`, `THIRD_PARTY_NOTICES.md`.

## 17. Contributing

Keep the module boundaries, add a JVM test for every change in `:core`, `:workspace`, `:gradle_manager`, `:plugin_api`
or `:generators`, and do not rename MCreator-format technical identifiers for branding reasons.

## 18. F-Droid readiness

`fastlane/metadata/android/{en-US,tr-TR}` exists. F-Droid build recipes: `fdroid/`. **Not claimed:** inclusion in F-Droid. Open blockers: unconfirmed texture/generator provenance (`ASSETS_LICENSE.md`), `targetSdk 28`, and an unrun
`assembleDebug`/`lintDebug` in the authoring environment.
