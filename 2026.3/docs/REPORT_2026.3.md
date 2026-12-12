# MobileCreator 2026.3 - change, test and gap report

Version `2026.3` (versionCode 3). Package name unchanged. No Bedrock code anywhere.

## What changed (verified in code)
- `generator-26.3.x.zip` is bundled (`app/src/main/assets/bundled_plugins/`) and installed on first launch like the other two.
- New built-in descriptor `neoforge-26.3` (`generators/.../neoforge_26_3/NeoForge263.kt`). It is a separate entry from `neoforge-1.21.1` and `neoforge-26.1.2`; nothing is shared. New projects default to `neoforge-26.3`; existing workspaces keep the generator stored in their metadata.
- Values in the descriptor come from the plugin files: buildfileversion `26.3.0.99`, ModDevGradle 2.0.148, Java 25, Gradle 9.8.2. The 1.21.1 plugin: NeoForge `21.1.265`, ModDevGradle 2.0.148, Java 21, Gradle 9.8.2 (these are the newer plugin ZIPs the owner supplied later; they replace the first copies). The 26.1.2 descriptor keeps Gradle 9.6.1 from its own wrapper.
- Plugin version check now follows 2026.3: a plugin declaring 2026.3 is "compatible"; one declaring only 2026.2 is no longer rejected but shown as "compatibility not declared"; older ones are still blocked. (The newer 26.3.x and 1.21.1 plugins declare no version, so they show as "not declared".)

## Template engine adapted to the real 2026.3 generator format
The newer `generator-26.3.x` and `generator-1.21.1` ZIPs use the 2026.3 generator format, which the engine did not support (first test run failed 10 code-generation tests). Added in `TemplateGenerator`/model classes (older generators keep the old path, detected by `types.base_` in `modbase/mod.java.ftl`):
- `types` is now a map of element lists (`types.blocks`, `types.base_items`, ...), base types come from each definition's `base_types:` (with element conditions), `common.<type>.yaml` templates are written per base type.
- `${...}` conditions can read the element lists (`blocks`, `items`, `biomes`, ...).
- Generator fragments (`fragments:` in definitions, `*.fragment.yaml`): `META-INF/accesstransformer.cfg` and mixin JSON are written when an element contributes one.
- New template API: `w.hasProcedure`, `w.resolveModNamespace`, `settings.getModIcon`, `StringUtils.escapeStringWithNewlines`, `getMetadata` on mod element refs, key bind trigger key object.
- New model properties with fixed defaults because the app has no editor for them: loot modifiers, armor translucency, forced redstone conduction, fuel procedures, tab "hide title", stripping results. Spawn egg colours are written for the new generators' item registry (defaults green/cream unless the element sets them).
- Flammable blocks now produce the NeoForge flammable data map (new generators), and mobs register their spawn egg through the item registry.
- Known quirk of the supplied plugin (not changed): `items.java.ftl` registers a fluid-handler capability for the bucket of every fluid, so a fluid without bucket would reference a bucket that is not registered. Not compiled here; if a build fails on it, give the fluid a bucket.

## ZIP comparison (from the files)
- Common: same 37 `*.definition.yaml` element definitions in 1.21.1, 26.1.2 and 26.3; same folder layout (`neoforge-*`, `datapack-*`, `resourcepack-*`, `workspacebase`); NeoForge ModDevGradle; Gradle 9.8.2 (26.1.2: 9.6.1); same import-formatter and texture folders.
- 26.3 vs 26.1.2: new procedure templates (get attribute default value, ground block position, ground position, snap entity to ground), new sign model/state templates, armor trim palette template instead of the trims atlas, compostables as Java + provider JSON, `any_biome_tag`. ModDevGradle 2.0.147 vs 2.0.141. Java 25 for both.
- 1.21.1 differs: Java 21, NeoForge 21.1.x (status `lts`), Minecraft 1.21.1 file formats.

