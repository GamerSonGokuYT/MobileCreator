# Known issues and risks

1. App module has never been compiled by me; expect small fixes on first sync.
2. Termux package names, the `lib/jvm/<dir>/bin/java` layout and runtime dependencies are assumed from the Termux
   repository structure for both `binary-aarch64` and `binary-x86_64`; hard-coded `/data/data/com.termux/...` RUNPATHs
   are handled only via `LD_LIBRARY_PATH`. Actual Java execution still needs physical-device/AVD validation.
3. Package index integrity relies on HTTPS only (the apt Release signature is not verified); `.deb` files are verified
   against the SHA-256 in that index.
4. Java 8: no configured full-JDK Android source for either supported ABI -> unavailable. Old Forge versions that need Java 8 cannot build.
5. `targetSdk 28` is required for executing downloaded binaries; not publishable on Google Play, and future Android
   versions may restrict it further.
6. Gradle's native-platform libraries are disabled (`-Dorg.gradle.native=false`); behaviour of full Gradle builds,
   daemons and memory limits on phones is untested.
7. Generator Java/Gradle requirements for the two NeoForge generators are still unverified (`null`); the plan is to
   read them from the generator template's wrapper (`WrapperProperties`) when workspace generation exists.
8. Plugin generators: loader and Minecraft version are inferred from the generator folder name (e.g. `neoforge-1.21.8`),
   Java from Mojang's requirement table; Gradle/loader versions and element support are not read yet because the
   internal generator.yaml structure is not documented on the MCreator wiki. A real example generator is needed.
9. Mod elements are stored but not turned into code, so they do not affect a build yet.

10. Code generation runs installed generator plugins' FreeMarker templates. Implemented element data models include item, food, tool, armor, block, living entity, recipe, damage type, game rule, painting, enchantment, function, loot table, potion, item extension and creative tab. Remaining element families are listed below.
11. New element-editor labels are translated to English and Turkish only.
12. Not compiled on Android here (no network for AGP): only JVM modules were compiled/tested; the Compose dropdown code is unverified until you build.

13. Code generation runs the generator plugin's own FreeMarker templates (`workspace/codegen/ftl`). The supported data models and tested generator combinations are documented in README.md and CHANGELOG.md. Generated Java parsing and resource validation have JVM tests; real Minecraft Gradle compilation and device builds remain unverified.
14. **Fabric 26.1.2 cannot generate**: its plugin imports the official generators `neoforge-26.1.2` and `datapack-26.1.x`, which ship inside MCreator, not in the plugin ZIP. They must be supplied as a generator plugin. The build reports the missing generator by name.
15. Java `import` lines are added by our own formatter (the templates leave them out). It needs the Minecraft/loader jars, so the first build runs `compileJava` once to make Gradle download them, then regenerates. The jar locations searched (Gradle cache, `build/moddev`, `.gradle`) are unverified on a real device.
16. FreeMarker is used with our own reflective object wrapper because the stock one needs `java.beans` (absent on Android). That Android behaviour is untested; the JVM tests pass.
17. Procedures, Blockly triggers, user-code-block preservation and variables (`variables/*.yaml` are not parsed) are not implemented. The 2D pixel-art texture editor exists; a 3D model/animation editor does not. Missing texture slots still receive placeholders.
18. Not compiled on Android here (no network for AGP): only JVM modules were compiled/tested; Compose code is unverified until you build.
19. The `MCreator Link` JARs are Minecraft mods (Arduino/Raspberry Pi bridge), not MCreator plugins; they cannot be installed through the plugin screen.
- Fabric: it imports neoforge-26.1.2 and datapack-26.1.x, so the generator-26.1.x plugin ZIP must be added as well; templates produce code, but the class index for Fabric/Minecraft packages relies on jars Gradle downloads in the first build phase (untested on device).
- Gradle/Java versions for 1.21.1 (Java 21) come from the generator's workspacebase; first build downloads Minecraft, which needs network.

## AI texture generation
Not implemented. It would need an on-device inference runtime plus a downloaded model, and a general Qwen model is not a pixel-art generator. It can't be built or verified without a device, so no placeholder button is shipped.

