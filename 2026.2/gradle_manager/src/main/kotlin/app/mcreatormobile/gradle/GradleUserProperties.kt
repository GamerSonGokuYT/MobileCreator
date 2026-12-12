package app.mcreatormobile.gradle

import java.io.File

/** Maintains one marked block in `GRADLE_USER_HOME/gradle.properties`; everything else in the file is kept. */
object GradleUserProperties {
    private const val BEGIN = "# >>> mobile-creator managed"
    private const val END = "# <<< mobile-creator managed"

    fun render(existing: String, props: Map<String, String>): String {
        val b = existing.indexOf(BEGIN)
        val e = existing.indexOf(END)
        val rest = if (b >= 0 && e > b) existing.removeRange(b, existing.indexOf('\n', e).let { if (it < 0) existing.length else it + 1 }) else existing
        val block = buildString {
            appendLine(BEGIN)
            props.forEach { (k, v) -> appendLine("$k=${v.replace("\\", "/").replace(":", "\\:")}") }
            appendLine(END)
        }
        return (if (rest.isBlank()) "" else rest.trimEnd() + "\n") + block
    }

    fun write(file: File, props: Map<String, String>) {
        val old = if (file.isFile) file.readText() else ""
        val new = render(old, props)
        if (new != old) { file.parentFile?.mkdirs(); file.writeText(new) }
    }
}
