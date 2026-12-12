package app.mcreatormobile.ui.elements

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import app.mcreatormobile.MobileCreatorApp
import app.mcreatormobile.ui.common.UiEvent
import app.mcreatormobile.ui.common.userMessage
import app.mcreatormobile.workspace.codegen.ftl.GeneratorPack
import app.mcreatormobile.workspace.codegen.ftl.VanillaItems
import app.mcreatormobile.workspace.elements.ElementEntry
import app.mcreatormobile.workspace.elements.ElementError
import app.mcreatormobile.workspace.elements.ElementStore
import app.mcreatormobile.workspace.elements.ElementTypes
import app.mcreatormobile.workspace.elements.ElementValidationException
import app.mcreatormobile.workspace.elements.ModElement
import app.mcreatormobile.workspace.sounds.SoundStore
import app.mcreatormobile.workspace.textures.Raster
import app.mcreatormobile.workspace.textures.TextureStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

class ElementsViewModel(app: Application, handle: SavedStateHandle) : AndroidViewModel(app) {
    private val c = (app as MobileCreatorApp).container
    private val id: String = checkNotNull(handle["id"])
    private val store = ElementStore(File(c.workspaces.dir(id), "elements"))

    private val textures = TextureStore(File(c.workspaces.dir(id), "resources/textures"))
    private val soundStore = SoundStore(File(c.workspaces.dir(id), "resources/sounds"))
    private val _sounds = MutableStateFlow<List<String>>(emptyList())
    /** Names (without .ogg) of the sound files the user imported. */
    val sounds: StateFlow<List<String>> = _sounds.asStateFlow()
    /** Imports Ogg files ([displayName] to bytes); returns through [onDone] how many were Ogg and how many were refused. */
    fun importSounds(files: List<Pair<String, ByteArray>>, onDone: (imported: Int, refused: Int) -> Unit) = io {
        var ok = 0; var bad = 0
        for ((name, bytes) in files) {
            if (app.mcreatormobile.workspace.sounds.SoundStore.isOgg(bytes)) { soundStore.save(app.mcreatormobile.workspace.sounds.SoundStore.keyFor(name), bytes); ok++ } else bad++
        }
        _sounds.value = soundStore.keys()
        onDone(ok, bad)
    }
    fun removeSound(key: String) = io { soundStore.delete(key); _sounds.value = soundStore.keys() }
    fun soundFile(key: String): File? = soundStore.fileOf(key)
    fun loadSounds() = io { _sounds.value = soundStore.keys() }

    private val _drawn = MutableStateFlow<Set<String>>(emptySet())
    /** Keys of the textures the user has drawn or imported. */
    val drawn: StateFlow<Set<String>> = _drawn.asStateFlow()
    private val _rev = MutableStateFlow(0)
    /** Counts every texture save/removal: replacing a picture does not change the key set, so [drawn] alone cannot tell the previews to redraw. */
    val rev: StateFlow<Int> = _rev.asStateFlow()

    fun loadTexture(key: String): Raster? = try { textures.load(key) } catch (e: Exception) { null }
    fun saveTexture(key: String, raster: Raster) = io { textures.save(key, raster); _drawn.value = textures.keys().toSet(); _rev.value += 1 }
    fun removeTexture(key: String) = io { textures.delete(key); _drawn.value = textures.keys().toSet(); _rev.value += 1 }

    private val _items = MutableStateFlow<List<ElementEntry>>(emptyList())
    val items: StateFlow<List<ElementEntry>> = _items.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    /** Element definitions the workspace's generator provides; null while unknown (no generator or still loading). */
    private val _definitions = MutableStateFlow<Set<String>?>(null)
    val definitions: StateFlow<Set<String>?> = _definitions.asStateFlow()

    private val _vanilla = MutableStateFlow<List<String>>(emptyList())
    val vanillaItems: StateFlow<List<String>> = _vanilla.asStateFlow()

    init {
        refresh()
        io { _drawn.value = textures.keys().toSet() }
        io {
            val meta = c.workspaces.load(id)
            val gen = c.generators.find(meta.generatorId) ?: return@io
            val enabled = c.plugins.list().filter { it.active }
            val explicitPluginId = gen.sourceUrl.removePrefix("plugin:").takeIf { gen.sourceUrl.startsWith("plugin:") }
            // Built-in generator descriptors often point to an information page, not a plugin ID.
            // Resolve the installed owner by the actual generator folder, as the build pipeline does.
            val owner = enabled.firstOrNull { plugin ->
                (explicitPluginId == null || plugin.id == explicitPluginId) && plugin.generators.any { it.folder == gen.id }
            } ?: return@io
            val pack = try { GeneratorPack(c.plugins.generatorSearchDirs(owner.id), gen.id) } catch (e: Exception) { null }
            _definitions.value = try { pack?.usableDefinitionNames() } catch (e: Exception) { null }
            if (pack != null) _vanilla.value = VanillaItems.of(pack)
        }
    }

    private fun io(block: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try { block() } catch (e: Exception) { _events.tryEmit(UiEvent.Error(e.userMessage())) }
        }
    }

    fun refresh() = io { _items.value = store.list() }

    fun blank(name: String, typeId: String): ModElement = store.blank(name, ElementTypes.find(typeId) ?: ElementTypes.ITEM)

    /** Validates and writes; returns field errors (empty = saved). Runs on the caller's coroutine (IO). */
    fun save(element: ModElement, creating: Boolean, onResult: (Map<String, ElementError>) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val errors = try {
                if (creating) store.create(element) else store.update(element)
                emptyMap()
            } catch (e: ElementValidationException) {
                e.errors
            } catch (e: Exception) {
                _events.tryEmit(UiEvent.Error(e.userMessage())); return@launch
            }
            if (errors.isEmpty()) _items.value = store.list()
            onResult(errors)
        }
    }

    fun delete(name: String) = io { store.delete(name); _items.value = store.list() }
}
