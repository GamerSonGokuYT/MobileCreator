package app.mcreatormobile.gradle

import java.io.File
import java.util.concurrent.TimeUnit

data class ProcessResult(val exitCode: Int, val output: String, val timedOut: Boolean) {
    val ok get() = !timedOut && exitCode == 0
}

/** Receives process output while it is produced (for the live log and the log file on disk). */
fun interface LogSink {
    fun write(chunk: String)
}

fun interface ProcessRunner {
    fun run(command: List<String>, env: Map<String, String>, workDir: File?, timeoutMs: Long): ProcessResult

    /** Same as [run] but also streams the output to [sink]; runners that cannot stream just ignore it. */
    fun run(command: List<String>, env: Map<String, String>, workDir: File?, timeoutMs: Long, sink: LogSink?): ProcessResult =
        run(command, env, workDir, timeoutMs)
}

/** Starts real OS processes. This is the only place that touches ProcessBuilder. */
class SystemProcessRunner : ProcessRunner {
    override fun run(command: List<String>, env: Map<String, String>, workDir: File?, timeoutMs: Long): ProcessResult =
        run(command, env, workDir, timeoutMs, null)

    override fun run(command: List<String>, env: Map<String, String>, workDir: File?, timeoutMs: Long, sink: LogSink?): ProcessResult {
        val pb = ProcessBuilder(command).redirectErrorStream(true)
        pb.environment().putAll(env)
        if (workDir != null) pb.directory(workDir)
        val process = try {
            pb.start()
        } catch (e: java.io.IOException) {
            return ProcessResult(-1, "Cannot start ${command.firstOrNull()}: ${e.message}", false)
        }
        val out = StringBuffer()
        val reader = Thread {
            process.inputStream.bufferedReader().use { r ->
                val buf = CharArray(4096)
                while (true) {
                    val n = r.read(buf)
                    if (n < 0) break
                    out.append(buf, 0, n)
                    if (sink != null) runCatching { sink.write(String(buf, 0, n)) }
                    if (out.length > 200_000) out.delete(0, out.length - 100_000)
                }
            }
        }.apply { isDaemon = true; start() }
        val finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        if (!finished) process.destroyForcibly()
        reader.join(2000)
        return ProcessResult(if (finished) process.exitValue() else -1, out.toString(), !finished)
    }
}