## Element kinds still missing
All element kinds are generated for real since Phase 22 (plant, fluid, biome, dimension, feature, structure and GUI included); nothing is stored-only any more. What each one cannot do on this device: **dimension portals and igniters** and **fluids on Fabric** need Minecraft's own source copied by the generator (`MinecraftCodeCopier`), which does not exist here, so a dimension is generated without a portal (reported as "<name> (portal)") and a Fabric fluid is reported and left out instead of half-generated; **feature** offers ore veins and block patches (not MCreator's free block-tree editor); **structure** is one building drawn as layers (no jigsaw pool editor, no import of existing `.nbt` files); the structure file's `DataVersion` is known for 1.20.1, 1.21.1 and 26.1.x (for 26.2/26.3 the 26.1 value is written and the game upgrades nothing, which is correct for current block names); **GUI** has label, tooltip, text field, button, checkbox, slider, image and item slots (no sprite, image-button or entity-model components), and it is opened from your own procedure code; the shift-click item-moving method that MCreator copies from Minecraft is written by this app with the same behaviour. Projectile and overlay are generated since Phase 21 (overlay components are typed as lines; entity-model overlay components and custom projectile Java models are not offered). Villager profession/trade, particle and custom code are generated for real since Phase 20; custom code is a class skeleton plus the members you type, not an editor that preserves hand edits to generated files. Item extensions cannot set dispenser behaviours. Loot tables have a single pool and no tags (MCreator itself drops tags).


## Android build-button crash investigation (phase 16 patch)

- The build path previously risked indexing too many JARs in the Android app process. Class indexing is now bounded by traversal depth, candidate count, per-archive size, per-archive class count and a 120,000-class total; only Minecraft/loader namespaces and project moddev artifacts are considered.
- Embedded Gradle now uses a device-available-memory budget, caps normal builds at 1 GiB heap, reduces workers under memory pressure, and keeps a final runner ceiling of 1.5 GiB/two workers. Parallel execution and configuration cache remain disabled.
- Missing `/jdk-classes.txt` no longer triggers a Kotlin null assertion; the build log can now show a useful import-index warning instead. Exceptions now include a short stack trace in the build log.
- These are source-level crash-risk fixes, not a claim that a JAR has been built on the user's phone. The app still requires a real Android build/run test with the installed Java runtime and each selected generator.
- Element coverage remains incomplete: current template-backed model support is not equivalent to full MCreator coverage. Types without a matching data model/template are still skipped and must not be presented as implemented.

- Generator lookup now resolves the owner plugin by the installed generator folder, including built-in descriptors whose source URL is a web page rather than a `plugin:` id. Installed plugin metadata now reads Java and Gradle requirements from `workspacebase/build.gradle` and `gradle-wrapper.properties`; the build screen reports a missing generator package/Gradle version instead of silently assuming one.


## Phase 18 validation and generator-picker fixes

- Element picker now resolves the installed generator owner by generator folder for built-in descriptors too; those descriptors often contain a web page URL rather than a `plugin:` source ID. This prevents the picker from treating the generator's supported definition list as unknown when the installed plugin is available.
- Build preflight no longer silently drops corrupt element JSON files with `mapNotNull`; it stops and reports the unreadable filenames so the user can repair or remove them.
- Element validation now checks cross-field constraints for crafting/cooking/smithing recipes, loot pool roll ranges and entry weights/counts, mob group min/max, armor piece selection, item-extension targets, and potion effect duration/amplifier values.
- One-character registry names are accepted, matching Minecraft identifier syntax.
- The pixel-art texture editor already supports drawing, PNG import, undo/redo, mirroring, flood fill and resize. A full 3D model/animation editor, Blockly procedure graph and configurable entity AI-goal editor are still not implemented. Biome, dimension, feature, structure, GUI, overlay, projectile, plant and fluid remain unavailable until their generator data models and UI are implemented.
- No Android device build or real Minecraft JAR build was available in this environment; these changes are source-level and require a device test.


## Phase 19 follow-up

