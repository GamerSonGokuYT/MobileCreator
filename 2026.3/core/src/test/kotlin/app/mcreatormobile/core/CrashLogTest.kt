package app.mcreatormobile.core

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CrashLogTest {
    @Test fun formatKeepsTypeMessageStackAndCause() {
        val text = CrashLog.format("mc-build", StackOverflowError("deep").also { it.initCause(IllegalStateException("root")) })
        assertTrue(text.contains("Thread: mc-build") && text.contains("StackOverflowError: deep"), text)
        assertTrue(text.contains("Caused by: java.lang.IllegalStateException: root"), text)
    }

    @Test fun progressLinesSurviveAndCanBeCleared() {
        val dir = Files.createTempDirectory("crash").toFile()
        val f = java.io.File(dir, "build-progress.txt")
        assertNull(CrashLog.read(f))
        CrashLog.mark(f, "indexing classes"); CrashLog.mark(f, "generating code")
        val lines = CrashLog.read(f)!!.lines().filter { it.isNotBlank() }
        assertEquals(2, lines.size)
        assertTrue(lines[1].endsWith("generating code"))
        CrashLog.clear(f)
        assertNull(CrashLog.read(f))
    }

    @Test fun formatIsBounded() {
        val deep = RuntimeException("x".repeat(50_000))
        assertTrue(CrashLog.format("t", deep).length <= 12_000)
    }
}
