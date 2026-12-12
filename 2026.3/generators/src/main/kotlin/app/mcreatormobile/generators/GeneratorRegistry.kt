package app.mcreatormobile.generators

import app.mcreatormobile.generators.neoforge_1_21_1.NeoForge1211
import app.mcreatormobile.generators.neoforge_26_3.NeoForge263

/**
 * Holds all known generators: the built-in ones plus those contributed by enabled plugins.
 * Plugin generators can be swapped at runtime with [setPluginGenerators]; built-ins always stay.
 */
class GeneratorRegistry(private val builtIns: List<GeneratorDescriptor>) {
    @Volatile
    private var current: Map<String, GeneratorDescriptor> = index(builtIns)

    init {
        require(builtIns.map { it.id }.toSet().size == builtIns.size) { "Duplicate generator ids" }
    }

    val all: List<GeneratorDescriptor> get() = current.values.toList()

    /** Replaces the plugin-provided generators. A plugin generator never overrides a built-in id. */
    fun setPluginGenerators(fromPlugins: List<GeneratorDescriptor>) {
        val builtInIds = builtIns.map { it.id }.toSet()
        current = index(builtIns + fromPlugins.filter { it.id !in builtInIds })
    }

    /** [id] itself when a generator with that id is offered, otherwise the replacement of a removed generator. */
    fun resolveId(id: String): String = if (current.containsKey(id)) id else (LEGACY_ALIASES[id] ?: id)

    fun find(id: String): GeneratorDescriptor? = current[resolveId(id)]

    fun require(id: String): GeneratorDescriptor =
        current[resolveId(id)] ?: throw NoSuchElementException("Unknown generator: $id")

    private fun index(list: List<GeneratorDescriptor>) = LinkedHashMap<String, GeneratorDescriptor>().apply {
        list.forEach { put(it.id, it) }
    }

    companion object {
        /** Generators that were listed earlier and no longer are; workspaces that used them move to the replacement. */
        val LEGACY_ALIASES = mapOf("neoforge-1.21.8" to "neoforge-1.21.1", "neoforge-26.1.2" to "neoforge-26.3")

        fun builtIn() = GeneratorRegistry(listOf(NeoForge263, NeoForge1211))
    }
}
