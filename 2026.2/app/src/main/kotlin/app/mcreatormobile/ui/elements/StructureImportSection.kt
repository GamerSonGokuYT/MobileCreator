package app.mcreatormobile.ui.elements

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.mcreatormobile.R
import app.mcreatormobile.workspace.structures.StructureImport

/** Pick a vanilla structure `.nbt` file; its palette and layers replace the ones in the editor. */
@Composable
fun StructureImportSection(onImported: (palette: String, layers: String, raw: String) -> Unit) {
    val ctx = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val bytes = try { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } } catch (e: Exception) { null }
        val message = if (bytes == null) ctx.getString(R.string.st_import_fail, "?") else try {
            val r = StructureImport.import(bytes)
            onImported(r.palette, r.layers, r.raw)
            ctx.getString(R.string.st_import_ok, r.blockCount, r.width, r.height, r.depth) + r.notes.joinToString("") { "\n- $it" }
        } catch (e: Exception) { ctx.getString(R.string.st_import_fail, e.message ?: e.toString()) }
        Toast.makeText(ctx, message, Toast.LENGTH_LONG).show()
    }
    OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text(stringResource(R.string.st_import)) }
}
