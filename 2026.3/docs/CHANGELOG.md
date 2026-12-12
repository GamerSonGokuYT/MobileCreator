## 2026.3 - NeoForge 26.3 generator
- Bundled `generator-26.3.x` and added the independent `neoforge-26.3` generator (default for new projects); 1.21.1 and 26.1.2 stay available and unchanged.
- The generator template engine understands the 2026.3 generator format (element lists in `types`, base types in definitions, fragments); see `docs/REPORT_2026.3.md`.
- Plugin compatibility check follows MCreator 2026.3 (2026.2-only plugins: "not declared", older: blocked).
- New editor options (armor translucency, tab title, redstone conduction, spawn egg colors), batch PNG import, backup before changing a workspace generator, licenses and guide dialogs, build log in bug reports; strings in 20 languages.
- Global triggers on procedures, sound and tag elements, block/state collision shapes, dry foliage color, entity model and animation elements, mob model choice, element tools (uses, rename, duplicate).
- Official AFL-3.0 text in `LICENSE`; editor fields for stripping result, loot modifier and fuel procedures ; block properties, block states and multipart models as editor text fields.
- Five more element types (neoforge-26.3): armor trim, banner pattern, attribute, mob effect, special entity (boat/raft); GUI designer (tap/drag canvas) above the component text field; new procedure dependency types (amplifier, duration, amount, damagesource); strings in 20 languages.
- Mob sound fields (idle, hurt, death, step) can use your own sound elements (`CUSTOM:name`); sounds typed as vanilla names no longer break generation.
- Blocks can use their own sounds, mobs can play animation elements, global variables (logic/number/string) for Java procedures, and a structure `.nbt` importer.
- Recipes: broken recipes are reported instead of written, stone cutting/smithing names fixed, smithing template optional. Fluid, GUI, double plant and mob effect textures now match what the generator writes.
- Fix: the license picker's button and title used strings that were missing in this version (build error); they are now in all 20 languages.
- Version 2026.3 (versionCode 3). Details, tests and gaps: `docs/REPORT_2026.3.md`.
- Fix: creating a recipe did nothing (the empty recipe failed the required-ingredient check and the error was never shown); recipes now open in the editor. New visual recipe board: 3x3 crafting grid + result, input/result for cooking and stone cutting, template/base/addition/result for smithing, with an item picker (own items, Minecraft items, #tags).
- Recipe item picker lists every Minecraft item and block the generator knows, with a search box, plus the mod's own items/blocks. The build screen now shows a card listing the elements left out of the mod and why.
- Procedures can read and write the mod's global variables with blocks (number, logic, string, item stack; vector variables can be declared). New variable types item stack and vector.
- Imported structures keep chests with contents, signs, spawners, jigsaw blocks and mobs (the original file travels with the element until the layout is edited); a structure using plain `minecraft:stone` no longer fails.
- `CUSTOM:` sound names are checked against the sound elements; armor pieces (`<name>_helmet`...) are valid `CUSTOM:` names and show in the recipe picker; imported sounds can be played from the editor.
- Dimension portal (both versions): options for the frame block, light level, particles, ambient sound, an optional igniter item (own texture and name, rarity) and portal/igniter texture slots. The portal block is written by the app itself (no Minecraft source needed): lights inside a frame, teleports between the overworld and the dimension, builds a portal on arrival. Syntax-checked by the tests only; never compiled against Minecraft or run in game.

## Phase 39 - universal ARM64 / x86_64 runtime and first-launch gate

- Combined the previously separate ARM64 and x86_64 workspace variants into one source tree and one application ID (`app.mcreatormobile`).
- Added `RuntimeArchitecture`, which reads Android's ordered `Build.SUPPORTED_ABIS` list and selects the first supported 64-bit ABI (`arm64-v8a` or `x86_64`).
- Java 17/21/25 now use the matching Termux package index (`binary-aarch64` or `binary-x86_64`). Each package is still SHA-256 checked against its own index and the installed Java binary must pass `java -version`.
- Gradle stays the same architecture-neutral official `-bin.zip` with its published SHA-256 file; it is executed by the matching device Java.
- Java/Gradle/cache/temp files use ABI-specific private folders (`runtime-arm64` or `runtime-x86_64`).
- Added a full-screen all-files permission gate. SetupWorker also checks the permission before resuming background downloads. Workspace/plugin managers, runtime folders, bundled-plugin extraction and crash logging are deferred until permission is granted.
- First permitted launch shows an indeterminate circular loader with “Preparing configurations” for a minimum of 10 seconds while local preparation runs; actual Java/Gradle download progress starts on the following setup screen.
- Added startup strings in all 20 existing locales. System locale still controls UI language; CPU ABI independently controls Java package selection.
- Incremented `versionCode` to 2 and kept the original ARM64 app ID so the universal app can update the ARM64 package. The former x86_64-only app used a different ID and cannot be upgraded in-place by this package.
- Validation in this authoring session: source/archive consistency and XML checks. Gradle/JVM tests, APK assembly, real ARM64 phone and x86_64 AVD execution are not yet run.

## Phase 37 - texture library "Texture seç" (build code untouched)
- Every texture slot now has two buttons: **Texture seç** (new) above **Texture çiz**. "Texture seç" opens a library with previews, category tabs (Bloklar, Armorlar, Tools, Gerikalanlar = mobs/eggs/food/arrows/misc), search and a count; tapping a picture puts it into the slot, where it can still be edited.
- The library is the user's `Minecraft_Textures.zip`, cleaned: nothing is removed for size or duplicates (5358 of the 5564 files; JPEG-in-.png files and `(1)` copies kept; pictures over 512 px are shrunk to fit when picked. 206 Android app resources (ad-SDK `tt_*`, AppCompat `abc_*`, launcher/app icons, phone-settings screenshots, editor UI pictures) were taken out after looking at them), stored as `app/src/main/assets/texture_pack.zip` (~15 MB). It is copied once into app storage so the zip can be read with random access.
- Two more library categories sorted out of Gerikalanlar: **Mobilya** (199: armchairs, bench, chair, closet, tables, piano, TV, laptop, gift boxes, shelf) **Cars** (56: gallardo cars, simple_car, motorbikes, speedboats, hovercraft) and **Other** (57: drone, mech_* robots, minecarts).
- Fix: the picker closed the freshly opened pack (a `DisposableEffect` read the delegated state at dispose time), so no preview loaded and every pick failed.
- New `workspace/.../textures/TexturePack.kt` (+ `TexturePackTest`); UI in `ui/elements/TexturePicker.kt`.
- Not compiled/run here (no Android SDK): the picker UI is unverified until built on device. Licensing of the pictures is the user's responsibility; replace the zip to change the library.
- **Mob 3D painting** ("3B çiz" button on the mob texture slot): paint straight on a 3D humanoid or creeper body; touch/drag to paint, a rotate mode, front/back/left/right/top view buttons, zoom, pen/eraser/fill/colour-pick, undo/redo, and per-part hide/show (hide an arm or the head to paint the surface behind it, bring it back afterwards). Old 64x32 humanoid pictures are converted to the 64x64 layout (left limbs mirrored from the right ones). Core in `workspace/.../textures/Model3D.kt` (cuboid UV layout, projection, picking), tested.
- **3D preview** (block cube / flat item / humanoid / creeper, turnable) in the texture editor and in the library: tapping a library picture opens its 3D preview with "Kullan".
- **Library**: Favourites (long-press), Recent, "My pictures" (add your own images from the phone, delete with the cross), plus new categories Yemekler (Food, 137), Cars (56), Mobilya (199), Other (57).
- **Recolour** in the editor: hue turn slider, paint in the chosen colour's hue (keeps shading), more/less colour (`PixelCanvas.shiftHue/tint/adjustSaturation`).
- Fix: the small texture preview in the element editor did not change after picking or drawing over an existing texture (the key set stayed equal, so nothing redrew); a save counter now refreshes it.
- Unverified: UI code is not compiled here; the UV layout of the bottom face and of mirrored limbs follows the usual Minecraft layout but was not compared against the game; the hat/overlay layer and animal bodies (pig, cow...) are not modelled yet.

## Phase 36 - texture editor (build code untouched)

- New tool **Ellipse** (drag a box; outline), buttons **Add outline** (uses the current colour), **Lighter**, **Darker**, **Add grain**, and a **3 x 3 repeated preview** under the picture (shown up to 64 x 64 pixels) to check that block edges fit. All use the tested `PixelCanvas` functions (ellipse, outline, adjustBrightness, noise) and the editor's existing undo.
- New strings in English and Turkish; the other 18 languages show the English text for these six keys.
- Only `TextureEditor.kt` and the string files changed since Phase 34; nothing in the build, generators, Gradle manager or workspace code.
- Not compiled here (needs the Android SDK). Checked with the Kotlin compiler against the workspace classes: no syntax errors and no unresolved reference for any workspace member the new code uses; the remaining errors are the Compose/Android symbols this environment does not have, the same kind as in the unchanged file.
- Layers are still not in the editor (the layer model is tested but needs stack-wide resize/import rules and a device to try).

## Phase 34 - why the imports were still missing (forge-1.20.1 device log)

- This log shows the toolchain fix (Phase 32) working: Gradle ran the whole Minecraft/Forge setup (about 10 minutes, decompile 350 s) and reached `compileJava`. The 9 compile errors are again missing imports (`Mod`, `FMLJavaModLoadingContext`, `DeferredRegister`, `RegistryObject`, `IntObjectPair`, ...).
- **Cause found:** the build decided whether it must download the loader first by asking "does the class index contain any `net.minecraft` package?". The index always held ~6500 vanilla Minecraft names (7728 names in every log, for NeoForge 26.1.2 and Forge 1.20.1 alike), so the answer was always yes: the first Gradle run - and with it the new classpath capture of Phase 33 - was skipped, and the mod-loader jars were never indexed. The old folder search could not find them.
- **Fix:** the build now needs a *captured compile classpath that belongs to the current build files*. The classpath is stored per project (`.mcm/classpath.txt`) with a stamp of `build.gradle`, `settings.gradle`, `gradle.properties` and `mcreator.gradle`; a changed generator, loader or Minecraft version invalidates it, and the next build runs the dependency step again. If that run ends before the classpath task, Gradle is asked for the classpath alone (`captureClasspath`). The build log now shows `Compile classpath from Gradle: N jar(s)`.
- Tested with a real Gradle: classpath written after a failing compile, invalidated by a changed build file, readable again by itself (`RealGradleRunTest`).
- Not verified: the Forge 1.20.1 / NeoForge 26.1.2 projects themselves (the classpath of ModDevGradle projects should contain the Forge/NeoForge jars) and that the generated code then compiles.

## Phase 33 - NeoForge 26.1.2: imports from the real compile classpath

- Device log (NeoForge 26.1.2): the toolchain problem is gone and Gradle reached `compileJava`, which failed with 18 `cannot find symbol` errors: `IEventBus`, `Mod`, `DeferredRegister`, `DeferredItem`, `NeoForge`, `SubscribeEvent`, `FMLEnvironment`, `IntObjectPair` ... The class index had only 7728 names, i.e. the NeoForge and library jars were never found by the guess-the-folders search, so no imports were added.
- The first Gradle run now also runs a small extra task (`mcmPrintClasspath`, from an init script) that writes the exact compile classpath jars to a file; it runs even when `compileJava` fails (checked with a real Gradle: the file is written after a failing compile). The class index reads those jars first, without size or folder rules, so imports work for every loader/generator, not only where the jars sit in a folder the old search knew.
- Tests: `RealGradleRunTest.compileClasspathIsWrittenEvenWhenCompilationFails` (real Gradle), `JarCacheTest.classpathJarsAreIndexedWithoutDiscoveryRules`.
- Not verified: that the classpath of a real NeoForge 26.1.2 project contains those jars under ModDevGradle (it should - they are what `compileJava` compiles against) and that the generated code then compiles.

## Phase 32 - JDK list for Gradle toolchains (from the first device log)

- Device log: Gradle 9.6.1 now reports `Cannot find a Java installation ... {languageVersion=21} ... auto-provisioning is not enabled` for `:createMinecraftArtifacts` (ModDevGradle tooling). So Phase 29/30 worked (no download attempt, clear message, diagnosis and cause shown first). Most likely reason: only the one JDK that runs Gradle was offered, while the Minecraft tooling asks for Java 21 even when the mod itself is built with 17. Now every installed JDK (`JavaRuntimeManager.readyHomes()`) is listed in `org.gradle.java.installations.paths`. This is a reasoned fix, not yet seen working on the device; the log did not say which Java the build used.
- Build log now starts with the Java used, its path, the Gradle version, the generator id and all installed JDKs.
- The "could not be imported" warning no longer lists `java.lang` classes (String, Thread, Class, Runnable ...), which never need an import.

## Phase 31 - test fix from the first device build

- Your Termux build compiled core, generators, workspace and gradle_manager (main and tests) and failed only in `plugin_api:test`: `PluginTest.generatorBecomesRegistryEntryWithoutGuessing` still expected NeoForge 1.21.8 to be built in. Fixed the test (a plugin may not override the built-in `neoforge-1.21.1`; a plugin's own `neoforge-1.21.8` is used when installed) and made the old-id alias apply only when no generator with that id is offered (`GeneratorRegistry.resolveId`), so someone who installs a 1.21.8 plugin deliberately keeps it. All 21 plugin_api tests pass in my harness, which did not include that module before; it does now.

## Phase 30 - build analysis against real Gradle

Checked with a real Gradle 8.14.3 and JDK 21 on the build machine (offline, tiny projects), not with fakes:
- **Confirmed root cause of the toolchain failure:** `-Dorg.gradle.java.installations.*` given to the launcher JVM is ignored by Gradle (it still tried to download a JDK); the same keys in `GRADLE_USER_HOME/gradle.properties` or as `-P` options are honoured and give a clean "auto-provisioning is not enabled" error. (The other launcher `-D` flags - workers, parallel, vfs, jvmargs, http timeouts - were checked and do work.)
- **Real bug found and fixed:** a toolchain failure contains "Could not resolve all dependencies", which the diagnosis read as a network problem; the build then waited 20 s and ran Gradle again for nothing and showed the wrong advice. The network rule no longer matches that text and a Java/toolchain failure is never retried as a network failure (test run time 67 s -> 15 s).
- **Real bug found and fixed:** the failure screen cut the log with `takeLast(20000)`, which removed the start - including the diagnosis written there - so only the stack-trace tail was visible. New `LogDigest` folds Java stack traces, puts Gradle's "What went wrong" and the `Caused by:` lines in front, and when still too long keeps the start and the end.
- The diagnosis now recognises the toolchain errors Gradle prints (`Cannot find a Java installation`, toolchain provisioning/download classes).
- Every sample generator's `settings.gradle` (40 files: forge, neoforge, fabric, datapack, resourcepack) was run through the real `gradle help` after the foojay removal: all configure.
- `BuildRunner` was run end to end with real Gradle: a project asking for the installed Java builds; one asking for another Java fails at once with the correct diagnosis.
- Tests: `RealGradleRunTest` and `SettingsScriptsGradleTest` (run only when `MCREATOR_REAL_GRADLE_HOME`/`MCREATOR_REAL_JDK`/`MCREATOR_GRADLE`/`MCREATOR_SAMPLE_PLUGINS` are set), `LogDigestTest`.
- Not checked: ModDevGradle/Loom/ForgeGradle themselves (need network), the Android build of the `app` module.

## Phase 29 - toolchain download failure, NeoForge 1.21.1

- Build failed with `DefaultJavaToolchainProvisioningService ... SystemInfo is not available`: Gradle found no matching JDK, tried to download one (foojay resolver, which the generator's settings.gradle applies) and that can never work on Android. Fixes, in layers: (1) the foojay plugin and any `toolchainManagement` block are removed from the generated settings script; (2) `org.gradle.java.installations.auto-download=false`, `auto-detect=false` and `paths=<installed JDK>` are written to `GRADLE_USER_HOME/gradle.properties` (managed block) and also passed as `-P` options, because `-D` flags of the launcher JVM do not always reach the single-use daemon. Unit tested (`ToolchainPatchTest`); not yet proven on a device, and the log head that would show which JDK Gradle asked for was cut off.
- The built-in list now offers NeoForge 1.21.1 (official 2026.2 LTS generator, bundled `generator-1.21.1`) instead of NeoForge 1.21.8. Workspaces that used `neoforge-1.21.8` are moved to `neoforge-1.21.1` when opened.

## Phase 28 - project check, class index cache
- The class index remembers each jar's class list (path, size, time, limit), so the second index of a build and later builds read the large Minecraft jars only once per session. Unit tested.

- New `ProjectChecker`: before a build every element is checked for procedures/elements that do not exist, damaged or invalid block scripts, procedure cycles, types the chosen generator cannot write and placeholder textures. Findings are listed at the top of the build log; they never block the build. Unit tested. (The `app` module hook is not compiled in this environment.)

# Phase 25 – Compatibility checks

- Loader purity: generated Java is checked for classes of another mod loader (Forge/NeoForge in Fabric, Fabric in Forge/NeoForge). A project that mixes loaders stops before the build with the exact files and classes.
- `docs/COMPATIBILITY.md`: per-generator report (what each installed generator generates, what it reports as unsupported). Produced by `CompatibilityTest`; no Minecraft build was run, so no version is marked verified.

# Phase 24 – Loot tables, release label

- Version label is now plain `2026.2.0` (no "beta").
- Loot tables: visual editor (pools, rolls and bonus rolls, weighted entries for items/tags/other tables/nothing, conditions, functions), written natively in the JSON format of the selected Minecraft version (1.20.1 / 1.20.5–1.20.6 / 1.21+ and 26.x; folder `loot_tables` vs `loot_table`, enchantment predicates, `looting_enchant` vs `enchanted_count_increase`, `loot_table` entry `name` vs `value`).
- Conditions: survives explosion, random chance, killed by player, silk touch / no silk touch, holding tool, chance with looting, fortune table, raining. Functions: set count, explosion decay, fortune bonus, looting bonus, smelt, set damage, limit count.
- Validation before anything is written: weights, rolls, ranges, identifiers, unknown kinds, loops between the mod's own tables. Problems are listed in the build report; nothing is half-written.
- Block tables go to `loot_table/blocks/`, entity tables to `entities/`, chest tables to `chests/` (earlier versions wrote every table to the folder root).
- Loot tables from earlier versions open in the editor with their old single pool; they keep generating through the generator template until saved in the editor.
- Not verified in a real Minecraft run; format differences follow Minecraft's published data formats and are covered by unit tests only. Gift/Barter tables are written as custom tables.

# Phase 23b – Java/Gradle compatibility

- Java version follows Minecraft (1.18–1.20.4 → 17, 1.20.5–1.21.x → 21, 26.x → 25); a generator declaring a different one is overridden, with a NOTE in the build log.
- Java is read from `JavaLanguageVersion`, `options.release`, `JavaVersion.VERSION_N`, `sourceCompatibility` and `gradle.properties`.
- A missing Gradle wrapper version no longer stops the build (8.14.3 for Java ≤ 21, 9.7.0 for Java 25); Gradle too old for Java 25 is bumped.
- The project's build script is patched to the Java that is installed.
- Unresolved class names are listed before the build; class index also reads Fabric Loom/ForgeGradle caches.
- Not verified against real Minecraft builds in the authoring environment.

# Phase 23 – On-device build hardening (all generator versions)

Common causes of failing on-device builds, fixed in the shared pipeline (not per Minecraft version):
- Gradle heap: default 2048 MB (slider 1024–4096); the old 768 MB default and the 1 GB cap made Minecraft decompilation run out of memory. A stored 768 value counts as "never changed". Metaspace 1024 MB.
- Truststore: the Termux JDK's certificate file is not populated here, so HTTPS downloads failed. A JKS truststore is now written from Android's certificate store and passed to the launcher, the Gradle daemon and every forked JVM.
- `user.home`, Serial GC, no perf-data file, Gradle HTTP timeouts/retries, no toolchain auto-download, VFS watching off.
- Preflight before the build: free storage (stop below 1.5 GB), free RAM (warning + heap limit), reachable download hosts; offline build when the dependency cache is populated.
- Diagnosis: the failed-build report now starts with the probable cause (out of memory, process killed, certificate, network, disk, Java version, compile errors with file and line). An environment failure in the first dependency pass stops the build instead of repeating it.
- Live log (also saved to `runtime/logs/last-build.log`).
- Foreground service + partial wake lock while building, and the build state survives leaving the screen.

Not verified on a real device (no Android SDK or phone in the authoring environment). If a build still fails, use "Copy report" and send it.

# Changelog - phase 2

* Renamed the app to "Mobile Creator" (app label, notification, setup screen, README). Package id unchanged.
* `targetSdk` 28 (exec from app storage), INTERNET/foreground-service permissions, WorkManager.
* New in `:gradle_manager`: `HttpDownloader` (Range resume, SHA-256, free-space check, error kinds),
  `TermuxIndex` (apt index + dependency resolution), `DebExtractor` (ar + tar, gz/xz, zip-slip and symlink-escape
  protection, prefix remapping), `JavaRuntimeManager`, `GradleDistManager`, `WrapperProperties`, `SetupOrchestrator`,
  `ProgressEvent` model. `EnvironmentChecker` now executes the runtimes instead of only looking for files.
* New in `:generators`: `ModLoader` (FORGE/FABRIC/NEOFORGE), `gradlePlugin*` fields, `GeneratorRegistry.with()`.
* App: `SetupWorker`, `SetupTracker`, new `SetupScreen` (first-run gate + management with Repair/Remove), 20 languages.
* Bug found by the new tests and fixed: repairing a JDK skipped re-extraction because its package was recorded as installed.

## Phase 4
- Plugin import now understands the real MCreator generator-plugin format (verified by running the analyzer on the two supplied ZIPs, generator-26.2.x and generator-26.3.x): numeric `supportedversions` (2026002 = 2026.2), several generator folders per plugin (datapack-/resourcepack- folders are imports, not targets), `buildfileversion`, and Java toolchain / Gradle wrapper / Gradle plugin versions read from each generator's `workspacebase`.
- Element editors: new types Food, Tool, Armor, Mob; Item and Block extended; new dropdown (choice) fields. Field names follow the generator templates' `data.*` model.
- Element-editor labels exist in English and Turkish only; other languages fall back to English until translated.

## Phase 5
- Verified against the supplied Forge 1.20.1 (Java 17, Gradle 9.6.1, `net.neoforged.moddev.legacyforge`) and Fabric 26.1.2 (Java 25, Gradle 9.7.0, `net.fabricmc.fabric-loom`) generator plugins.
- New `ProjectMaterializer`: copies a generator's `workspacebase` into the build project and fills the placeholders the real files use (`modid`, Minecraft version, build-file version); refuses unknown `generator.*` placeholders; skips gradlew/wrapper jar.
- New `BuildRunner`: runs the app-managed Gradle on the app-managed Java (`GradleMain build`), returns Success only if Gradle exits 0 and a JAR exists; reports Java/Gradle-not-ready, no-sources, failure, timeout, no-JAR.
- New workspace "Build" tab: materialize, install the required Gradle if missing, build, and export the JAR to the folder chosen in settings or to Download/MCreator (MediaStore).

## Phase 6
- Real code generation (`workspace/codegen`): `NeoForge26Generator` writes mod class, item registry, item classes, item models, placeholder textures, `en_us.json`, `neoforge.mods.toml` and `pack.mcmeta` for Item and Food elements. The Build tab now generates sources before running Gradle. pack format is read from the plugin's own `pack.mcmeta` template.
- Generated Java syntax is checked by javac's parser in `CodeGenTest`; compilation against Minecraft/NeoForge is untested.

## Phase 7
- Replaced the hand-written NeoForge generator with a template engine: FreeMarker (`org.freemarker:freemarker:2.3.33`) runs the plugin's own `.ftl` files; own YAML reader (checked against SnakeYAML on 379 generator files), MCreator-style conditions (`%=`, `#=`, `${...}`), path placeholders, `common.*.yaml` registries, language files, import formatter, class index.
- Works through the same code for NeoForge 26.2, 26.3 and Forge 1.20.1 (Item and Food).
- Build: first build runs `compileJava` to fetch Minecraft jars, indexes them, regenerates with imports, then `build`.

## Phase 8 – Element editor redesign
- Editor is now a full-screen dialog with grouped cards (general, stats, pieces, physics, spawning, behavior, immunities…), choice chips, switches and range hints; element list shows coloured badges and tier.
- New `tier` choice for tools (wood, stone, iron, gold, diamond, netherite, custom) and armor (leather, chainmail, iron, gold, diamond, netherite, custom). `TierPresets` fills vanilla stats; changing the tool type also refreshes damage/speed. Custom leaves values alone.
- `FieldSpec.group`; option labels `opt_*`, section labels `grp_*` (English and Turkish; other languages fall back to English).
- Tool/Armor/Block/Mob still have no code-generation data model (stored only). Compose UI not compiled in the authoring environment.

## Phase 9 – Bundled generators
- `app/src/main/assets/plugins/` ships generator-1.21.1, 26.1.x, 26.2.x, 26.3.x, forge-1.20.1, fabric-26.1.2, mcreator-core and mcreator-link. They are installed automatically on first launch (and when a bundled file changes); a plugin the user removes stays removed.
- `GeneratorPack` takes a list of plugin directories, so `import:` works across plugins (Fabric -> neoforge-26.1.2 + datapack-26.1.x); `import` entries with `exclude:` are honoured. `PluginManager.generatorSearchDirs`.
- Workspace API additions needed by Fabric templates: `hasVariablesOfScope`, `filterBrokenReferences`, `getCreativeTabMap`.
- Verified on the JVM (not Android): Item/Food generation through FreeMarker for Fabric 26.1.2, NeoForge 1.21.1/26.1.2/26.2/26.3 and Forge 1.20.1; all bundled ZIPs install.
- Not bundled: mcreator-themes (desktop Swing UI), mcreator-localization (desktop UI text, ~53 MB), generator-addon-26.1x (Bedrock, out of scope).

## Phase 10 – Tool, Armor and Block generation
- Data models `MTool`, `MArmor`, `MBlock` for the MCreator templates; generation loop is now per element type (definition files, `variables`, global templates with `<type>s` lists, item/block registries, `#?=` conditions).
- Tag files (`minecraft:pickaxes`, `mineable/pickaxe`, armor tags) are written from the definitions' `tags:`.
- `writer: json` is honoured (single-quoted/trailing-comma JSON from templates is normalised; every generated JSON file is validated in tests).
- Fixes: numbers are formatted locale-independently (1561, not "1,561"/"1.561"); Java String methods (`equals`, `startsWith`...) work in templates; bare and call forms of boolean methods; `destroyTool` field for blocks; Shears tool type.
- Verified on the JVM for NeoForge 26.1.2/26.2/26.3/1.21.1, Forge 1.20.1 and Fabric 26.1.2: item, food, tool, armor and block produce syntactically valid Java and valid JSON. Not compiled against Minecraft, not run on Android.
- Limits: blocks are plain one-texture cubes; tool/armor have no repair items or custom models; mob is still stored only; procedures, variables, texture editor not done. Unmodelled template conditions are treated as false (`Conditions.unmodelled`).

## Phase 11 – Element picker and richer blocks
- "Add element" opens a full-screen, searchable picker grouped like MCreator's mod element list (34 kinds in 7 categories) with description and honest status per kind: Ready, Saved only, Not available yet, or "this generator has no template" (read from the generator's `*.definition.yaml` files via `GeneratorPack.definitionNames()`). Then a small name step. `ElementKinds` + `ElementKindsTest`.
- Block editor gained sound type, light opacity, flammability, fire spread, falls like sand, no collision, replaceable, unbreakable and enchanting power; all are passed to the templates and covered by the six-generator test.
- Templates that need capabilities the device lacks (Fabric's `mcc.getCodeFor` copies Minecraft source for the enchanting-power mixin) are skipped and reported in `GenResult.skipped` instead of failing the build (`UnsupportedFeatureException`).

## Phase 12 – Mobs, plugin auto-install
- Generators are no longer bundled (Phase 9 reverted): the user adds plugin ZIPs and they are detected from the ZIP itself. The plugin picker accepts several ZIPs at once and installs them immediately; only incompatible plugins or plugins with Java code ask for confirmation. Generators that import others (Fabric -> neoforge-26.1.2 + datapack-26.1.x) resolve them across all installed plugins, so add those ZIPs as well.
- Mob (living entity) generation: `MLivingEntity` data model, entity/renderer/spawn/biome-modifier output, placeholder textures (64x64 entity texture, spawn egg). Mobs get a default goal set (float, melee or panic, wander, look at player, look around, target player for monsters) rendered from the generator's own `aitasks` templates, because the Blockly AI editor does not exist yet.
- Mapping tables: multi-form entries (lists) supported, tables of the same name merged across imported generators; `boolean_format` set so booleans print as true/false.
- Verified on the JVM for six generators with item, food, tool, armor, block and mob. Not compiled against Minecraft or run on Android.

## Phase 13 – Texture editor
- New pixel texture editor (16/32/64 or custom size up to 512, pen/eraser/fill/line/rectangle/colour picker, mirroring, undo/redo, flips, rotate, palette, hex/RGB, used colours, PNG import).
- Textures saved as PNG in `resources/textures`; generators use them instead of flat-colour placeholders. Armor, mob and spawn-egg slots included.
- Core (PNG codec, canvas, store) is JVM-tested (`TexturesTest`). The Compose UI (`TextureEditor.kt`, Textures card in the element editor) has NOT been compiled or run.
- Not done: recipe/biome/dimension etc. generation; AI texture generation (see KNOWN_ISSUES).

## Phase 14 – Data-driven element types
- New real, generator-driven kinds: **recipe** (crafting shaped/shapeless, smelting, blasting, smoking, campfire, stone cutting, smithing), **damage type**, **game rule**, **painting** (with its texture slot), **enchantment**.
- Fields can be conditional (`FieldSpec.showIf`): the recipe editor only shows the fields of the chosen recipe type; hidden fields are not validated.
- Item fields accept `minecraft:diamond`, `Items.DIAMOND`, `Blocks.STONE`, `TAG:minecraft:logs`, `CUSTOM:name` or the bare name of one of your own elements.
- Template engine: `@[getName()]` paths, `generator.isBlock`, `getGeneratorFlavor`, `StringUtils.lowercaseFirstLetter`, `Map.get`; a failing template of these kinds is reported per file in the build message instead of aborting.
- Tested against the real NeoForge 26.1.2/26.2/26.3/1.21.1, Forge 1.20.1 and Fabric 26.1.2 plugins: valid JSON, syntax-valid Java, no skipped files. Not compiled against Minecraft.
- Still not available: potion, projectile, villager profession/trade, plant, fluid, biome, dimension, feature, structure, achievement, command, function, loot table, key bind, GUI, overlay, creative tab, particle, procedure, custom code.

## Phase 15 – More element types and creative tabs
- New real kinds: **potion** (effects with duration and level), **creative tab**, **function**, **loot table** (one pool; items only), **item extension** (furnace fuel and compost chance).
- Items, food, tools, armor and blocks have a **creative tab** field (vanilla key such as `MATERIALS`, or the name of one of your tab elements). Before this, mod items were not placed in any creative tab.
- Text fields can be multi-line and validated line by line (`FieldSpec.multiline`, `linePattern`); unknown effect, enchantment-slot and item names fail loudly instead of silently becoming the mapping's default.
- Tested with the real plugins of NeoForge 26.1.2/26.2/26.3/1.21.1, Forge 1.20.1 and Fabric 26.1.2 (27 tests pass). The Android UI is uncompiled.
- Still not available (17): villager profession and trade, projectile, plant, fluid, biome, dimension, feature, structure, achievement, command, key bind, GUI, overlay, particle, procedure, custom code.

## Phase 17 – Build controls and settings refresh
- Added persisted Gradle heap, worker count, build timeout, detailed log and UI animation settings.
- Connected Gradle heap/worker/log settings and timeout to both dependency preparation and final JAR builds.
- Added memory guardrails (512–2048 MiB heap, 1–4 workers) and a device-RAM-based recommended heap value.
- Reworked Settings into grouped cards with animated visibility and expandable technical details.
- Clarified that Android controls the app process heap; the Gradle heap setting applies only to the mod build JVM.


## Phase 18 — element validation and generator resolution

- Fixed generator definition discovery for built-in generator descriptors by matching installed plugins to generator folder IDs.
- Build preflight reports damaged element JSON files instead of silently omitting them.
- Added cross-field validation for recipes, loot tables, mob spawn group sizes, armor pieces, item extensions and potion effects.
- Accepted valid one-character Minecraft registry names.
- Updated texture editor help text to reflect the existing pixel-art editor.


## Phase 19 — Android build stability and JAR verification

- Replaced broad Gradle-cache class indexing with a bounded scan: relevant Minecraft/loader namespaces first, maximum 60 candidate JARs, 64 MiB per JAR, 10,000 classes per JAR and 120,000 total classes. Directory traversal depth and candidate discovery are capped.
- Added a runtime memory budget before launching Gradle. The runner reserves available RAM for Android, caps the Gradle heap at 1 GiB for normal device builds, and reduces workers to one when free RAM is low. User preferences remain upper limits rather than overriding device safety.
- Gradle runner now has a stricter final ceiling (1.5 GiB heap and two workers) even if called outside the UI.
- JAR export now requires a non-empty, structurally readable ZIP/JAR. Empty, truncated and invalid files are not reported as successful builds. Added JVM tests for class-index limits and JAR validation.
- Verification performed here: the class-index Kotlin source compiles with `kotlinc`; a runtime fixture confirms that Minecraft packages are indexed and unrelated archives are ignored. Full Android/Gradle/Minecraft build remains unverified because this environment has no Android SDK/Gradle installation or target device.
## Phase 16 – Procedures, key binds, commands, achievements
- **Procedure**: Java method body written by you, with chosen inputs (x y z world entity sourceentity itemstack blockstate direction) and an optional return value. There is no Blockly block editor; this is code.
- **Key bind** (runs a procedure on press/release), **command** (`/name` runs a procedure; server, client, multiplayer or singleplayer only; permission level), **achievement** (preset triggers: only by command/reward, immediately, item in inventory, item consumed; rewards: XP, function, loot tables, recipes).
- Procedure references are checked while generating: a missing procedure name, or a procedure that needs a value the caller does not have (e.g. `itemstack` in a key bind), is reported in the build message and the call is left out.
- Tested with the real plugins of all six generators (28 tests pass). Not compiled against Minecraft; Android UI uncompiled.
- Still not available (13): villager profession/trade, projectile, plant, fluid, biome, dimension, feature, structure, particle, GUI, overlay, custom code, and procedure triggers (events).

## Phase 20 – beta1, merge of Phase 16 into the Phase 19 base, 20 colour themes, new home screen
- Version label is now `2026.2.0-beta1` (was `alpha2`).
- Merged the Phase 16 work (procedure, key bind, command, achievement, strict mappings, TextureEditor redraw fix, strings, tests) into the Phase 17–19 tree. Only the two docs files needed manual merging; all code merged without conflicts.
- 20 colour themes (Classic, Ocean, Sunset, Forest, Lavender, Rose, Midnight, Amber, Mint, Crimson, Slate, Cyberpunk, Coffee, Sakura, Arctic, Lava, Emerald, Royal, Desert, Neon), chosen in Settings → Appearance. Each works in light, dark and AMOLED mode. "Classic" keeps the accent-colour picker. New setting `themeId` (old settings files load with `classic`).
- Home screen redesigned: the logo + title header at the top is unchanged; below it a gradient hero card (new workspace / import) and quick tiles (build environment, plugins, settings) in the active theme's colours.
- Not compiled here: the Compose/Android code (Themes.kt, Theme.kt, SettingsScreen.kt, HomeScreen.kt) has not been built; the JVM modules were compiled and tested (42 tests pass; WorkspaceManagerTest and CoreTest need the Kotlin serialization plugin, which is missing in the test sandbox).
- **Build crash handling.** The build now runs on a thread with a 256 MB stack and catches every `Throwable` (before, only `Exception`; a `StackOverflowError` or `OutOfMemoryError` from deep template recursion closed the whole app). The last build stage and any crash stack trace are written to disk (`build-progress.txt`, `last-crash.txt`) and shown at the top of the Build tab on the next launch ("Previous run did not finish"). This is a defensive fix: no device log was available, so the exact cause of the reported crash is not proven. If it still closes, the new report shows where.
- **Four more element kinds are now real**, each generated from the generators' own templates and checked on NeoForge 26.1.2/26.2/26.3/1.21.1, Forge 1.20.1 and Fabric 26.1.2 (valid JSON, syntax-valid Java, nothing skipped):
  - *Villager profession* (hat, job block, work sound, texture, trade-set tags, registry), *villager trade* (any vanilla profession, the wandering trader or your own profession; trade lines `level | price [n] | second price or - | offer [n] | max uses, xp, multiplier`; unknown professions, levels or items are reported, not guessed), *particle* (size, lifetime, gravity, collision, glow, spin, optional animation with one texture per frame), *custom code* (the mod-class skeleton plus members you type).
  - Engine: list templates (one file per list entry), tag `noentry`, `@[...]` in paths and tag names, `types["particles"]`-style plural type flags, and elements that report a problem before generation (`HasProblem`).
- Still stored only (9): projectile, plant, fluid, biome, dimension, feature, structure, GUI, overlay. They need component, block-state or world-generation models that are not built yet.
- **Generators are now built into the app.** `generator-1.21.1.zip` and `generator-26.1.x.zip` (NeoForge 1.21.1 and 26.1.2, with their datapack and resourcepack folders) ship inside the APK (`app/src/main/assets/bundled_plugins/`) and are installed on first launch through the normal plugin installer (checked with the app's own plugin code: analyze, install, enable all work). A plugin you remove or disable is not put back; a plugin with the same id that you imported yourself is left alone. Other generators (26.2, 26.3, Forge 1.20.1, Fabric) are still imported from Plugins.
- **Fixes from the first real build log (Termux, Gradle 9.8.2):** `BundledPlugins.kt` had `*.zip` inside a KDoc comment, which opens a nested comment (Kotlin nests `/* */`) and broke compilation; `SettingsViewModel.totalRamMb` returned a `Long` as `Int`; `SetupScreen` smart-cast a property of another module (now a local `val`). Tests: `jarFinderSkipsSourcesAndPicksNewest` and `buildRunsGradleAndFindsTheJar` wrote fake 1-byte "JAR" files that Phase 19's JAR validation correctly rejects, so they now write real JARs; `rejectsWritingThroughEscapingSymlink` is skipped on filesystems that cannot create symlinks (Android shared storage). All 29 `:gradle_manager` tests pass here.
- Second build log: Kotlin now compiles for every module (only `menuAnchor` deprecation warnings remain). The last failing test, `rejectsWritingThroughEscapingSymlink`, now checks that a symlink can actually be written through (some mounts accept the call but cannot follow the link) and is skipped otherwise.
- `DebExtractor` no longer relies only on path canonicalization to catch an entry written through a symlink that leaves the prefix (on Android shared storage the write was reached and failed with `FileNotFoundException`). It now reads each parent symlink itself and refuses the entry with `DebFormatException`.
- DebExtractor: a parent directory that is a dangling symlink or a file is now reported as `DebFormatException` instead of leaking `FileNotFoundException` (reproduced with a temp dir under the Termux prefix, as on the phone).
- **Fix: Build button failed instantly on device.** `ProjectMaterializer`'s regex `\$\{([^}]+)}` has an unescaped `}`, which Android's ICU regex engine rejects (desktop Java accepts it), so the class failed to initialise (`ExceptionInInitializerError` → `NoClassDefFoundError`). Braces/brackets are now escaped there and in the `@[prop]` patterns of `TemplateGenerator`. Added `ProjectMaterializerTest`.
- Build log card: "Copy report" button (copies the whole log to the clipboard) and selectable text; 20 languages.
- **Fix: Build failed with `NoClassDefFoundError: javax/swing/tree/TreeNode`.** FreeMarker's `TemplateElement` implements a Swing interface that Android does not have. `app/src/main/java/javax/swing/tree/TreeNode.java` is a declaration-only stand-in. Verified by running the code-generation tests on a JVM limited to modules Android also has (no java.desktop/java.rmi) with lazy class resolution: the error reproduces without the stub and the generation tests pass with it. Remaining Android gaps found by that scan are only used by tests (`ImageIO`, `BufferedImage`); `java.beans` is avoided by `ReflectiveWrapper`.
- **Fix: Gradle could not start (`java.io.tmpdir is set to a directory that doesn't exist: /data/data/com.termux/files/usr/tmp`)** for every generator (Forge, Fabric, NeoForge). The Termux OpenJDK hard-codes that default and ignores `TMPDIR`. Shared launcher fix in `BuildRunner`/`JavaRuntimeManager`/`RuntimeLayout`: the app's `cacheDir/gradle-tmp` is created and passed as `-Djava.io.tmpdir` to the launcher JVM, to the forked Gradle daemon (inside `-Dorg.gradle.jvmargs`, which takes precedence over a project's `gradle.properties`), and through `JAVA_TOOL_OPTIONS` to every other JVM Gradle forks; an inherited `-Djava.io.tmpdir` there is replaced, other options are kept. `TMPDIR` points to the same directory. `GRADLE_OPTS`/`JAVA_OPTS` are not read because `GradleMain` is started directly. Tests: stub Gradle reports the values it received; option merging.

## Phase 21 – MCreator plugin compatibility engine
- **Security (real hole closed).** FreeMarker was configured with its defaults, so a plugin template could run shell commands with `"freemarker.template.utility.Execute"?new()("…")`, and could reach Java reflection through `item.class`. Now: `?new` and `?api` are refused (`ALLOWS_NOTHING_RESOLVER`, API builtin off), `class`/`getClass`/`classLoader` and friends are refused on every wrapped object, and only objects of this app's own data model may be exposed to templates. All real generators (NeoForge 1.21.1/26.1.2/26.2/26.3, Forge 1.20.1, Fabric 26.1.2) still generate and pass the syntax check. `TemplateSecurityTest` covers the attack paths.
- **plugin.json**: `dependencies`, `javaplugin`, `info.credits`, `info.updateJSONURL`, `info.pluginPageID` are read (the update URL is never fetched).
- **Dependencies**: a plugin whose dependencies are not installed *and active* is inactive: its generators are not offered, not searched for imports and not used for builds (resolved to a fixed point, so A→B→C chains work; `core`, `mcreator-link`, `mcreator-localization` are MCreator-internal and treated as satisfied). The build says which plugin is missing.
- **`PluginDoctor`** (plugin_api, `Compat.kt`) – "Compatibility report", shown before installing (summary) and on demand per installed plugin. Every finding has a severity (blocker / warning / note) and a stable code: supported MCreator version, missing dependencies, desktop Java code (`javaplugin`, jars/classes – stored, never loaded), generator target (loader, Minecraft, Java, Gradle), import chain of each generator (`import:` entries that no active plugin provides), templates folder / `workspacebase`, element kinds a generator defines that this app cannot generate yet, folders only meant for MCreator's desktop editor, and a parse-only pass over every `.ftl` (FreeMarker syntax errors with file names, use of `?new`/`?api`/`statics`/`enums`, detected inside FreeMarker expressions only so Java ternaries like `a ? new X() : y` are not misreported). Nothing from a plugin is executed or loaded; the Gradle wrapper jar of generators is not counted as plugin code (it used to trigger the "desktop Java" confirmation for every generator plugin).
- Real-plugin test (`MCREATOR_SAMPLE_PLUGINS`): all six official generator plugins installed together → no blockers, all templates parse (1,636 in Fabric alone), Fabric alone correctly reports its missing imports.
- UI: "Check compatibility" button on every plugin card, report dialog, "Inactive: needs …" line, findings in the install confirmation (20 languages for the new labels; finding texts are technical English like the existing `issues`).

Not done / limits: MCreator's Java plugin API (plugin classes, Blockly editor, desktop UI) cannot run on Android and is reported, not emulated. A real Gradle build of Fabric/NeoForge cannot be run in the development sandbox (no network); it runs on the device.

## Phase 21b – projectile and overlay generated
- `projectile` (item shown, sound, power, damage, knockback, hitbox, fire/gravity/discard options, procedures on hitting a player/entity/block and on every flight tick) and `overlay` (HUD or vanilla-screen overlay with label / image / sprite components typed as lines, anchor points, optional per-component and overall display condition that must return yes/no) are generated by the generator's own templates, including registries (`Entities`), localisation keys of overlay labels (new `fromlist` support) and overlay textures (drawn in the app, one slot per image/sprite).
- Elements that cannot be generated are reported instead of half-generated: unknown projectile item, unknown procedure, a condition procedure that does not return yes/no, malformed or unknown overlay component lines.
- Verified on NeoForge 1.21.1, 26.1.2, 26.2, 26.3, Forge 1.20.1 and Fabric 26.1.2 (all generated Java is syntax-checked, all JSON parsed).

## Phase 22 – every element kind generated
- New generated kinds: `plant`, `fluid`, `biome`, `dimension`, `feature`, `structure`, `gui`. They run the generators' own FreeMarker templates (NeoForge 1.21.1, 26.1.2, 26.2, 26.3, Forge 1.20.1, Fabric 26.1.2); generated Java is syntax-checked and all JSON parsed in `WorldElementsTest` (6 tests, also under the Android simulation).
- `feature`: ore veins and block patches are built as MCreator's block tree and rendered with the generator's `features/*.json.ftl` blocks (own template engine for them). Biome modifiers, conditional feature classes and placed/configured features come from the generator.
- `structure`: palette + layers text → gzip NBT structure file (`DataVersion` per Minecraft version) plus structure, structure set and template pool templates.
- `gui`: components typed as lines (`kind | ... | x | y`, `key=value` settings), slots with limit and slot events, button/slider/slot network messages, menu and screen registration, lang keys.
- Template helpers added: `fp`, `thelper`, `w.itemBlock`, `generator.getElementPlainName`, `ModElementHandle.getType`, `getClass().getSimpleName()` for GUI components only, `mcc.getMethod` for `moveItemStackTo` (own implementation).
- Elements that cannot be generated are reported, never half-generated: unknown blocks/biomes/procedures, malformed layouts or components, dimension portals, Fabric fluids.
- Editor labels for the new fields exist in English and Turkish; other languages fall back to English.

## Phase 26 — Block procedure engine (2026.2.0)
- New `procedureBlocks` field on procedure elements: a stored block script (JSON) that is written to Java by the selected generator's own `procedures/<type>.java.ftl` templates (493 MCreator library blocks indexed in `procedures/blocks.tsv`) plus natively written built-ins (numbers, text, logic, arithmetic, variables, if/while/repeat/for, break/continue, return, print, procedure calls, dependency blocks).
- Validation before generation: unknown blocks, blocks the generator has no template for, empty inputs/fields, type mismatches, variable scope and types, Java keywords, unreachable blocks, never-ending loops, missing dependencies, return paths, recursive call circles. An invalid procedure is reported and left out; callers are reported too.
- Added the `opt` helper (`toInt`, `toFloat`, `removeParentheses`) the procedure templates need.
- Tests: `ProcedureBlocksTest`, `ProcedureCoverageTest` (149 of 171 statement blocks render with dummy inputs on neoforge-1.21.1; the rest need real dropdown values).
- NOT done in this phase: the visual block editor UI (scripts are stored/edited as JSON for now; the Java `procedureCode` field still works) and texture-editor changes.

## Phase 26b — Generator profiles and older generators
- `GeneratorProfile`: the selected generator (`forge-1.18.2`, `forge-1.20.1`, `neoforge-1.21.8`, `fabric-26.2`, ...) decides loader, build plugin, Java, fallback Gradle (used only when the generator declares none), cold-build time budget and notes. The build log prints the detected profile. Time budgets and Gradle fallbacks are estimates, not confirmed on a phone.
- Generated now with the real templates (sample set): Forge 1.18.2 / 1.19.2 / 1.19.4 / 1.20.1, NeoForge 1.21.1 / 1.21.8 / 26.1.2 / 26.2 / 26.3, Fabric 1.20.1 / 1.21.11 / 26.1.2 / 26.2. See `docs/COMPATIBILITY.md` for what each one cannot generate.
- Model compatibility for older templates: per-element `creativeTabs`/`creativeTab`, `transparencyType`, `useLootTableForDrops`, GUI `W`/`H`, `getGeneratableElement`, `generator.map` with mapped values, `opt` helpers and more string helpers.
- A template that needs something this app does not provide is now reported for that element and left out, instead of aborting the build.
- Global templates now get their `variables` (fixes Forge 1.18.2 fluid tags); a template the generator lists but does not ship is reported plainly.
- Texture model: ellipse, eyedropper, outline, brightness, noise, copy/paste and a layer stack (visibility, opacity, merge, duplicate, move) with tests. The editor screen does not use layers yet.

## Phase 26c — Procedure editor UI and unsupported types
- `ProcedureEditor` (Compose): searchable block picker, nested value/statement inputs, field dropdowns, move up/down, remove, live problem list using the same checker as the generator. Shown for the `procedureBlocks` field of procedure elements. Not compiled here.
- Element types a generator cannot write are no longer offered ("Not supported by this generator") and are not generated: types whose definition lists a template the generator package does not ship (Fabric 1.21.11: painting, villagerprofession) and fluids on Fabric 1.21+ / 26.x (need Minecraft's source).

## Phase 27 — Generation service (faster, incremental)
- Generation now writes into a staging folder and syncs it into the project (`GenSync`): files whose bytes did not change keep their modification time, stale files under `src/` are removed, files elsewhere are never deleted. Gradle therefore recompiles only what changed instead of everything after each generate (the old code deleted and rewrote all of `src/`). The build report shows "Project sync: N written, M unchanged".
- FreeMarker engines are shared for the life of the app per template-folder set (`TemplateEngine.shared`), so the second generation pass and later builds do not re-parse hundreds of templates.
- Block script warnings are listed in the build report.
- Not changed: Gradle's own daemon, and no parallel rendering (generation shares mutable state). Speed-ups are not measured on a phone.

## Phase 27b — Build hardening
- `mcreator.gradle` is now created before any build step (it was only created on a cold class index, so a second workspace on a warm machine could fail with "script not found"); the loader-mixing stop now also applies to the final generation pass.
- `CacheHealer`: after a failed Gradle run the app removes exactly the damaged cache entries named in the log (`metadata.bin` folders, truncated jars) and `BuildRunner` retries up to twice; network failures wait 20 s and retry.
- Stale jars in `build/libs` are removed before a build, and a jar is accepted only if it has compiled classes plus `mods.toml` / `neoforge.mods.toml` / `fabric.mod.json`.
- `docs/BUILD_GUIDE.md` for users.

## Phase 37 — Mobile Creator rebrand and armor layer import

- Rebrand: `MCreatorApp` → `MobileCreatorApp` (manifest updated), Gradle `rootProject.name = "MobileCreator"`, default JAR export folder `Download/MobileCreator/` (a custom export folder chosen in settings is untouched; JARs already exported to `Download/MCreator/` stay where they are).
- New independence notice (EN/TR) on the first-run setup screen, the home screen and a new About card in settings; download-transparency text on the setup screen.
- Added `LICENSE` (GPL-3.0, the Debian-packaged official text), `ASSETS_LICENSE.md`, comprehensive `.gitignore`, `fastlane/metadata` (en-US, tr-TR), rewritten README.
- Engine: `ImportFormatter` qualifies Minecraft classes whose simple name equals a generated class (`public abstract class ArmorItem extends ArmorItem` → `extends net.minecraft.world.item.ArmorItem`).
- Armor layer import: `ArmorLayers` validation (empty / wrong size / square → crop, scale), UI section (import layer 1/2, custom, replace, remove, preview, reset), texture editor zoom/pan, alpha slider, size and transparency info, armor warnings.
- Settings → "Report a problem": opens the mail app with a ready report (description, app/Android/device, optional last crash log) to contact.gsgyt@gmail.com. Nothing is sent by the app itself; the user presses send. `BugReport` in :core, tested.

## Phase 38

- Fix: `ProjectHygieneTest.noSecretsAreCommitted` failed on a real checkout because Termux/Android Studio creates `local.properties` there. It is replaced by `secretFilesAreIgnoredByGit`, which checks `.gitignore` instead of scanning the working folder.

## Phase 39 — resource fix (universal-abi2)

- Fix: `values-it/strings.xml` `startup_workspace_preparing` contained an unescaped apostrophe (`dell'area`), which made `:app:mergeDebugResources` fail ("Invalid unicode escape sequence in string"). Escaped it; all other locale files were scanned and had no further occurrences.
- Test: `ResourceSanityTest` (core) fails on unescaped apostrophes/quotes, duplicate keys and keys missing from any locale.

## Phase 39 — licenses and export folders (universal-abi3)

- Licenses: code and logo AFL-3.0 (`LICENSE` is a notice until the official AFL text is added), textures MIT, generator plugins GPL-3.0. Added `LICENSES/`, `THIRD_PARTY_NOTICES.md`, rewrote `ASSETS_LICENSE.md`; README, F-Droid descriptions and the in-app About text follow.
- Export: JARs go into `Download/MobileCreator/<mod name>/` (or `<chosen folder>/<mod name>/`), name from `ExportNames.modFolder`.
- fastlane changelogs for versionCode 2.
- Version name is exactly `2026.2` (versionCode 2).
- App ID is now app.mobilecreator.v2026_3 (code package unchanged; installs next to older versions). Resource lookups by name use the resource package, not the app ID.
- License field has a Choose button listing common licenses (MIT, AFL-3.0, GPL-3.0, ...); text can still be typed.
- The built-in NeoForge 26.1.2 generator and its bundled plugin (`generator-26.1.x.zip`) were removed from 2026.3. A workspace that used `neoforge-26.1.2` moves to `neoforge-26.3`. Generator plugins the user adds are still listed automatically.
- Translations: about 410 strings that were still English in the 19 non-English languages are now translated (coverage about 66% -> 93-99%; the rest are names like Java/Gradle/NBT). Build log warns when a texture's size does not fit its slot.
- Mob AI editor (auto or custom: swim, melee, panic, wander, watch player, look around, leap, avoid players, eat grass), 4 more immunities, animated portal texture (frame strip + speed), compiler-error card in the build tab (by element), all with 20-language strings. NOT compiled or tested: written after the test environment was lost.
- Blocks: optional separate texture on each face (top, left, front, right, back; main = bottom), with import by file name and 20-language strings. Not compiled or tested.
- The block texture section shows the unfolded cube (top, four sides, bottom) when each face has its own texture. Not compiled.
- License is now GPL-3.0-or-later for code and logo (LICENSE, README, notices, in-app text in 20 languages, hygiene test). F-Droid draft recipe in fdroid/. scripts/mc-update.sh puts new ZIPs into the project folders and the GitHub repository.
