package app.mcreatormobile.gradle

/**
 * CPU ABI selected for downloaded Android/Bionic tools.
 *
 * The app itself is a single architecture-neutral APK. At runtime we select the first supported
 * 64-bit ABI reported by Android and use the matching Termux repository index for Java packages.
 * Gradle distributions are architecture-neutral ZIPs; they run on the selected Java runtime.
 */
enum class RuntimeArchitecture(
    val androidAbi: String,
    val termuxIndexPath: String,
    val storageId: String,
    val displayName: String,
) {
    ARM64(
        androidAbi = "arm64-v8a",
        termuxIndexPath = "dists/stable/main/binary-aarch64/Packages",
        storageId = "arm64",
        displayName = "ARM64",
    ),
    X86_64(
        androidAbi = "x86_64",
        termuxIndexPath = "dists/stable/main/binary-x86_64/Packages",
        storageId = "x86_64",
        displayName = "x86_64",
    );

    companion object {
        /** Uses Android's ABI preference order, ignoring 32-bit ABIs. */
        fun detect(supportedAbis: List<String>): RuntimeArchitecture? =
            supportedAbis.firstNotNullOfOrNull { abi ->
                when (abi) {
                    ARM64.androidAbi -> ARM64
                    X86_64.androidAbi -> X86_64
                    else -> null
                }
            }
    }
}
