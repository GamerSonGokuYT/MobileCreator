package app.mcreatormobile.workspace.gui

/**
 * The visual GUI designer works on the same text the `components` field stores (one component per line, fields separated by `|`,
 * then optional `key=value` settings), so the designer and the text field always agree. This file holds the layout logic;
 * the Compose screen only draws it.
 */
data class GuiItem(val kind: String, val fields: List<String>, val options: List<String> = emptyList()) {
    /** Index of the x field inside [fields] (the kind itself is not part of [fields]). */
    val xAt: Int get() = GuiLayout.xIndex(kind)
    val yAt: Int get() = xAt + 1
    val x: Int get() = fields.getOrNull(xAt)?.trim()?.toIntOrNull() ?: 0
    val y: Int get() = fields.getOrNull(yAt)?.trim()?.toIntOrNull() ?: 0
    /** Width and height in GUI pixels, as the designer draws them. */
    val width: Int get() = GuiLayout.sized(kind)?.let { fields.getOrNull(it)?.trim()?.toIntOrNull() } ?: when (kind) {
        "label" -> (fields.getOrNull(0).orEmpty().length * 6).coerceAtLeast(6)
        "checkbox" -> 20
        "inputslot", "outputslot" -> 18
        else -> 16
    }
    val height: Int get() = GuiLayout.sized(kind)?.let { fields.getOrNull(it + 1)?.trim()?.toIntOrNull() } ?: when (kind) {
        "label" -> 9
        "checkbox" -> 20
        "inputslot", "outputslot" -> 18
        else -> 16
    }
    /** The first free-text field (text, hint, prefix or texture name); null for slots. */
    val title: String? get() = if (kind == "inputslot" || kind == "outputslot") null else fields.getOrNull(0)
    fun moved(nx: Int, ny: Int) = copy(fields = fields.toMutableList().also {
        while (it.size <= yAt) it += ""
        it[xAt] = nx.toString(); it[yAt] = ny.toString()
    })
    fun withTitle(t: String) = if (title == null || t.contains('|') || t.contains('\n')) this else copy(fields = fields.toMutableList().also { it[0] = t })
    fun toLine(): String = (listOf(kind) + fields + options).joinToString(" | ")
}

object GuiLayout {
    val KINDS = listOf("label", "button", "textfield", "checkbox", "slider", "image", "tooltip", "inputslot", "outputslot")

    /** x index inside the fields after the kind: slider `prefix | suffix | x`, slots `x | y`, the rest `text | x | y`. */
    fun xIndex(kind: String) = when (kind) { "slider" -> 2; "inputslot", "outputslot" -> 0; else -> 1 }
    /** index of the width field inside the fields, or null when the kind has no size */
    fun sized(kind: String): Int? = when (kind) { "slider" -> 4; "image", "tooltip", "textfield", "button" -> 3; else -> null }

    fun parse(text: String): List<GuiItem> = text.lines().map { it.trim() }.filter { it.isNotEmpty() }.mapNotNull { line ->
        val parts = line.split('|').map { it.trim() }
        val kind = parts[0].lowercase()
        if (kind !in KINDS) return@mapNotNull null
        val rest = parts.drop(1)
        val optionStart = rest.indexOfFirst { Regex("^[a-zA-Z]+=").containsMatchIn(it) && !it.contains(' ') }.let { if (it < 0) rest.size else it }
        GuiItem(kind, rest.take(optionStart), rest.drop(optionStart))
    }

    fun toText(items: List<GuiItem>): String = items.joinToString("\n") { it.toLine() }

    fun newItem(kind: String, x: Int, y: Int): GuiItem = when (kind) {
        "label" -> GuiItem(kind, listOf("Text", "$x", "$y", "#404040", "false"))
        "tooltip" -> GuiItem(kind, listOf("Tip", "$x", "$y", "40", "12"))
        "textfield" -> GuiItem(kind, listOf("Hint", "$x", "$y", "80", "18"))
        "button" -> GuiItem(kind, listOf("Button", "$x", "$y", "60", "20"))
        "checkbox" -> GuiItem(kind, listOf("Check", "$x", "$y"))
        "slider" -> GuiItem(kind, listOf("Value: ", "", "$x", "$y", "80", "20", "0", "10", "5", "1"))
        "image" -> GuiItem(kind, listOf("gui_image", "$x", "$y", "16", "16"))
        "inputslot", "outputslot" -> GuiItem(kind, listOf("$x", "$y"))
        else -> throw IllegalArgumentException("unknown component kind $kind")
    }

    /** Index of the topmost component under the point (later lines are drawn on top), or -1. */
    fun hit(items: List<GuiItem>, px: Int, py: Int): Int =
        items.indices.lastOrNull { val i = items[it]; px >= i.x && px < i.x + i.width && py >= i.y && py < i.y + i.height } ?: -1

    /** Keeps a moved component inside the window. */
    fun clamp(item: GuiItem, nx: Int, ny: Int, winW: Int, winH: Int): GuiItem =
        item.moved(nx.coerceIn(0, (winW - item.width).coerceAtLeast(0)), ny.coerceIn(0, (winH - item.height).coerceAtLeast(0)))
}
