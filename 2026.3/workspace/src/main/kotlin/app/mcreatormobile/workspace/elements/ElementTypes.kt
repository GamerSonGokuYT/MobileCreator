package app.mcreatormobile.workspace.elements

enum class FieldKind { TEXT, INT, DECIMAL, BOOL, CHOICE }

/**
 * One editable property of a mod element. [labelKey] names a string resource in the app (the UI maps it),
 * so this module stays free of Android and of any fixed language. For [FieldKind.CHOICE] the value must be
 * one of [options] (these are Minecraft/generator identifiers and are shown as-is).
 */
data class FieldSpec(
    val key: String,
    val kind: FieldKind,
    val default: String,
    val labelKey: String,
    val min: Double? = null,
    val max: Double? = null,
    val options: List<String> = emptyList(),
    /** Section of the editor this field is shown in (`grp_<group>` string). */
    val group: String = "general",
    /** Only shown (and validated) when another field has one of these values: `"recipeType=Crafting|Smelting"`. */
    val showIf: String? = null,
    /** Text field edited as several lines. */
    val multiline: Boolean = false,
    /** When set, every non-blank line of the value must match this regular expression. */
    val linePattern: String? = null,
) {
    fun isVisible(values: Map<String, String>): Boolean {
        val c = showIf ?: return true
        return (values[c.substringBefore('=')] ?: "") in c.substringAfter('=').split('|')
    }
}

data class ElementType(val id: String, val labelKey: String, val fields: List<FieldSpec>)

/**
 * Element types the editor knows. Field keys are the property names of the MCreator data model used by the
 * generator templates (e.g. `data.nutritionalValue`), so a stored element can later feed those templates.
 * Types and fields are listed in [ElementCatalog]; further generator element types are added there.
 */
object ElementTypes {
    val ITEM = ElementCatalog.ITEM
    val BLOCK = ElementCatalog.BLOCK
    val all: List<ElementType> = ElementCatalog.all

    fun find(id: String): ElementType? = all.firstOrNull { it.id == id }
}
