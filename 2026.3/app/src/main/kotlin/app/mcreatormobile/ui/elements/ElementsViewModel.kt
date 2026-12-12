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
import app.mcreatormobile.workspace.textures.Raster
import app.mcreatormobile.workspace.sounds.SoundStore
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
    /**
     * Imports several PNG files at once. A file is used when its name (without .png) is the key of a texture some element needs
     * (see the texture slots of each element); armor layers must also have a valid armor size. Everything else is only counted.
     */
    fun importTextures(files: List<Pair<String, Raster>>, onDone: (imported: Int, skipped: Int) -> Unit) = io {
        val slots = _items.value.mapNotNull { it.element }.flatMap { app.mcreatormobile.workspace.textures.TextureSlots.forElement(it) }.associateBy { it.key }
        var imported = 0; var skipped = 0
        for ((name, raster) in files) {
            val slot = slots[name]
            if (slot == null) { skipped++; continue }
            val target = when (slot.labelKey) {
                "tex_armor_layer1" -> app.mcreatormobile.workspace.textures.ArmorLayers.Target.LAYER1
                "tex_armor_layer2" -> app.mcreatormobile.workspace.textures.ArmorLayers.Target.LAYER2
                else -> null
            }
            val toSave = if (target == null) raster else app.mcreatormobile.workspace.textures.ArmorLayers.prepare(raster, target, false).let { if (it.ok) it.raster else null }
            if (toSave == null) { skipped++; continue }
            textures.save(name, toSave); imported++
        }
        _drawn.value = textures.keys().toSet(); _rev.value += 1
        onDone(imported, skipped)
    }

    fun removeTexture(key: String) = io { textures.delete(key); _drawn.value = textures.keys().toSet(); _rev.value += 1 }

    private val _items = MutableStateFlow<List<ElementEntry>>(emptyList())
    val items: StateFlow<List<ElementEntry>> = _items.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    /** Element definitions the workspace's generator provides; null while unknown (no generator or still loading). */
    private val _definitions = MutableStateFlow<Set<String>?>(null)
    val definitions: StateFlow<Set<String>?> = _definitions.asStateFlow()

    private val _vanilla = MutableStateFlow<List<String>>(emptyList())
    /** Every Minecraft item and block name the generator knows, for the recipe item picker. */
    val vanillaItems: StateFlow<List<String>> = _vanilla.asStateFlow()

    private val _generatorId = MutableStateFlow<String?>(null)
    /** The generator this workspace uses; the editor uses it to say when an option is not read by that generator. */
    val generatorId: StateFlow<String?> = _generatorId.asStateFlow()

    init {
        io { _generatorId.value = c.workspaces.load(id).generatorId }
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

    /** Where [name] is used by other elements: "element: field" lines. */
    fun uses(name: String): List<String> = app.mcreatormobile.workspace.elements.ElementTools.findUses(_items.value.mapNotNull { it.element }, name).map { it.element + ": " + it.field }

    /** Renames an element, every reference to it, and its textures. [onResult] gets null on success or the reason. */
    fun renameElement(old: String, new: String, onResult: (String?) -> Unit) = io {
        val all = _items.value.mapNotNull { it.element }
        val (plan, why) = app.mcreatormobile.workspace.elements.ElementTools.planRename(all, old, new) { e -> app.mcreatormobile.workspace.textures.TextureSlots.forElement(e).map { it.key } }
        if (plan == null) { onResult(why); return@io }
        try {
            store.create(plan.renamed)
            plan.updated.forEach { store.update(it) }
            plan.textureMoves.forEach { (from, to) -> textures.load(from)?.let { r -> textures.save(to, r); textures.delete(from) } }
            store.delete(old)
            _items.value = store.list(); _drawn.value = textures.keys().toSet(); _rev.value += 1
            onResult(null)
        } catch (e: Exception) { _items.value = store.list(); onResult(e.message ?: e.toString()) }
    }

    fun duplicateElement(source: String, newName: String, onResult: (String?) -> Unit) = io {
        val (copy, why) = app.mcreatormobile.workspace.elements.ElementTools.duplicate(_items.value.mapNotNull { it.element }, source, newName)
        if (copy == null) { onResult(why); return@io }
        try { store.create(copy); _items.value = store.list(); onResult(null) } catch (e: Exception) { onResult(e.message ?: e.toString()) }
    }

    fun delete(name: String) = io { store.delete(name); _items.value = store.list() }
}