- The build crash-risk mitigation is stronger but still cannot prevent Android from killing a process under every memory-pressure condition. Test on the actual phone with a clean workspace and the intended generator.
- JAR success now requires a readable, non-empty archive; this catches empty/truncated outputs but does not prove the mod loads in Minecraft.
- The Android Compose app and the full Gradle/JAR pipeline have not been compiled/executed on a physical Android device in this environment.
All element kinds are generated for real since Phase 22 (plant, fluid, biome, dimension, feature, structure and GUI included); nothing is stored-only any more. What each one cannot do on this device: **dimension portals and igniters** and **fluids on Fabric** need Minecraft's own source copied by the generator (`MinecraftCodeCopier`), which does not exist here, so a dimension is generated without a portal (reported as "<name> (portal)") and a Fabric fluid is reported and left out instead of half-generated; **feature** offers ore veins and block patches (not MCreator's free block-tree editor); **structure** is one building drawn as layers (no jigsaw pool editor, no import of existing `.nbt` files); the structure file's `DataVersion` is known for 1.20.1, 1.21.1 and 26.1.x (for 26.2/26.3 the 26.1 value is written and the game upgrades nothing, which is correct for current block names); **GUI** has label, tooltip, text field, button, checkbox, slider, image and item slots (no sprite, image-button or entity-model components), and it is opened from your own procedure code; the shift-click item-moving method that MCreator copies from Minecraft is written by this app with the same behaviour. Projectile and overlay are generated since Phase 21 (overlay components are typed as lines; entity-model overlay components and custom projectile Java models are not offered). Villager profession/trade, particle and custom code are generated for real since Phase 20; custom code is a class skeleton plus the members you type, not an editor that preserves hand edits to generated files. Item extensions cannot set dispenser behaviours. Loot tables have a single pool and no tags (MCreator itself drops tags).
Procedures are Java code, not Blockly blocks, and have no event triggers (they run only when another element calls them). Achievements have preset triggers only.

- A reported crash when pressing Build (app closes, repeated attempts end with "app keeps stopping") could not be reproduced here; no device log was available. Phase 20 contains a defensive fix and an on-device crash report (see CHANGELOG), but the root cause is unconfirmed. Other candidates are Android killing the app when RAM runs low while the separate Gradle JVM runs, or generated code that fails in Gradle.

- MCreator Java plugins (`javaplugin`, jars): reported as unsupported and never loaded. Top-level plugin folders for MCreator's desktop editor (Blockly blocks, UI, translations) are kept but unused.
- `PluginDoctor` finding texts are English only (technical wording with file names).

## Build (Phase 23)
- The hardening is covered by unit tests of the Gradle manager but has not been run on a phone; the real cause of an individual failure can only be confirmed from its report.
- Phones with under ~4 GB of free RAM may still be stopped by Android during a Minecraft build.
- The app module was not compiled in the authoring environment (no Android SDK); a compile error in `BuildService`, `AndroidCertificateSource` or `BuildViewModel` would show up on the first Gradle build.

## Phase 26
- No visual block editor yet: `procedureBlocks` has no Compose UI. Java code procedures work as before.
- Generated procedure bodies are not compiled by tests here (only syntax-checked structure); library blocks needing dropdown fields depend on correct field values.
- Nothing in this phase was built or run on a device; the app module was not compiled.
- Paper, Spigot and other non-mod generators are not supported (not wanted); old generators still cannot generate every element (see COMPATIBILITY.md).
- Fluids need Minecraft source on Fabric/Forge variants that copy vanilla code; they are reported, not generated.
- The texture editor screen has no layer UI yet; only the tested model exists.
- Profile build times and Gradle fallbacks for Forge 1.18-1.20, Fabric 1.20.x are untested on a device.

- Texture editor: the layer model and the extra tools (ellipse, outline, brightness, noise, copy/paste) exist in `workspace/textures` and are tested, but the editor screen does not use them yet. It was left out on purpose: the `app` module cannot be compiled here and a UI mistake would break the whole build.

## Release blockers and open items (Phase 37)

- `texture_pack.zip` and both bundled generator plugins are not license-verified (`ASSETS_LICENSE.md`).
- The Gradle wrapper files were generated offline with Gradle 8.14.3 (`gradle wrapper`); the wrapper has not been executed end to end (the 8.10.2 distribution could not be downloaded here).
- The authoring environment has no Android SDK and no network for package installs: `assembleDebug` and `lintDebug` were **not run**. The `:app` module (including the armor import UI and the 3D tools) has never been compiled by the authors.
- Generated Forge 1.20.1 code was compiled against API stubs, not the real Minecraft jars, so the real `compileJava` is unverified.
- Bottom-face and mirrored-limb orientation of the 3D mob painter is unverified against the game.
