package app.mcreatormobile.workspace

import app.mcreatormobile.core.ErrorCode
import app.mcreatormobile.core.Field
import app.mcreatormobile.core.Validation
import app.mcreatormobile.core.ValidationException
import app.mcreatormobile.core.ZipSafe
import app.mcreatormobile.generators.GeneratorRegistry
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/**
 * Owns all workspaces on disk. Every workspace lives in its own folder
 * (`<workspacesDir>/<id>/`) so files and settings are fully independent from each other.
 * Backups are stored outside the workspace folders (`<backupsDir>/<id>/`).
 */
class WorkspaceManager(
    private val workspacesDir: File,
    private val backupsDir: File,
    private val generators: GeneratorRegistry,
    private val clock: () -> Long = System::currentTimeMillis,
    private val idFactory: () -> String = { UUID.randomUUID().toString() },
    private val maxBackups: Int = 10,
) {
    init {
        workspacesDir.mkdirs()
        backupsDir.mkdirs()
    }

    private val idRegex = Regex("^[A-Za-z0-9-]{1,64}$")
    private val subDirs = listOf("elements", "resources/textures", "resources/sounds")

    fun dir(id: String): File {
        require(idRegex.matches(id)) { "Invalid workspace id" }
        return File(workspacesDir, id)
    }

    private fun backupDir(id: String): File {
        require(idRegex.matches(id)) { "Invalid workspace id" }
        return File(backupsDir, id)
    }

    // ---- validation -------------------------------------------------------------------------

    fun validate(draft: WorkspaceDraft, checkGenerator: Boolean = true): Map<Field, ErrorCode> {
        val errors = linkedMapOf<Field, ErrorCode>()
        if (draft.name.isBlank()) errors[Field.NAME] = ErrorCode.REQUIRED
        if (!Validation.isValidModId(draft.modId)) errors[Field.MOD_ID] = ErrorCode.INVALID_MOD_ID
        if (!Validation.isValidPackage(draft.packageName)) errors[Field.PACKAGE] = ErrorCode.INVALID_PACKAGE
        if (draft.version.isBlank()) errors[Field.VERSION] = ErrorCode.REQUIRED
        if (checkGenerator && generators.find(draft.generatorId) == null) {
            errors[Field.GENERATOR] = ErrorCode.UNKNOWN_GENERATOR
        }
        return errors
    }

    private fun check(draft: WorkspaceDraft, checkGenerator: Boolean = true) {
        val errors = validate(draft, checkGenerator)
        if (errors.isNotEmpty()) throw ValidationException(errors)
    }

    // ---- CRUD -------------------------------------------------------------------------------

    fun create(draft: WorkspaceDraft): WorkspaceMeta {
        check(draft)
        val id = idFactory()
        val now = clock()
        val meta = WorkspaceMeta(
            id = id, name = draft.name.trim(), modId = draft.modId, author = draft.author.trim(),
            description = draft.description.trim(), version = draft.version.trim(),
            packageName = draft.packageName, license = draft.license.trim(),
            generatorId = draft.generatorId, createdAt = now, updatedAt = now,
        )
        val target = dir(id)
        val staging = File(workspacesDir, ".creating-$id")
        try {
            subDirs.forEach { File(staging, it).mkdirs() }
            MetaIO.write(staging, meta)
            if (!staging.renameTo(target)) throw IOException("Could not create workspace folder")
        } finally {
            if (staging.exists()) staging.deleteRecursively()
        }
        return meta
    }

    fun list(): List<WorkspaceEntry> {
        val dirs = workspacesDir.listFiles { f -> f.isDirectory && !f.name.startsWith(".") }.orEmpty()
        return dirs.map { d ->
            try {
                WorkspaceEntry(d.name, MetaIO.read(d).let { m -> generators.resolveId(m.generatorId).let { c -> if (c == m.generatorId) m else m.copy(generatorId = c) } }, null)
            } catch (e: Exception) {
                WorkspaceEntry(d.name, null, e.message ?: e::class.java.simpleName)
            }
        }.sortedWith(compareBy({ it.meta == null }, { -(it.meta?.updatedAt ?: 0L) }))
    }

    fun load(id: String): WorkspaceMeta {
        val d = dir(id)
        if (!d.isDirectory) throw NoSuchElementException("Workspace not found")
        val meta = MetaIO.read(d)
        val canonical = generators.resolveId(meta.generatorId)
        if (canonical == meta.generatorId) return meta
        // the generator this workspace used is no longer offered: move it to its replacement
        return meta.copy(generatorId = canonical).also { runCatching { MetaIO.write(d, it) } }
    }

    /** Replaces the editable fields of workspace [id]. Creation date and id are preserved. */
    fun update(id: String, draft: WorkspaceDraft): WorkspaceMeta {
        check(draft)
        val old = load(id)
        // Moving a workspace to another generator is a migration: keep a restorable copy of the old state first.
        if (draft.generatorId != old.generatorId) backup(id)
        val next = old.copy(
            name = draft.name.trim(), modId = draft.modId, author = draft.author.trim(),
            description = draft.description.trim(), version = draft.version.trim(),
            packageName = draft.packageName, license = draft.license.trim(),
            generatorId = draft.generatorId, updatedAt = clock(),
        )
        MetaIO.write(dir(id), next)
        return next
    }

    fun rename(id: String, newName: String): WorkspaceMeta = update(id, load(id).toDraft().copy(name = newName))

    /** [newName] is supplied by the caller so it can be localized. */
    fun duplicate(id: String, newName: String): WorkspaceMeta {
        val source = load(id)
        val newId = idFactory()
        val staging = File(workspacesDir, ".copying-$newId")
        try {
            dir(id).copyRecursively(staging, overwrite = false)
            val now = clock()
            MetaIO.write(staging, source.copy(id = newId, name = newName.trim(), createdAt = now, updatedAt = now))
            File(staging, MetaIO.FILE_NAME + ".bak").delete()
            if (!staging.renameTo(dir(newId))) throw IOException("Could not create workspace copy")
        } finally {
            if (staging.exists()) staging.deleteRecursively()
        }
        return load(newId)
    }

    fun delete(id: String) {
        val d = dir(id)
        if (d.exists() && !d.deleteRecursively()) throw IOException("Could not delete workspace files")
        backupDir(id).deleteRecursively()
    }

    // ---- backups ----------------------------------------------------------------------------

    fun backup(id: String): BackupInfo {
        val src = dir(id)
        if (!src.isDirectory) throw NoSuchElementException("Workspace not found")
        val dest = backupDir(id).apply { mkdirs() }
        var stamp = clock()
        var file = File(dest, "backup-$stamp.zip")
        while (file.exists()) {
            stamp++
            file = File(dest, "backup-$stamp.zip")
        }
        val tmp = File(dest, file.name + ".tmp")
        try {
            tmp.outputStream().use { ZipSafe.zipDirectory(src, it) }
            if (!tmp.renameTo(file)) throw IOException("Could not store backup")
        } finally {
            tmp.delete()
        }
        prune(id)
        return BackupInfo(file, stamp, file.length())
    }

    fun listBackups(id: String): List<BackupInfo> =
        backupDir(id).listFiles { f -> f.isFile && f.name.matches(Regex("backup-\\d+\\.zip")) }.orEmpty()
            .map { BackupInfo(it, it.name.removePrefix("backup-").removeSuffix(".zip").toLong(), it.length()) }
            .sortedByDescending { it.createdAt }

    private fun prune(id: String) {
        listBackups(id).drop(maxBackups).forEach { it.file.delete() }
    }

    /**
     * Restores [backupFile] over workspace [id]. A safety backup is made first, the archive is validated in
     * a staging folder, and the live folder is swapped only if the archive is a valid workspace.
     */
    fun restore(id: String, backupFile: File) {
        val allowed = backupDir(id).canonicalFile
        if (backupFile.canonicalFile.parentFile != allowed) throw IllegalArgumentException("Not a backup of this workspace")
        val live = dir(id)
        val staging = File(workspacesDir, ".restoring-$id")
        val old = File(workspacesDir, ".old-$id")
        staging.deleteRecursively()
        old.deleteRecursively()
        try {
            backupFile.inputStream().use { ZipSafe.extract(it, staging) }
            val meta = MetaIO.read(staging)
            if (meta.id != id) throw IOException("Backup belongs to a different workspace")
            if (live.isDirectory) backup(id)
            if (live.exists() && !live.renameTo(old)) throw IOException("Could not replace workspace")
            if (!staging.renameTo(live)) {
                old.renameTo(live)
                throw IOException("Could not restore workspace")
            }
        } finally {
            staging.deleteRecursively()
            old.deleteRecursively()
        }
    }

    // ---- import / export --------------------------------------------------------------------

    fun exportTo(id: String, out: OutputStream) {
        val src = dir(id)
        if (!src.isDirectory) throw NoSuchElementException("Workspace not found")
        ZipSafe.zipDirectory(src, out)
    }

    /** Imports a workspace ZIP as a new, independent workspace (always gets a fresh id). */
    fun importFrom(input: InputStream): WorkspaceMeta {
        val newId = idFactory()
        val staging = File(workspacesDir, ".import-$newId")
        try {
            ZipSafe.extract(input, staging)
            var root = staging
            if (!File(root, MetaIO.FILE_NAME).exists()) {
                val only = staging.listFiles()?.singleOrNull { it.isDirectory }
                if (only != null && File(only, MetaIO.FILE_NAME).exists()) root = only
            }
            val meta = MetaIO.read(root)
            check(meta.toDraft(), checkGenerator = false)
            val fixed = meta.copy(id = newId, updatedAt = clock())
            MetaIO.write(root, fixed)
            File(root, MetaIO.FILE_NAME + ".bak").delete()
            if (!root.renameTo(dir(newId))) throw IOException("Could not store imported workspace")
            return fixed
        } finally {
            if (staging.exists()) staging.deleteRecursively()
        }
    }
}
