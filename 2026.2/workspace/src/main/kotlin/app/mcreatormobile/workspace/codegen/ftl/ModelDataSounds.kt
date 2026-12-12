package app.mcreatormobile.workspace.codegen.ftl

/** One sound event of the mod, as `sounds.json` and the sounds registry class print it. */
class MSoundEvent(private val name: String, private val subtitle: String, private val category: String, private val files: List<String>) {
    fun getName() = name
    fun getJavaName() = name.uppercase().replace('.', '_')
    fun getSubtitle() = subtitle
    fun getCategory() = category
    fun getFiles() = files
    override fun toString() = name
}

/** `sound` element: validated here, written natively (like the visual loot tables) because MCreator keeps sounds in the workspace, not as mod elements. */
object SoundSpec {
    val CATEGORIES = listOf("master", "music", "record", "weather", "block", "hostile", "neutral", "player", "ambient", "voice", "ui")
    private val NAME = Regex("[a-z][a-z0-9_]*(\\.[a-z0-9_]+)*")
    private val FILE = Regex("[a-z][a-z0-9_]{0,95}")

    /** Returns the event, or a reason it cannot be generated. */
    fun parse(elementName: String, values: Map<String, String>, hasFile: (String) -> Boolean): Pair<MSoundEvent?, String?> {
        val name = values["soundName"].orEmpty().trim().ifEmpty { elementName }
        if (!NAME.matches(name)) return null to "sound name '$name' may only use a-z, 0-9, _ and dots"
        val cat = values["soundCategory"].orEmpty().ifEmpty { "neutral" }
        if (cat !in CATEGORIES) return null to "unknown sound category '$cat'"
        val files = values["soundFiles"].orEmpty().lines().map { it.trim().removeSuffix(".ogg") }.filter { it.isNotEmpty() }
        if (files.isEmpty()) return null to "no sound file listed"
        files.firstOrNull { !FILE.matches(it) }?.let { return null to "sound file name '$it' is not valid (a-z, 0-9, _)" }
        files.firstOrNull { !hasFile(it) }?.let { return null to "sound file '$it.ogg' has not been imported" }
        return MSoundEvent(name, values["subtitle"].orEmpty().trim(), cat, files.distinct()) to null
    }
}