## Tests actually run in this session (JVM harness, not Gradle/Android)
- plugin_api: 21 tests, all passed (including new 2026.3 / 2026.2 / 2025.x cases).
- core + workspace + generators: 151 tests run, 140 passed, 11 failed. All 11 failures are `SerializationException ... serialization compiler plugin is not applied`: the harness has no kotlinx.serialization compiler plugin (CoreTest.settingsPersistAndSurviveCorruption and 10 WorkspaceManagerTest cases). They passed on the real Gradle build before; not re-run on Gradle now.
- Generated-code tests for block/item/armor/entity/recipe/procedure run against the real 26.3, 1.21.1 and 26.1.x plugin templates (CodeGenTest, WorldElementsTest, CompatibilityTest, ProcedureBlocksTest, with `neoforge-26.3` now listed in ProcedureBlocksTest). They check generated text only.
- NOT run: Gradle build of the app, Android UI, a real mod build, Minecraft 26.3 start-up, save/reopen of the chosen generator through `WorkspaceManager` (blocked by the harness issue above), gradle_manager suite (unchanged code).

## Known gaps / not done (honest list)
- MCP local server: exists in MCreator 2026.3 (verified), but not implemented here. It would need an authenticated localhost server; not safe to add untested.
- Plugin sandboxing: the app reads generator plugins only (templates/YAML); Java plugins are not executed. Existing checks: manifest validation, version check, missing dependency/import, Java-code warning, template syntax check. Not done: conflict detection beyond duplicate ids, a hard API-version field.
- 2026.3 element/Blockly features (enchantment effects, new procedure blocks beyond what the plugin templates contain) were not added to the editors; the app UI is not MCreator's Blockly editor.
- targetSdk stays 28 on purpose (needed so Android 10+ lets the app run the downloaded Java/Gradle from private storage); raising it to 36 would break that. minSdk 30, compileSdk 35 unchanged.
- The mcreator-core, -link, -localization and -themes plugins were supplied but are not bundled: they extend the desktop MCreator (Swing UI, Blockly, Link, themes) and this app has none of those.
- Bundled plugin copies in the APK are now replaced on update when their SHA-256 changed (removed plugins stay removed).
- Themes: 20 presets already existed. Workspace migration with backup / broken-reference tool: not added.
- One universal APK serves ARM64 and x86_64 (see docs/UNIVERSAL_ABI.md); no separate ZIPs are needed.
- Multipart block states: implemented as text fields (see "Last round"); per-state collision shapes and vanilla properties are not.

## Fix after first phone run
- Plugin screen texts (`plugin_compat_ok` / `plugin_compat_no`, all 20 languages) still said "MCreator 2026.2"; they now say 2026.3.
- `RuntimeManagersTest.environmentCheckerNeverReportsReadyOnFreshInstall` expected the Gradle step of `neoforge-1.21.1` to be UNAVAILABLE, which was only true while the descriptor had no Gradle version. It now has 9.8.2 (from the plugin), so the step is NOT_READY; the test checks that, and still checks UNAVAILABLE for a descriptor without a version. gradle_manager: 72 tests pass in the JVM harness.

