# Third-party notices

| Component | Where | License | Notes |
|---|---|---|---|
| MCreator generator plugins `generator-1.21.1`, `generator-26.1.x` | `app/src/main/assets/bundled_plugins/` | GPL-3.0 (`LICENSES/GPL-3.0.txt`) | Obtained from the MCreator project (https://github.com/MCreator/MCreator), which states GPL-3.0 "if not otherwise stated in source files or other files of this project". Keep this notice; files you change must be marked as changed; the source of these plugins stays available under GPL-3.0. Some generators use official Minecraft mappings, which come under Mojang/Microsoft terms. **TODO (owner): add the exact upstream URL, version/commit and a list of changed files.** |
| FreeMarker | `workspace` / `plugin_api` dependency | Apache-2.0 | Check the exact version's license file when you publish. |
| Android Jetpack / Compose, Kotlin, kotlinx.serialization, kotlinx.coroutines, OkHttp (if used) | Gradle dependencies | Apache-2.0 | List generated from `gradle dependencies` before a release; not verified here. |
| Minecraft, Forge, NeoForge, Fabric | downloaded by Gradle while building a user's mod | their own licenses | Not distributed in this repository. |

The AFL-3.0 code and the GPL-3.0 generator data are separate files. The FSF lists AFL-3.0 as GPL-incompatible
for combining into one program; here the generators are loaded as data, not linked into the code. This is a
note, not legal advice.
