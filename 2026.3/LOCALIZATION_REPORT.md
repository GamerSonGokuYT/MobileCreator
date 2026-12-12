# Mobile Creator – Phase 38 localization audit

This report describes the localization changes in this workspace.

## Scope

- 20 locale resource sets are present: English, Turkish, German, Spanish, French, Hindi, Indonesian, Italian, Japanese, Korean, Dutch, Polish, Portuguese (Portugal and Brazil), Russian, Ukrainian, Vietnamese, Arabic, Simplified Chinese, and Traditional Chinese.
- The English resource catalog contains **1080 string keys**. Every locale contains the same 1080 keys.
- **942 user-facing keys** were treated as translatable. **138 keys** were deliberately left in English because they concern texture/3D/armor-layer functionality or contain texture-schema details.
- The `SettingsScreen.kt` theme, settings, and diagnostic labels were connected to Android string resources. `BuildTab.kt` uses localized title and description resources.
- Technical identifiers, item/registry names, `snake_case` data, procedure block IDs, and `blocks.tsv` were not renamed or translated.
- Texture editor, texture picker, 3D mob/model editor, and armor-layer import UI source files were left unchanged.

## Automated validation

- XML parse: passed for all locale files.
- Locale key parity: passed; no missing or extra keys.
- Duplicate string keys: none.
- Kotlin string references: **280** checked; missing references: **0**.
- Format placeholders (`%1$s`, `%1$d`, etc.): passed in all locale files.
- `blocks.tsv` byte-for-byte unchanged: **True**.

## Coverage snapshot

| Locale folder | Keys | Values different from English source | Values identical to English source |
|---|---:|---:|---:|
| `values-ar` | 1080 | 630 | 312 |
| `values-b+zh+Hans` | 1080 | 631 | 311 |
| `values-b+zh+Hant` | 1080 | 631 | 311 |
| `values-de` | 1080 | 645 | 297 |
| `values-es` | 1080 | 653 | 289 |
| `values-fr` | 1080 | 611 | 331 |
| `values-hi` | 1080 | 628 | 314 |
| `values-in` | 1080 | 633 | 309 |
| `values-it` | 1080 | 640 | 302 |
| `values-ja` | 1080 | 630 | 312 |
| `values-ko` | 1080 | 630 | 312 |
| `values-nl` | 1080 | 604 | 338 |
| `values-pl` | 1080 | 653 | 289 |
| `values-pt` | 1080 | 644 | 298 |
| `values-pt-rBR` | 1080 | 638 | 304 |
| `values-ru` | 1080 | 663 | 279 |
| `values-tr` | 1080 | 925 | 17 |
| `values-uk` | 1080 | 663 | 279 |
| `values-vi` | 1080 | 658 | 284 |

## Important translation limitation

This is an expanded localization draft, **not a fully native-reviewed translation release**. The 18 non-Turkish locale files now have broad glossary-based translations for short UI labels and exact translations for the added Settings/Build resources. However, some long explanatory descriptions, detailed error messages, and technical help text remain identical to the English source; some glossary-composed labels may also need native-language editing. Values identical to English can include intentionally shared technical terms, so the last table is a conservative string-difference metric rather than a claim of exact linguistic coverage.

## Build status

A Gradle resource/Kotlin build was attempted with `:app:processDebugResources :app:compileDebugKotlin --offline`, but the wrapper could not start because Gradle 8.10.2 was not cached and the environment could not resolve `services.gradle.org`. No `ANDROID_HOME` or `ANDROID_SDK_ROOT` is configured in this environment. Therefore, **a successful Android build has not been verified**.

## Settings: translation coverage indicator

- Added a translation percentage and progress bar beneath the selected language in Settings.
- Added a per-language percentage and progress bar to every row in the language picker, including System default.
- Progress bar colors are threshold-based: red below 60%, amber from 60% through 84%, and green from 85% upward.
- The System default row resolves the device locale and maps it to the supported language entry; unsupported system languages fall back to English coverage.
- Added `translation_progress_fmt` to all 20 resource configurations, with a localized label.
- Percentages are based on the share of user-facing string resources that differ from the English source. Technical identifiers, item/registry naming, keyboard key names, and texture/3D/armor editor resources are excluded by design. English is the source language and is shown as 100%.
- Current displayed coverage: English 100%, Turkish 99%, German 69%, French 65%, Spanish 70%, Portuguese (Portugal) 69%, Portuguese (Brazil) 68%, Russian 71%, Simplified Chinese 67%, Traditional Chinese 67%, Japanese 67%, Korean 67%, Italian 68%, Polish 70%, Arabic 67%, Hindi 67%, Indonesian 67%, Dutch 64%, Ukrainian 71%, Vietnamese 70%.
- Validation performed: all 20 `strings.xml` files parse successfully; Settings UI contains the language progress row, per-language progress indicators, color thresholds, and system-locale handling. Android/Gradle compilation was attempted, but could not run because the Gradle distribution host (`services.gradle.org`) could not be resolved; no Android SDK is configured in this environment.
