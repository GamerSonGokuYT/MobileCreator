# Asset licenses

This file records where each bundled asset comes from and whether its license has been **verified**. Nothing here
was invented: where a source or license could not be confirmed it says so. The GPL-3.0-or-later license of the
Mobile Creator source code (see `LICENSE`) does **not** automatically apply to these third-party files.

| Asset | Source | License | Distribution status |
|---|---|---|---|
| `app/src/main/assets/texture_pack.zip` (5,358 pictures, ~13 MB) | Statement by the project owner: made by the owner and friends for this project. Not independently verified by the code authors. | **MIT** (`LICENSES/MIT.txt`) | Distributable under MIT **if** every picture really is the owner's work. Any picture that copies or recolors a Mojang/Minecraft texture is not covered and must be removed. |
| `app/src/main/assets/bundled_plugins/generator-1.21.1.zip` | MCreator generator plugin (`plugin.json` id `generator-1.21.1`), as stated by the owner. | **GPL-3.0** (`LICENSES/GPL-3.0.txt`) | Redistributable under GPL-3.0 with upstream notices kept and changes marked. See `THIRD_PARTY_NOTICES.md`. Some generators use official Minecraft mappings under a Microsoft license. |
| `app/src/main/assets/bundled_plugins/generator-26.3.x.zip` | Same (`plugin.json` id `generator-26.3.x`, declares MCreator 2026.3). | **GPL-3.0** | Same. |
| `app/src/main/res/drawable-nodpi/logo*.png` and launcher icons | Owner's own work. | **GPL-3.0-or-later** | Distributable. |
| Source code | Mobile Creator authors | **GPL-3.0-or-later** (see `LICENSE`) | Distributable; `LICENSE` holds the GPL-3.0 text. |

## What a release needs

1. Remove any texture picture that is not the owner's own work (for example copies of Mojang textures).
2. Add the upstream URL, version/commit and changed-file list for each generator plugin to `THIRD_PARTY_NOTICES.md`.

Statements marked "owner" come from the project owner and were not checked by the code authors.

## Licenses of the other parts (moved here from LICENSE)

- Texture pack (`app/src/main/assets/texture_pack.zip`): MIT (`LICENSES/MIT.txt`)
- Bundled generator plugins (`app/src/main/assets/bundled_plugins/*.zip`): GPL-3.0 (`LICENSES/GPL-3.0.txt`), from MCreator
- Third-party libraries: their own licenses (`THIRD_PARTY_NOTICES.md`)
