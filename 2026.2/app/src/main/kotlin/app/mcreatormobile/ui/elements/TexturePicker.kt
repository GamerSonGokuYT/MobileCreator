package app.mcreatormobile.ui.elements

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.mcreatormobile.R
import app.mcreatormobile.workspace.textures.LibraryMemory
import app.mcreatormobile.workspace.textures.PackEntry
import app.mcreatormobile.workspace.textures.Raster
import app.mcreatormobile.workspace.textures.TexturePack
import app.mcreatormobile.workspace.textures.UserTextures
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private const val PACK_ASSET = "texture_pack.zip"
private const val FAV = "@fav"
private const val RECENT = "@recent"
private const val MINE = "@mine"
private const val MINE_PREFIX = "@mine/"

/** Copies the bundled pack out of the APK once (a zip needs random access) and reopens it later without copying again. */
private fun openBundledPack(ctx: android.content.Context): TexturePack {
    val target = File(ctx.filesDir, PACK_ASSET)
    val stamp = File(ctx.filesDir, "$PACK_ASSET.stamp")
    // a new install/update may ship a different pack, so the copy is tied to the app's update time
    val now = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime.toString() } catch (e: Exception) { "?" }
    if (!target.exists() || !stamp.exists() || stamp.readText() != now) {
        val tmp = File(ctx.filesDir, "$PACK_ASSET.part")
        ctx.assets.open(PACK_ASSET).use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
        if (!tmp.renameTo(target)) { tmp.copyTo(target, overwrite = true); tmp.delete() }
        stamp.writeText(now)
    }
    return TexturePack(target)
}

private fun decodeRaster(bytes: ByteArray): Raster? {
    var bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
    if (bmp.width > Raster.MAX || bmp.height > Raster.MAX) { // the editor holds at most Raster.MAX px per side: shrink big pictures, keeping the shape
        val k = Raster.MAX.toFloat() / maxOf(bmp.width, bmp.height)
        bmp = Bitmap.createScaledBitmap(bmp, maxOf(1, (bmp.width * k).toInt()), maxOf(1, (bmp.height * k).toInt()), true)
    }
    val px = IntArray(bmp.width * bmp.height); bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
    return Raster(bmp.width, bmp.height, px)
}

