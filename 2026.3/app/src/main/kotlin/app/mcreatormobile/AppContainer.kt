package app.mcreatormobile

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import app.mcreatormobile.core.SettingsStore
import app.mcreatormobile.generators.GeneratorRegistry
import app.mcreatormobile.gradle.GradleDistManager
import app.mcreatormobile.gradle.HttpDownloader
import app.mcreatormobile.gradle.JavaRuntimeManager
import app.mcreatormobile.gradle.RuntimeLayout
import app.mcreatormobile.plugins.PluginManager
import app.mcreatormobile.gradle.SetupOrchestrator
import app.mcreatormobile.gradle.SystemProcessRunner
import app.mcreatormobile.gradle.RuntimeArchitecture
import java.util.concurrent.ConcurrentHashMap
import app.mcreatormobile.gradle.SystemInfo
import app.mcreatormobile.workspace.WorkspaceManager
import java.io.File

/** Manual dependency container. All data lives in app-private storage and survives app restarts. */
class AppContainer(private val context: Context) {
    val settings = SettingsStore(File(context.filesDir, "settings.json"))
    val runtimeArchitecture: RuntimeArchitecture? = RuntimeArchitecture.detect(Build.SUPPORTED_ABIS.toList())
    val generators = GeneratorRegistry.builtIn()
    // Constructors create their directories, so defer them until storage access is granted.
    val workspaces: WorkspaceManager by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        WorkspaceManager(
            workspacesDir = File(context.filesDir, "workspaces"),
            backupsDir = File(context.filesDir, "backups"),
            generators = generators,
        )
    }
    // Per-ABI folders prevent binaries and cached dependencies from different CPU architectures mixing.
    private val runtimeId = runtimeArchitecture?.storageId ?: "unsupported"
    val runtimeLayout = RuntimeLayout(
        File(context.filesDir, "runtime-$runtimeId"),
        File(context.cacheDir, "gradle-tmp-$runtimeId"),
    )

    /** Truststore for the Java runtimes, built from the certificates Android trusts. */
    val trustStore = app.mcreatormobile.gradle.TrustStoreManager(runtimeLayout, AndroidCertificateSource)

    /** Build state per workspace; it outlives the screen, so leaving and re-entering the build tab shows the running build. */
    val buildStates = ConcurrentHashMap<String, kotlinx.coroutines.flow.MutableStateFlow<app.mcreatormobile.ui.workspace.BuildUi>>()
    val buildLogFile = File(runtimeLayout.root, "logs/last-build.log")

    private val downloader = HttpDownloader()
    private val runner = SystemProcessRunner()
    val java = JavaRuntimeManager(
        runtimeLayout, downloader, runner,
        architecture = runtimeArchitecture,
    )
    val gradle = GradleDistManager(runtimeLayout, downloader, runner, java)
    val setup = SetupOrchestrator(java, gradle)
    val tracker = SetupTracker()

    val plugins: PluginManager by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        PluginManager(File(context.filesDir, "plugins"))
    }

    @Volatile private var permissionGatedInitializationComplete = false

    /**
     * File preparation is intentionally deferred until MainActivity confirms MANAGE_EXTERNAL_STORAGE.
     * Internal settings can be read before this point; runtime folders and bundled plugin files cannot.
     */
    fun initializeAfterStoragePermission() {
        if (permissionGatedInitializationComplete) return
        synchronized(this) {
            if (permissionGatedInitializationComplete) return
            runtimeLayout.ensureDirs()
            app.mcreatormobile.core.CrashLog.install(File(context.filesDir, "last-crash.txt"))
            BundledPlugins.installMissing(context, plugins)
            refreshGenerators()
            permissionGatedInitializationComplete = true
        }
    }

    /** Makes the generator registry reflect the enabled plugins. Call after any plugin change. */
    fun refreshGenerators() {
        generators.setPluginGenerators(plugins.enabledGeneratorDescriptors())
    }

    fun systemInfo(): SystemInfo {
        val mem = ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mem)
        val free = StatFs(context.filesDir.absolutePath).availableBytes
        return SystemInfo(
            abis = Build.SUPPORTED_ABIS.toList(),
            sdkInt = Build.VERSION.SDK_INT,
            totalRamMb = mem.totalMem / (1024 * 1024),
            freeStorageMb = free / (1024 * 1024),
        )
    }
}
