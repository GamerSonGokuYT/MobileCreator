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
    private fun sha256(f: File): String =
        java.security.MessageDigest.getInstance("SHA-256").also { md -> f.inputStream().use { i -> val b = ByteArray(8192); while (true) { val n = i.read(b); if (n < 0) break; md.update(b, 0, n) } } }
            .digest().joinToString("") { "%02x".format(it) }

    private const val DIR = "bundled_plugins"

    /** Returns the ids of the plugins installed by this call (empty on every launch after the first). */
    fun installMissing(context: Context, plugins: PluginManager): List<String> {
        val prefs = context.getSharedPreferences("bundled_plugins", Context.MODE_PRIVATE)
        val installed = ArrayList<String>()
        val names = runCatching { context.assets.list(DIR) }.getOrNull().orEmpty().filter { it.endsWith(".zip") }.sorted()
        for (name in names) {
            val key = "done:$name"
            val done = prefs.getBoolean(key, false)
            val tmp = File(context.cacheDir, "bundled-$name")
            try {
                context.assets.open("$DIR/$name").use { input -> tmp.outputStream().use { input.copyTo(it) } }
                val sha = sha256(tmp)
                if (done && prefs.getString("sha:$name", null) == sha) continue
                val id = plugins.analyze(tmp).manifest.id
                when {
                    // first time: install unless the user already has a plugin of this id
                    !done -> if (!plugins.isInstalled(id)) { plugins.install(tmp); installed += id }
                    // the APK carries a newer copy than the one installed from it earlier: replace it (enabled/disabled state is kept);
                    // a plugin the user removed in the meantime stays removed
                    plugins.isInstalled(id) -> { plugins.install(tmp); installed += id }
                }
                prefs.edit().putBoolean(key, true).putString("sha:$name", sha).apply()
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