/**
 * Browsable library of ready-made textures: category tabs plus favourites, recently used and the user's own pictures.
 * Tap a picture to see it in 3D and to use it; long-press marks a favourite. Choosing hands the pixels to [onPick].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TexturePickerDialog(onPick: (Raster) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    val pack by produceState<TexturePack?>(null) {
        value = try { withContext(Dispatchers.IO) { openBundledPack(ctx) } } catch (e: Exception) { failed = true; null }
    }
    // Capture the opened pack itself: reading the delegated `pack` inside onDispose would see the NEW value
    // when the key changes from null to the pack, and close the pack that was just opened.
    val opened = pack
    DisposableEffect(opened) { onDispose { try { opened?.close() } catch (_: Exception) { } } }

    val memory = remember { LibraryMemory(File(ctx.filesDir, "texture_library.txt")) }
    val users = remember { UserTextures(File(ctx.filesDir, "user_textures")) }
    var rev by remember { mutableIntStateOf(0) }          // bumps when favourites, recent or own pictures change
    var category by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var previewing by remember { mutableStateOf<PackEntry?>(null) }
    var pickFailed by remember { mutableStateOf(false) }
    var added by remember { mutableIntStateOf(-1) }       // result of the last "add pictures", -1 = none yet
    LaunchedEffect(pack) { if (category == null) category = pack?.categories?.firstOrNull() }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        var ok = 0
        for (uri in uris) {
            val r = try { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }?.let(::decodeRaster) } catch (e: Exception) { null } ?: continue
            val name = try { ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } } catch (e: Exception) { null }
            users.add(name ?: "texture", r); ok++
        }
        added = ok; if (ok > 0) { category = MINE; rev++ }
    }

    fun bytesOf(p: TexturePack, e: PackEntry): ByteArray? = if (e.path.startsWith(MINE_PREFIX)) users.bytes(e.name) else p.bytes(e)

    Dialog(onDismissRequest = { if (previewing != null) previewing = null else onClose() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Scaffold(topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.tex_pick_title)) },
                    navigationIcon = { TextButton(onClick = { if (previewing != null) previewing = null else onClose() }) { Text(stringResource(if (previewing != null) R.string.tex_pick_back else R.string.action_cancel)) } },
                )
            }) { pad ->
                Column(Modifier.fillMaxSize().padding(top = pad.calculateTopPadding()).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val p = pack
                    if (p == null) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            if (failed) Text(stringResource(R.string.tex_pick_failed)) else CircularProgressIndicator()
                        }
                        return@Column
                    }
                    val shown = previewing
                    if (shown != null) {
                        PreviewStep(
                            entry = shown, loadBytes = { bytesOf(p, shown) }, isFavorite = remember(rev, shown) { memory.isFavorite(shown.path) },
                            onFavorite = { memory.toggleFavorite(shown.path); rev++ },
                            onUse = { r -> memory.markUsed(shown.path); onPick(r) },
                        )
                        return@Column
                    }

                    val byPath = remember(p) { p.entries.associateBy { it.path } }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (listOf(FAV, RECENT, MINE) + p.categories).forEach { c ->
                            FilterChip(selected = c == category, onClick = { category = c }, label = { Text(categoryLabel(c)) })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = query, onValueChange = { query = it }, singleLine = true, modifier = Modifier.weight(1f),
                            label = { Text(stringResource(R.string.tex_pick_search)) },
                        )
                        OutlinedButton(onClick = { importer.launch(arrayOf("image/*")) }) { Text(stringResource(R.string.tex_pick_add)) }
                    }
                    val list = remember(p, category, query, rev) {
                        val q = query.trim()
                        val base: List<PackEntry> = when (category) {
                            null -> emptyList()
                            FAV -> memory.favorites().mapNotNull { path -> entryFor(path, byPath, users) }
                            RECENT -> memory.recent().mapNotNull { path -> entryFor(path, byPath, users) }
                            MINE -> users.names().map { PackEntry(MINE, it, MINE_PREFIX + it) }
                            else -> p.inCategory(category!!)
                        }
                        if (q.isEmpty()) base else base.filter { it.name.contains(q, ignoreCase = true) }
                    }
                    Text(stringResource(R.string.tex_pick_count, list.size) + " · " + stringResource(R.string.tex_pick_hint), style = MaterialTheme.typography.bodySmall)
                    if (added == 0) Text(stringResource(R.string.tex_pick_add_failed), color = MaterialTheme.colorScheme.error)
                    if (pickFailed) Text(stringResource(R.string.tex_pick_failed), color = MaterialTheme.colorScheme.error)
                    if (list.isEmpty()) {
                        Text(stringResource(R.string.tex_pick_empty), Modifier.padding(16.dp))
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(84.dp), modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 24.dp),
                        ) {
                            items(list, key = { it.path }) { e ->
                                PackCell(
                                    load = { bytesOf(p, e) }, entry = e, favorite = remember(rev, e.path) { memory.isFavorite(e.path) },
                                    onClick = { previewing = e },
                                    onLongClick = { memory.toggleFavorite(e.path); rev++ },
                                    onDelete = if (e.path.startsWith(MINE_PREFIX)) ({ users.delete(e.name); memory.forget(e.path); rev++ }) else null,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun entryFor(path: String, byPath: Map<String, PackEntry>, users: UserTextures): PackEntry? =
    if (path.startsWith(MINE_PREFIX)) path.removePrefix(MINE_PREFIX).takeIf { n -> users.names().contains(n) }?.let { PackEntry(MINE, it, path) } else byPath[path]

/** One picture in 3D with the "use" button. */
@Composable
private fun PreviewStep(entry: PackEntry, loadBytes: () -> ByteArray?, isFavorite: Boolean, onFavorite: () -> Unit, onUse: (Raster) -> Unit) {
    val raster = remember(entry) { try { loadBytes()?.let(::decodeRaster) } catch (e: Exception) { null } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(entry.name, style = MaterialTheme.typography.titleMedium)
        if (raster == null) {
            Text(stringResource(R.string.tex_pick_failed), color = MaterialTheme.colorScheme.error)
        } else {
            Text(stringResource(R.string.tex_preview3d) + " · ${raster.width}×${raster.height}", style = MaterialTheme.typography.bodySmall)
            Preview3DPanel(raster, Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onFavorite) { Text((if (isFavorite) "★ " else "☆ ") + stringResource(R.string.tex_pick_fav)) }
                Button(onClick = { onUse(raster) }) { Text(stringResource(R.string.tex_pick_use)) }
            }
        }
    }
}

@Composable
private fun PackCell(load: () -> ByteArray?, entry: PackEntry, favorite: Boolean, onClick: () -> Unit, onLongClick: () -> Unit, onDelete: (() -> Unit)?) {
    val bmp: Bitmap? by produceState<Bitmap?>(null, entry) {
        value = withContext(Dispatchers.IO) { try { load()?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } } catch (e: Exception) { null } }
    }
    Column(
        Modifier.pointerInput(entry.path) { detectTapGestures(onTap = { onClick() }, onLongPress = { onLongClick() }) },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).background(Color(0xFF3A3A3A)), contentAlignment = Alignment.Center) {
            bmp?.let { Image(it.asImageBitmap(), entry.name, Modifier.fillMaxSize().padding(4.dp), contentScale = ContentScale.Fit, filterQuality = FilterQuality.None) }
            if (favorite) Text("★", Modifier.align(Alignment.TopStart).padding(2.dp), color = Color(0xFFFFD54F))
            if (onDelete != null) Text("✕", Modifier.align(Alignment.TopEnd).clickable(onClick = onDelete).padding(6.dp), color = Color.White)
        }
        Text(entry.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun categoryLabel(category: String): String {
    val key = when (category) { FAV -> "tex_cat_fav"; RECENT -> "tex_cat_recent"; MINE -> "tex_cat_mine"; else -> "tex_cat_$category" }
    val ctx = LocalContext.current
    val id = ctx.resources.getIdentifier(key, "string", ctx.resources.getResourcePackageName(app.mcreatormobile.R.string.app_name))
    return if (id != 0) stringResource(id) else category
}
