package app.mcreatormobile.workspace

import app.mcreatormobile.core.AtomicFiles
import app.mcreatormobile.core.JsonConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File

@Serializable
data class WorkspaceMeta(
    val schemaVersion: Int = 1,
    val id: String,
    val name: String,
    val modId: String,
    val author: String = "",
    val description: String = "",
    val version: String = "1.0.0",
    val packageName: String,
    val license: String = "All Rights Reserved",
    val generatorId: String,
    val createdAt: Long,
    val updatedAt: Long,
)

/** Editable workspace fields (used for creation and for the settings form). */
data class WorkspaceDraft(
    val name: String = "",
    val modId: String = "",
    val author: String = "",
    val description: String = "",
    val version: String = "1.0.0",
    val packageName: String = "",
    val license: String = "All Rights Reserved",
    val generatorId: String = "",
)

fun WorkspaceMeta.toDraft() = WorkspaceDraft(name, modId, author, description, version, packageName, license, generatorId)

/** A workspace folder in the list; [meta] is null when its metadata cannot be read at all. */
data class WorkspaceEntry(val id: String, val meta: WorkspaceMeta?, val error: String?)

data class BackupInfo(val file: File, val createdAt: Long, val sizeBytes: Long)

/** Reads/writes `workspace.json` with crash-safe storage and `.bak` recovery. */
internal object MetaIO {
    const val FILE_NAME = "workspace.json"

    private fun parse(text: String): WorkspaceMeta {
        val meta = JsonConfig.json.decodeFromString<WorkspaceMeta>(text)
        require(meta.id.isNotBlank()) { "Workspace id is blank" }
        return meta
    }

    fun read(dir: File): WorkspaceMeta = AtomicFiles.readWithRecovery(File(dir, FILE_NAME), ::parse)

    fun write(dir: File, meta: WorkspaceMeta) {
        AtomicFiles.writeText(File(dir, FILE_NAME), JsonConfig.json.encodeToString(meta)) { current ->
            runCatching { parse(current) }.isSuccess
        }
    }
}
