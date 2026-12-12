package app.mcreatormobile.core

import java.io.File

/**
 * Persists what happened right before the process died, so the next launch can show it. Android gives the user
 * only "app keeps stopping"; this keeps the real exception and the last build stage on disk.
 */
object CrashLog {
    private const val MAX = 12_000

    fun format(thread: String, t: Throwable): String = buildString {
        appendLine("Thread: $thread")
        appendLine("${t.javaClass.name}: ${t.message}")
        t.stackTrace.take(40).forEach { appendLine("  at $it") }
        var cause = t.cause
        var depth = 0
        while (cause != null && depth < 4) {
            appendLine("Caused by: ${cause.javaClass.name}: ${cause.message}")
            cause.stackTrace.take(15).forEach { appendLine("  at $it") }
            cause = cause.cause; depth++
        }
    }.takeLast(MAX)

    fun install(file: File) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, t ->
            runCatching { file.writeText(format(thread.name, t)) }
            previous?.uncaughtException(thread, t)
        }
    }

    fun read(file: File): String? = runCatching { file.takeIf { it.isFile }?.readText()?.takeIf { it.isNotBlank() } }.getOrNull()

    fun clear(file: File) { runCatching { file.delete() } }

    /** Appends one timestamped line; flushed immediately so it survives a kill. */
    fun mark(file: File, message: String) {
        runCatching { file.appendText("${java.time.LocalTime.now()} $message\n") }
    }
}
