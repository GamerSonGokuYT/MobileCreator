# Final test report (Phase 37)

Environment: Linux container, Java 17, hand-assembled Kotlin compiler + JUnit harness. **No Android SDK, no package-install network.**

| Test | Result |
|---|---|
| `./gradlew test` | NOT RUN (no Gradle dependency resolution here). JVM suites run through the harness instead, see below |
| `./gradlew assembleDebug` | NOT RUN (no Android SDK) — no APK was produced |
| `./gradlew lintDebug` | NOT RUN (no Android SDK) |
| core + generators + workspace JVM suites (harness) | 140 run, 129 PASS, 11 FAIL (see note) |
| gradle_manager JVM suites (harness) | 70 run, PASS |
| plugin_api JVM suites (harness) | 21 run, PASS |
| Armor: generation per piece, class-name clash, javac against API stubs | PASS (stubs are hand-written, not the real Minecraft jars) |
| Armor: import layer 1/2, replace, save/reopen, export contains `assets/<modid>/textures/models/armor/*_layer_{1,2}.png` | PASS (`ArmorLayersTest`, `ArmorImportEndToEndTest`) |
| Real Forge 1.20.1 / NeoForge `compileJava` | NOT RUN (no Minecraft jars, no network) |
| NeoForge 1.21.1 / 26.1.2 template generation tests | PASS (CodeGenTest, GeneratorRegistryTest etc.); real compile NOT RUN |
| ZIP security (`ZipSafeTest`) | PASS |
| Low-RAM planning (`MemoryBudget` via BuildHardeningTest) | PASS (planning logic only; no real low-RAM device run) |
| Compose UI (all of `:app`, incl. armor import UI) | NOT COMPILED, NOT RUN |
| Repository hygiene (`ProjectHygieneTest`, 6 tests) | PASS |

Note on the 11 failures: `CoreTest.settingsPersistAndSurviveCorruption` and 10 `WorkspaceManagerTest` tests throw
`Serializer for class ... is not found` because the harness has no kotlinx.serialization compiler plugin. They are
harness limitations, not verified app bugs, and not verified passing either: run them with the real Gradle build.
