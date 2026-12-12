package app.mcreatormobile.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Catches the mistakes that make `:app:mergeDebugResources` fail: unescaped apostrophes, duplicate or missing keys. */
class ResourceSanityTest {
    private val res: File = listOf(System.getenv("MC_PROJECT_ROOT"), "..", ".").filterNotNull().map { File(it, "app/src/main/res") }.first { it.isDirectory }
    private val files = res.listFiles { f -> f.isDirectory && f.name.startsWith("values") }!!.map { File(it, "strings.xml") }.filter { it.isFile }
    private val entry = Regex("""\s*<string name="([^"]+)"[^>]*>(.*)</string>\s*""")

    private fun entries(f: File) = f.readLines().mapNotNull { entry.matchEntire(it)?.destructured }.map { (k, v) -> k to v }

    @Test fun noUnescapedApostrophesOrQuotes() {
        for (f in files) for ((k, v) in entries(f)) {
            if (v.startsWith("\"") && v.endsWith("\"")) continue
            assertTrue(!Regex("""(?<!\\)'""").containsMatchIn(v), "${f.parentFile.name}/$k has an unescaped apostrophe")
            assertTrue(!Regex("""(?<!\\)"""").containsMatchIn(v), "${f.parentFile.name}/$k has an unescaped quote")
        }
    }

    @Test fun noDuplicateKeysAndEveryLocaleHasEveryKey() {
        val base = entries(File(res, "values/strings.xml")).map { it.first }
        assertEquals(base.size, base.toSet().size, "duplicate keys in values/")
        for (f in files) {
            val keys = entries(f).map { it.first }
            assertEquals(keys.size, keys.toSet().size, "duplicate keys in ${f.parentFile.name}")
            if (f.parentFile.name != "values") assertEquals(emptySet(), base.toSet() - keys.toSet(), "keys missing in ${f.parentFile.name}")
        }
    }
}
