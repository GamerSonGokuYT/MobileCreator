# Universal ARM64 / x86_64 Android runtime

This is one Android app/workspace, not two separate application variants.

## Detection

`RuntimeArchitecture.detect(Build.SUPPORTED_ABIS.toList())` uses Android's ABI preference order and chooses the first
supported 64-bit architecture:
- `arm64-v8a` -> ARM64
- `x86_64` -> x86_64 Android Studio AVD/emulator

The device's language does not select a CPU architecture. Android's locale controls translated UI strings separately.

## Java sources

The runtime manager chooses the matching Termux Bionic package index:
- ARM64: `dists/stable/main/binary-aarch64/Packages`
- x86_64: `dists/stable/main/binary-x86_64/Packages`

Java 17, 21 and 25 are configured. Java 8 has no source configured and is reported unavailable. Package downloads are
checked against the SHA-256 entry in the selected package index before extraction; the installed `bin/java -version`
must report the expected version.

## Gradle

The official Gradle `-bin.zip` distribution is architecture-neutral. Both architectures use the same version URL and
published `.sha256` digest. The runtime manager starts `GradleMain --version` using Java 17 from the selected ABI and only
marks the distribution ready after that command succeeds.

## Storage and first launch

Runtime, Gradle, Gradle user-home and temporary directories are isolated under an ABI-specific root:
`runtime-arm64` or `runtime-x86_64`. The all-files access screen appears before setup. Runtime directory creation,
bundled-plugin extraction and background Java/Gradle downloads are gated behind the grant. A first-run configuration
screen performs local initialization for a minimum of 10 seconds, then the regular setup screen begins downloads.

## Validation status

The project sources and archive structure were inspected and statically checked during this merge. A Gradle build, JVM
test suite, real ARM64 Android phone run and real x86_64 Android Studio AVD run still need to be performed in an
environment with the Android SDK and Gradle distribution available. Do not treat this source merge as proof that either
runtime has completed an on-device `java -version` check.
