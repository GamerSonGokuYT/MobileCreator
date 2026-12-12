# F-Droid draft

`app.mobilecreator.v2026_3.yml` is a draft of the recipe F-Droid needs. It is **not submitted and not verified**.

Open points before a merge request to https://gitlab.com/fdroid/fdroiddata:

1. `texture_pack.zip` is not in the repository yet (it must be checked for Mojang copies first). The build needs it in `app/src/main/assets/`.
2. The app downloads Java (Termux package repository) and Gradle at run time and executes them. F-Droid may require an anti-feature label or refuse this; ask the F-Droid reviewers.
3. `targetSdk 28` is needed for that execution.
4. `assembleRelease` has to be run once without errors (`gradle assembleRelease`).
5. The repository holds two versions in the folders `2026.3` and `2026.2`; tag them `v2026.3` and `v2026.2`.
