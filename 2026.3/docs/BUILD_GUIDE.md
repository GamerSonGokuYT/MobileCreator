# Building a mod on your phone

A first build downloads Minecraft and the mod loader and prepares them (decompile/remap). On a phone this can take **15–90 minutes** and uses about **3 GB** of storage. Later builds are much faster because unchanged files are not recompiled.

Before you start
- Use Wi-Fi, plug the phone in, keep the app open (a notification shows while it works).
- Grant "all files access" before setup; Java/Gradle downloads and bundled-plugin extraction stay gated until permission is granted.
- Free at least 3 GB.
- The same APK detects `arm64-v8a` or `x86_64` automatically. The UI language follows Android's system/app locale; Java package architecture is selected from the Android ABI list, not the language.
- On the first launch after permission is granted, a circular configuration screen runs for at least 10 seconds before the detailed Java/Gradle setup screen.
- Pick the generator that matches the Minecraft version and loader you want; the build log's first lines show the detected profile (loader, Java, Gradle).

What the app does for you
- Picks Java and Gradle that fit the generator, checks memory, storage and certificates first.
- Retries up to twice when a download drops or a cache file was left half-written (it removes only the damaged files).
- Accepts the result only if Gradle succeeded **and** the jar contains compiled classes and the mod description file.
- Leaves out elements the chosen generator cannot write and lists them in the report.

If a build fails
1. Open the report and read the "Diagnosis" section first: it names out-of-memory, network, storage, Java and compile problems.
2. "Out of memory": lower other apps, or set Gradle memory to 1500–2048 MB in Settings.
3. "Generated code does not compile": send the first `error:` lines and the "unresolved classes" list.
4. Still stuck: clear the Gradle cache in Settings and build again (downloads start over).

Not guaranteed
- No build is verified on every phone or every generator version. Gradle versions chosen when a generator declares none are estimates.

## Phase 39 - one universal Android ABI build

The former separate ARM64 and x86_64 workspace variants are combined into one app identity (`app.mcreatormobile`). At startup,
`RuntimeArchitecture` selects `arm64-v8a` -> Termux `binary-aarch64`, or `x86_64` -> Termux `binary-x86_64`.
Gradle remains architecture-neutral and uses the same checked official distribution. Runtime files and Gradle caches are
stored in a per-ABI directory.

The app now shows a full-screen all-files access gate. No runtime downloads, workspace/plugin directory creation or bundled
plugin extraction starts until permission has been granted. On the first granted launch, a circular configuration screen
performs local initialization and displays for a minimum of 10 seconds; Java/Gradle download progress begins afterwards.
The display language continues to follow Android's locale preference.

## Phase 37

Runtime downloads (Java from the Termux repository, Gradle from services.gradle.org) are described in README section 9. Exported JARs go to `Download/MobileCreator/` unless a folder is chosen in settings.
