pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

// Android SDK location: use local.properties / ANDROID_HOME when present, otherwise look in the usual Termux places
// and write local.properties so the build does not stop with "SDK location not found".
run {
    val local = file("local.properties")
    val hasSdk = (local.isFile && local.readText().contains("sdk.dir")) || !System.getenv("ANDROID_HOME").isNullOrBlank() || !System.getenv("ANDROID_SDK_ROOT").isNullOrBlank()
    if (!hasSdk) {
        val prefix = System.getenv("PREFIX") ?: "/data/data/com.termux/files/usr"
        val home = System.getenv("HOME") ?: "/data/data/com.termux/files/home"
        val found = listOf("$prefix/share/android-sdk", "$prefix/opt/android-sdk", "$home/android-sdk", "$home/Android/Sdk", "$home/android-sdk-termux", "$home/sdk")
            .firstOrNull { File(it, "platforms").isDirectory || File(it, "build-tools").isDirectory }
        if (found != null) local.appendText("\nsdk.dir=$found\n")
    }
}

rootProject.name = "MobileCreator"

include(":app")
include(":core")
include(":generators")
include(":workspace")
include(":gradle_manager")
include(":plugin_api")
