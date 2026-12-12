package app.mcreatormobile.ui.elements

import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.mcreatormobile.R

/** Import Ogg files and tap one to add it to the list of files of a sound element. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SoundFilesSection(vm: ElementsViewModel, current: String, onChange: (String) -> Unit) {
    val ctx = LocalContext.current
    val files by vm.sounds.collectAsState()
    LaunchedEffect(Unit) { vm.loadSounds() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val read = uris.mapNotNull { u ->
            val name = try { ctx.contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } } catch (e: Exception) { null } ?: u.lastPathSegment.orEmpty()
            val bytes = try { ctx.contentResolver.openInputStream(u)?.use { it.readBytes() } } catch (e: Exception) { null } ?: return@mapNotNull null
            name to bytes
        }
        vm.importSounds(read) { ok, bad ->
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                Toast.makeText(ctx, ctx.getString(R.string.snd_import_result, ok, bad + (uris.size - read.size)), Toast.LENGTH_LONG).show()
            }
        }
    }
    val listed = current.lines().map { it.trim().removeSuffix(".ogg") }.filter { it.isNotEmpty() }.toSet()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton(onClick = { picker.launch(arrayOf("audio/ogg", "application/ogg", "audio/x-ogg", "application/octet-stream")) }) { Text(stringResource(R.string.snd_import)) }
        if (files.isEmpty()) Text(stringResource(R.string.snd_none), style = MaterialTheme.typography.bodySmall)
        else {
            Text(stringResource(R.string.snd_tap_add), style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                files.forEach { f ->
                    AssistChip(onClick = { if (f !in listed) onChange((current.trimEnd() + "\n" + f).trim()) }, label = { Text(if (f in listed) "✓ $f" else f) })
                    AssistChip(onClick = { playSound(ctx, vm.soundFile(f)) }, label = { Text("▶") })
                }
            }
        }
    }
}


/** Plays an imported Ogg file once (a new tap replaces the sound that is still playing). */
private var player: android.media.MediaPlayer? = null

private fun playSound(ctx: android.content.Context, file: java.io.File?) {
    if (file == null) return
    try {
        player?.release()
        player = android.media.MediaPlayer().apply {
            setDataSource(file.absolutePath)
            setOnCompletionListener { it.release(); if (player === it) player = null }
            prepare(); start()
        }
    } catch (e: Exception) {
        player?.release(); player = null
        Toast.makeText(ctx, ctx.getString(R.string.snd_play_fail), Toast.LENGTH_SHORT).show()
    }
}
