package app.mcreatormobile.core

/**
 * Builds the text of a bug report e-mail. Nothing is sent by the app itself: the text is handed to the user's mail app,
 * where it can be read and edited before pressing send. Only what is listed here is included.
 */
object BugReport {
    const val EMAIL = "contact.gsgyt@gmail.com"
    private const val MAX_CRASH = 6_000

    fun subject(appVersion: String) = "Mobile Creator bug report ($appVersion)"

    private const val MAX_LOG = 4_000

    fun body(appVersion: String, androidVersion: String, device: String, description: String, crash: String?, buildLog: String? = null): String = buildString {
        appendLine(description.trim().ifEmpty { "(no description)" })
        appendLine()
        appendLine("--- App ---")
        appendLine("Mobile Creator $appVersion")
        appendLine("Android $androidVersion, $device")
        if (!crash.isNullOrBlank()) {
            appendLine()
            appendLine("--- Last crash log ---")
            appendLine(crash.takeLast(MAX_CRASH))
        }
        if (!buildLog.isNullOrBlank()) {
            appendLine()
            appendLine("--- End of the last build log ---")
            appendLine(buildLog.takeLast(MAX_LOG))
        }
    }
}
