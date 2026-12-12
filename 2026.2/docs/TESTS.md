# Test results (what was and was not run)

## Phase 39 universal ABI merge - current status

The ARM64 and x86_64 runtime managers have been combined behind `RuntimeArchitecture`. New/updated JVM tests cover ABI preference order,
the Termux index selected for each ABI, and rejection of unsupported devices before network access. The Android startup gate and Compose
screen have not been compiled or run in this authoring environment. Static checks confirmed all 20 locale resource folders parse and expose the same 1,086 string keys; the new startup and all-files permission messages are present in each locale.

**Not run for this merge:** Gradle test suite, Android `assembleDebug`/lint, Termux package download from a physical ARM64 phone,
and Java/Gradle execution inside a real Android Studio x86_64 AVD. The environment did not have a Gradle executable or downloaded
Gradle wrapper distribution, and no Android SDK/emulator was available. Therefore this archive is a source/workspace update, not a
verified APK.

## Historical baseline test report (before Phase 39)

Environment: Linux sandbox, no internet, no Android SDK, no Android device. The Kotlin 2.0.21 compiler bundled with Gradle was invoked
directly; the kotlinx-serialization compiler plugin was not available there.

**Previously reported passing: 37 JVM tests** (DownloaderTest, TermuxAndDebTest, RuntimeManagersTest, GeneratorRegistryTest, ZipSafeTest):
real HTTP downloads from a local server incl. Range resume, checksum mismatch, 404, no-network, cancel; apt index parsing and dependency
order; deb/tar extraction incl. symlinks, GNU long names, path traversal and symlink-escape rejection; Java install -> real execution of
the installed `bin/java` script -> READY; wrong major rejected; broken install detected and repaired; Java 8 = no source; non-arm64
rejected; mirror fallback; Gradle install/verify/run/remove with checksum rejection; setup orchestration incl. resume without re-downloading.

**Historical not run:** WorkspaceManager / settings JSON tests (need the kotlinx.serialization compiler plugin), the xz decompression path
(a stub was used; gzip path tested), the app module, any real Android device, any real download from Termux/Gradle servers, any real
Gradle or mod build. Requested tests 2-5 (installing real Java 8/17/21/25), 10-12, 13-17, 20-21 and 23 on a device were not performed.
- PluginTest: numeric supportedversions + real generator layout; ElementStoreTest: catalog defaults, choice validation.
- CodeGenTest: generated Java parses with javac, resources valid (JSON/TOML/PNG), stale files removed.
- CodeGenTest: synthetic plugin end-to-end (includes, mappings, conditions, paths, imports, lang), missing generator, YAML subset,
  import rules, and real plugins when MCREATOR_SAMPLE_PLUGINS is set.
- `TierPresetsTest`: vanilla preset values, CUSTOM no-op, all tiers pass element validation, catalog IRON defaults equal the IRON preset.

## Phase 19 focused checks

- `ImportFormatter.kt` + bounded `ClassIndexBuilder`: compiled directly with `kotlinc`; a temporary archive fixture passed (Minecraft namespace indexed, unrelated archive ignored).
- `JarFinder.kt`: compiled directly with `kotlinc`; runtime fixture passed (empty and malformed archives rejected, valid JAR accepted).
- Added JUnit tests for class-index limits and JAR validation. They are included in the workspace/gradle_manager test source sets but could not be run through Gradle in this sandbox.
- `:app` was not compiled: no Android SDK or Gradle executable was installed in that environment. No physical-device test was possible.

## Phase 37 tests

`ArmorLayersTest`, `ArmorGenerationTest`, `ArmorImportEndToEndTest` (armor import, generation, export), `Model3DTest`, `TexturePackTest`,
`ProjectHygieneTest` (manifest class, brand notice, LICENSE, fastlane files, gitignore rules). In the authoring harness 11 tests
(`CoreTest.settingsPersistAndSurviveCorruption` and 10 in `WorkspaceManagerTest`) fail only because the harness lacks the
kotlinx.serialization compiler plugin; they need a real Gradle build to be judged.
