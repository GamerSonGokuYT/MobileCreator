# Architecture notes

* Pure-JVM modules (`core`, `generators`, `workspace`, `gradle_manager`) hold all logic so it is unit-testable
  without an emulator. `app` only adapts them to Android (storage dirs, SAF, Compose).
* Storage: workspaces/backups, plugins and runtime files live in app-private `filesDir`; runtime directories are ABI-separated
  (`runtime-arm64/` or `runtime-x86_64/`). The `WorkspaceManager`, `PluginManager`, runtime-folder creation and bundled-plugin
  extraction are deferred until the user grants all-files access. App settings are read from app-private storage so the
  locale/theme can be applied before that grant. Import/export still uses the Storage Access Framework where possible.
* Runtime ABI: `RuntimeArchitecture.detect(Build.SUPPORTED_ABIS)` selects the first supported 64-bit ABI. ARM64 uses
  Termux `binary-aarch64/Packages`; x86_64 uses `binary-x86_64/Packages`. Both use the same official architecture-neutral
  Gradle distribution ZIP, verified by its published SHA-256 and executed on the selected JDK.
* Crash safety: `AtomicFiles.writeText` writes `*.tmp`, fsyncs, keeps the last healthy copy as `*.bak`, then swaps.
  `readWithRecovery` falls back to `.bak`. A workspace whose metadata is unreadable is still listed (and deletable);
  its files are never touched.
* Restore: validate archive in a staging folder -> safety backup -> swap folders; nothing changes if validation fails.
* Setup honesty: `EnvironmentChecker` reports READY only when files exist; the test build stays UNAVAILABLE until a
  real build runner writes the setup marker. Cleaning test-build output must only delete `RuntimeLayout.testBuildOutput`.
* Generators: each target is a data object; unverified fields are `null` and must be resolved from the generator's own
  template files, never guessed.

## Notes (Phase 37)

Armor layers: `TextureSlots` exposes layer 1 (`<name>`) and layer 2 (`<name>_leggings`); `ArmorLayers.prepare` validates; `TemplateGenerator.texture()` writes them to `assets/<modid>/textures/models/armor/<name>_layer_{1,2}.png`. `ImportFormatter.qualifyClashes` prevents a generated class from shadowing a Minecraft class of the same simple name. Compatibility class `javax.swing.tree.TreeNode` (FreeMarker's `TemplateElement` implements it; Android has no Swing) exists in `:app` (`src/main/java`) and `:plugin_api`.
