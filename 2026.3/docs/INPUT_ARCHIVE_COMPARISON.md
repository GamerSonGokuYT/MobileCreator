# Input archive comparison for the universal ABI merge

The two supplied archives were not identical and were not interchangeable:

- The language-progress workspace used the original application ID `app.mcreatormobile` and its runtime manager targeted the ARM64 Termux package index.
- The x86_64 workspace used a separate application ID, `app.mcreatormobile.x86_64`, and forced the x86_64 Termux package index.
- The ZIP entry lists differed (356 versus 355 entries); 34 shared paths had different contents, and the x86_64 archive had one x86-specific documentation file.

The universal workspace keeps the original `app.mcreatormobile` application ID and language resources, removes the separate x86-only application variant, and selects the runtime package index from Android's ordered ABI list. This allows one source tree and one APK to serve both supported 64-bit ABIs, subject to real-device build and runtime verification.
