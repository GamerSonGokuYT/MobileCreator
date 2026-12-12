package app.mcreatormobile.gradle

/**
 * Makes a long Gradle failure log readable and small enough for the screen without losing the cause.
 * Java stack traces are folded (the first lines of each trace stay), the part of Gradle's message that says what went wrong
 * and the `Caused by:` lines are pulled to the front, and if the text is still too long its start and end are kept
 * (the start has the environment lines, the end has the failure) instead of only the end.
 */
object LogDigest {
    private val frame = Regex("^\\s*(?:at\\s+\\S+\\(.*\\)|\\.\\.\\.\\s+\\d+\\s+(?:more|common frames omitted))\\s*$")

    /** Keeps at most [keep] consecutive stack frames and replaces the rest by one line telling how many were left out. */
    fun foldTraces(log: String, keep: Int = 6): String {
        val out = StringBuilder(log.length)
        var run = 0
        var skipped = 0
        fun flush() { if (skipped > 0) { out.append("\t… ").append(skipped).append(" more stack lines left out\n"); skipped = 0 }; run = 0 }
        for (line in log.lineSequence()) {
            if (frame.matches(line)) { run++; if (run <= keep) out.append(line).append('\n') else skipped++ }
            else { flush(); out.append(line).append('\n') }
        }
        flush()
        return if (log.endsWith("\n")) out.toString() else out.toString().removeSuffix("\n")
    }

    /** Gradle's "What went wrong" block plus the distinct `Caused by:` lines; empty when the log has neither. */
    fun cause(log: String, maxCaused: Int = 8): String {
        val lines = log.lines()
        val start = lines.indexOfFirst { it.trim() == "* What went wrong:" }
        val block = if (start < 0) emptyList() else lines.drop(start + 1).takeWhile { !it.startsWith("* Try:") && !it.startsWith("* Get more help") }.dropLastWhile { it.isBlank() }.take(25)
        val caused = lines.filter { it.trimStart().startsWith("Caused by:") }.map { it.trim().take(300) }.distinct().take(maxCaused)
        if (block.isEmpty() && caused.isEmpty()) return ""
        return buildString {
            if (block.isNotEmpty()) { appendLine("What went wrong:"); block.forEach { appendLine(it.take(400)) } }
            if (caused.isNotEmpty()) { appendLine("Caused by:"); caused.forEach { appendLine("  $it") } }
        }
    }

    /** Folded log, at most [max] characters: when too long the first quarter and the last three quarters are kept. */
    fun compact(text: String, max: Int = 20_000): String {
        val folded = foldTraces(text)
        if (folded.length <= max) return folded
        val head = max / 4
        val tail = max - head - 80
        return folded.take(head) + "\n… ${folded.length - head - tail} characters left out (the full log is in the log file) …\n" + folded.takeLast(tail)
    }
}