## Added after the first successful build (same version 2026.3)
- Editors: armor "translucent layers", creative tab "hide title", block "force redstone conduction", mob spawn egg base/spot colors (#RRGGBB). Each is read by the templates of the generators that use it; for a built-in generator that ignores an option the editor shows "This generator does not use this option" (`FieldSupport`, checked by searching the bundled generator files).
- (Earlier in this round these were listed as not added; stripping results, loot modifiers, fuel procedures and block states were added afterwards, see "Last round".)
- Workspace: changing a workspace's generator now makes a backup first (WorkspaceManager.update) and tells the user. Broken-reference, missing-procedure and missing-texture detection already existed (ProjectChecker, Build tab).
- Usage: batch PNG import in the Elements tab (file name = texture key; armor layers must have a valid size; the rest is counted as skipped), optional end of the last build log in the bug report e-mail, Guide dialog and Licenses dialog in Settings.
- All 31 new strings exist in the 20 UI languages (translated by the assistant, not by native speakers; please have them reviewed). `ResourceSanityTest` checks that every language has every key.
- AFL-3.0: the official text could not be placed in `LICENSE` from this environment (not available offline, and the fetch tool would not reproduce it verbatim). `scripts/fetch-afl-license.sh` downloads it from the SPDX list and checks it; run it once before publishing.
- Tests run in the JVM harness: 156 tests, 12 failures, all in WorkspaceManagerTest/CoreTest (kotlinx.serialization compiler plugin missing in the harness; includes the new `changingTheGeneratorKeepsABackupOfTheOldState`, which is therefore not verified here). Compose/UI code (Settings, Elements tab, view models) is not compiled in this environment.

## Last round (same version 2026.3)
- `LICENSE` now holds the official, unmodified AFL-3.0 text (supplied by the project owner) under a two-line header (SPDX id, copyright). The overview of the other parts' licenses moved to `ASSETS_LICENSE.md`. `scripts/fetch-afl-license.sh` is optional (only to compare). `ProjectHygieneTest` checks the key phrases.
- Stripping result (block and plant): new text field `strippingResult` (a registry name, `minecraft:...`, or `CUSTOM:element`). 26.3 writes the axe data map (`transformables.json`); 1.21.1 and 26.1.2 write the code in the block class. Not checked: that the written mod actually strips in the game.
- Loot modifiers: new loot table field `lootTableToModify`. Read by the 26.3 and 1.21.1 templates (26.1.2 has none; the editor says so).
- Fuel procedures: item extension fields `fuelPowerProcedure` (returns a number) and `fuelSuccessConditionProcedure` (returns yes/no); both get `itemstack`. Wrong dependencies/return types are reported by the existing procedure checks. Generated Java is syntax-checked only; it was not compiled against Minecraft.
- Block properties, block states and multipart models (block editor, group "Block states"): `blockProperties` (one per line: `name logic false`, `name int 0 15 0`, `name enum a,b,c a`), `blockStates` (one per line: `open=true,power=2`) and the switch `multipartModel`. Each state line gets its own texture slot `<block>_state<N>` in the Textures tab (placeholder colour when not drawn). Without multipart the app writes variants for every combination of the properties the states use (the last matching state wins, other combinations use the normal model); with multipart each state line is a part. Syntax and meaning errors (unknown property or value, more than 64 states or 512 combinations) skip the block and are reported, never guessed. The 26.1.2 generator has no multipart support, so a block with the switch on is reported for that generator. Not supported: per-state collision shapes, vanilla block state properties, per-state models other than the cube texture. The generated JSON and Java were checked for syntax in the harness (26.3 and 1.21.1, both modes); the mod was not run in Minecraft.
- Engine: list templates now evaluate their `condition`; `generator.map` knows `CUSTOM:` block properties; `prop.property().getClass().getSimpleName()` is allowed for block property types only.
- 9 new strings in all 20 languages (AI translation; please have them reviewed).
- Tests: `strippingResultLootModifierAndFuelProceduresReachTheOutput` (WorldElementsTest, runs the three built-in generators), FieldSupportTest additions. Harness run: 159 tests, the same 12 failures (WorkspaceManagerTest/CoreTest, kotlinx.serialization plugin missing here), all other tests pass. plugin_api and gradle_manager code was not touched this round and not re-run. Compose UI not compiled here.

## Round 3 (same version 2026.3)
- New element types, generated and tested on neoforge-26.3 only: armor trim, banner pattern, attribute, mob effect, special entity (boat/raft). The 1.21.1 and 26.1.2 definitions exist but were NOT tested.
- GUI designer (`GuiDesigner.kt`, logic in `GuiLayout.kt`, 5 JVM tests). The Compose file was NOT compiled here (no Android toolchain); only the logic is verified.
- Procedures already offer visual blocks and a code field together (existing editor); not changed this round.
- Tests run in the JVM harness: 165 run, 12 failures, all the known harness-only serialization-plugin ones (settings + WorkspaceManagerTest).
- Unverified: banner/shield/boat texture sizes (assumed), real mod builds, Minecraft runtime.
## Round 4 (same version 2026.3)
- Global triggers: a procedure can have a `trigger` (65 events of the generator's triggers folder). A procedure asking for values the trigger does not provide is reported, not generated. Tested on 26.3.
- Sound element (+ .ogg import, sounds.json, registry class, subtitles, files copied) and tag element (items/blocks/entity types, `CUSTOM:` names checked, replace flag). Tested on 26.3 and 1.21.1. Other elements (mobs, blocks) still do not offer own sounds in their editors.
- Block shape: `blockShape` (boxes, holes) and `blockStateShapes` (per state). Tested on 26.3 and 1.21.1. `blockBase` is now null like MCreator (the template needs that).
- Biome: dryFoliageColor (the only field the 26.3 templates read that the app lacked). Structure: nothing was found missing in the templates; I did not add anything there.
- Entity model and animation elements (paste Blockbench Java; the generator's own templates rewrite it) and a `mobModelName` field on mobs (built-in model or your own model class). Animations are written to the project but mobs cannot use them yet (mob `animations` list is still empty). Tested on 26.3 and 1.21.1.
- Workspace tools: per element, find where it is used, rename (references and textures follow), duplicate. Logic tested; the dialog (Compose) is not compiled here.
- Sound import UI (`SoundFilesSection.kt`) and GUI designer are Compose code that was never compiled here.
- Tests: 172 run, 12 failures = the same harness-only ones. plugin_api 21 pass.
- Round 5: mobs got idle/hurt/death/step sound fields; `CUSTOM:name` (a sound element) becomes `modid:name`, vanilla names stay as typed. Before this, any sound set on a mob/projectile failed because the plugins have no `sounds` mapping table (now identity). Tested on 26.3 and 1.21.1 (173 tests, same 12 harness-only failures). Blocks keep fixed sounds (the step-sound table); the `CUSTOM:` name is not checked for existence.
- Round 6: blocks can use their own sounds (break/step/place/hit/fall; the ones left empty fall back to stone, `CUSTOM:name` of a sound element works). Mobs can play `javaanimation` elements (`mobAnimations`, one line each: `element[.NAME] idle|walk [speed] [amplitude]`; the reference is checked and written as the full class name). A pasted `package` line in model/animation code is dropped. Tested on 26.3 and 1.21.1.
- Variables: a `variable` element (logic/number/string; scope world, map, player kept or reset on death, or session) is written through the generator's own `variableslist` template, so `<Mod>Variables.java` and its registration appear. There is no visual procedure editor that uses them: they are used from Java procedure code (for example `ModVariables.WorldVariables.get(world).name`). Item stack, block state, direction and the other types are not offered. Tested on 26.3 and 1.21.1.
- Structure import: pick a vanilla `.nbt` file (from a structure block) in the structure editor and its palette and layers are filled in. Entities and block entities (chests, signs) are not kept; blocks of other mods cannot be used. Tested by round trip.
- Tests: 179 run, 12 failures = the same harness-only ones. plugin_api 21 pass. Compose code of the new buttons was not compiled here.
- Round 7 (recipes and textures, found by generating every recipe type and every element type without textures):
  - Recipes: an empty recipe was written as a broken JSON file (`"result": "minecraft:"`) that Minecraft refuses to load; recipes with no ingredient, no result, a tag as result, or an item that does not exist (`banana`) are now reported and left out. Stone cutting and smithing wrote `minecraft:Blocks.STONE_BRICKS` / `minecraft:Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE` for the modern names (the mapping tables only know the old names): fixed. The smithing template was demanded although labelled optional: fixed.
  - Textures: fluids, GUI backgrounds and double plants used texture names the editor never offered (it offered `<name>`, the generator reads `<name>_still`, `<name>_flowing`, `<name>_bucket`, `<name>_gui`, `<name>_bottom`), so drawn textures were ignored and a placeholder was written. Mob effects had no icon at all (`textures/mob_effect/<name>.png`): now a slot and a placeholder. Elements without any texture (function, loot table, biome, ...) no longer show a texture slot or count as "not drawn". A test now checks the editor's slots against the files the generator writes, for every element type.
  - Not changed: dimension portals (`enablePortal` is ignored by this app, so a dimension has no portal block or portal texture).
- Not done: variable blocks in procedures, other variable types, structure jigsaw pools, 2026.2 (none of this was ported).

## Round 8
- Recipe board + full item search, build 'left out' card, global variable blocks, structure raw NBT passthrough, sound checks/preview, armor pieces as CUSTOM names.
- Not done: dimension portal (the generator's portal templates read Minecraft's own source, which is not on the device); banner/shield/boat texture sizes could not be verified offline.
