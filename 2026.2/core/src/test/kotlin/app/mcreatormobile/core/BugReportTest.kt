package app.mcreatormobile.core

import kotlin.test.Test
import kotlin.test.assertTrue

class BugReportTest {
    @Test fun bodyHasDescriptionDeviceAndBoundedCrash() {
        val b = BugReport.body("2026.2.0", "14", "Pixel 7", "It closes when I tap Build", "x".repeat(20_000))
        assertTrue(b.startsWith("It closes when I tap Build"))
        assertTrue("Mobile Creator 2026.2.0" in b && "Android 14, Pixel 7" in b)
        assertTrue(b.length < 7_000)
    }
    @Test fun noCrashSectionWhenThereIsNoCrash() {
        val b = BugReport.body("1", "14", "d", "", null)
        assertTrue("Last crash log" !in b && "(no description)" in b)
        assertTrue(BugReport.EMAIL == "contact.gsgyt@gmail.com")
    }

    @Test fun buildLogIsOptionalAndShortened() {
        val without = BugReport.body("1", "14", "d", "x", null)
        assertTrue("build log" !in without)
        val with = BugReport.body("1", "14", "d", "x", null, "L".repeat(10_000) + "THE-END")
        assertTrue("--- End of the last build log ---" in with)
        assertTrue("THE-END" in with)
        assertTrue(with.length < 5_000)
    }
}
