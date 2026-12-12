package app.mcreatormobile.workspace.codegen

import java.io.File

/** What a sync did: files written because they were new or different, left alone because identical, and removed because no longer generated. */
data class SyncStats(val written: Int, val unchanged: Int, val deleted: Int) {
    val total get() = written + unchanged
    override fun toString() = "$total files: $written written, $unchanged unchanged, $deleted removed"
}

/**
 * Moves a freshly generated tree into the project while touching only what changed. Gradle decides what to recompile
 * from file times, so rewriting identical sources made every build a full rebuild; here an unchanged file keeps its time.
 * Files under `src/` that are no longer generated are removed (as the old delete-everything approach did); files elsewhere are never removed.
 */
object GenSync {
    const val MANIFEST = ".mcm-generated"

    fun apply(stage: File, project: File): SyncStats {
        var written = 0; var unchanged = 0; var deleted = 0
        val fresh = HashSet<String>()
        stage.walkTopDown().filter { it.isFile }.forEach { f ->
            val rel = f.relativeTo(stage).invariantSeparatorsPath
            fresh += rel
            val dest = File(project, rel)
            if (dest.isFile && dest.length() == f.length() && dest.readBytes().contentEquals(f.readBytes())) { unchanged++; return@forEach }
            dest.parentFile.mkdirs(); f.copyTo(dest, overwrite = true); written++
        }
        val src = File(project, "src")
        if (src.isDirectory) src.walkBottomUp().forEach { f ->
            val rel = f.relativeTo(project).invariantSeparatorsPath
            if (f.isFile && rel !in fresh && f.delete()) deleted++
            else if (f.isDirectory && f != src && f.list().isNullOrEmpty()) f.delete()
        }
        File(project, MANIFEST).writeText(fresh.sorted().joinToString("\n"))
        return SyncStats(written, unchanged, deleted)
    }
}
