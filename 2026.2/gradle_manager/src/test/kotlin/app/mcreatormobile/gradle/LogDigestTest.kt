package app.mcreatormobile.gradle

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LogDigestTest {
    private val trace = (1..40).joinToString("\n") { "\tat org.gradle.Foo.bar$it(Foo.java:$it)" }

    @Test fun stackFramesAreFolded() {
        val log = "BUILD FAILED\nCaused by: X\n$trace\n\tat a.B.c(B.java:1)\nlast line\n"
        val f = LogDigest.foldTraces(log)
        assertTrue("last line" in f && "BUILD FAILED" in f)
        assertTrue(f.lines().size < 20, f)
        assertTrue("more stack lines left out" in f)
    }

    @Test fun causeBlockAndCausedByAreExtracted() {
        val log = "x\n* What went wrong:\nExecution failed for task ':a'.\n> boom\n\n* Try:\n> Run with --stacktrace\n\nCaused by: java.io.IOException: nope\nCaused by: java.io.IOException: nope\n"
        val c = LogDigest.cause(log)
        assertTrue("boom" in c && "Run with" !in c)
        assertEquals(1, c.lines().count { it.trim() == "Caused by: java.io.IOException: nope" })
        assertEquals("", LogDigest.cause("nothing here"))
    }

    @Test fun longLogKeepsStartAndEnd() {
        val text = "HEAD-LINE\n" + "filler line\n".repeat(5000) + "FINAL-ERROR\n"
        val c = LogDigest.compact(text, 2000)
        assertTrue(c.length <= 2100, c.length.toString())
        assertTrue("HEAD-LINE" in c && "FINAL-ERROR" in c && "characters left out" in c)
    }

    @Test fun toolchainFailureIsDiagnosed() {
        val log = "at org.gradle.jvm.toolchain.internal.install.DefaultJavaToolchainProvisioningService\$ToolchainDownloadFailureTracker.buildFailureException(X.java:228)\n" +
            "at org.gradle.jvm.toolchain.internal.JavaToolchainQueryService.downloadToolchain(JavaToolchainQueryService.java:233)\n"
        assertEquals(DiagnosisKind.JAVA_VERSION, BuildDiagnosis.diagnose(log).first().kind)
        assertEquals(DiagnosisKind.JAVA_VERSION, BuildDiagnosis.diagnose("Cannot find a Java installation on your machine (Linux) matching: {languageVersion=21}").first().kind)
    }
}
