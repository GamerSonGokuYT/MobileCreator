package app.mcreatormobile

import android.content.Context
import app.mcreatormobile.plugins.PluginManager
import java.io.File

/**
 * Generator packages shipped inside the APK (the ZIP files in the `bundled_plugins` assets folder). They are installed through the same
 * plugin code as a ZIP the user imports, once. A plugin the user later removes or disables is not put back, and a
 * plugin of the same id that the user already imported is left as it is.
 */
object BundledPlugins {
    private const val DIR = "bundled_plugins"

    /** Returns the ids of the plugins installed by this call (empty on every launch after the first). */
    fun installMissing(context: Context, plugins: PluginManager): List<String> {
        val prefs = context.getSharedPreferences("bundled_plugins", Context.MODE_PRIVATE)
        val installed = ArrayList<String>()
        val names = runCatching { context.assets.list(DIR) }.getOrNull().orEmpty().filter { it.endsWith(".zip") }.sorted()
        for (name in names) {
            val key = "done:$name"
            if (prefs.getBoolean(key, false)) continue
            val tmp = File(context.cacheDir, "bundled-$name")
            try {
                context.assets.open("$DIR/$name").use { input -> tmp.outputStream().use { input.copyTo(it) } }
                val id = plugins.analyze(tmp).manifest.id
                if (!plugins.isInstalled(id)) { plugins.install(tmp); installed += id }
                prefs.edit().putBoolean(key, true).apply()
            } catch (e: Exception) {
                // not marked as done: the next launch tries again; the app works without the plugin meanwhile
                android.util.Log.w("BundledPlugins", "Could not install $name: ${e.message}")
            } finally {
                tmp.delete()
            }
        }
        return installed
    }
}
