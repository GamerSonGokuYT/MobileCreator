package app.mcreatormobile.workspace.codegen.ftl

import app.mcreatormobile.workspace.codegen.GenContext
import app.mcreatormobile.workspace.codegen.UnsupportedFeatureException

/** `settings` in templates (MCreator's workspace settings). */
class Settings(private val c: GenContext) {
    fun getModID() = c.modId
    fun getModName() = c.modName
    fun getVersion() = c.version
    fun getCleanVersion() = c.version.replace(Regex("[^0-9A-Za-z.+_-]"), "")
    fun getVersionRange(modId: String) = "[0,)"
    fun getDescription() = c.description
    fun getAuthor() = c.author
    fun getLicense() = c.license
    fun getCredits() = ""
    fun getWebsiteURL() = ""
    fun getUpdateURL() = ""
    fun getModPicture() = ""
    fun getModIcon() = ""
    fun getPackageName() = c.packageName
    fun getJavaModName() = javaModName(c.modId)
    fun getDescriptionOrDefault() = c.description
    fun isServerSideOnly() = false
    fun isDisableForgeVersionCheck() = false
    fun getRequiredMods(): List<String> = emptyList()
    fun getDependencies(): List<String> = emptyList()
    fun getDependants(): List<String> = emptyList()
    fun getMCreatorDependencies(): List<String> = emptyList()
    fun isRequiredModsClientSideOnly() = false
}

fun javaModName(modId: String): String {
    val base = modId.split('_').filter { it.isNotEmpty() }.joinToString("") { it.replaceFirstChar(Char::uppercaseChar) }
    return if (base.endsWith("Mod")) base else base + "Mod"
}

/** `generator` in templates. */
class GeneratorFacade(private val c: GenContext, private val mappings: Mappings, private val workspace: Any, private val flavor: String = "NEOFORGE", private val ownBlocks: Set<String> = emptySet()) {
    /** True for a block (vanilla mapped form or one of this mod's blocks), false for an item. */
    fun isBlock(o: Any?): Boolean = isBlockName((o as? MappedValue)?.getMappedValue() ?: (o as? MRecipeItem)?.getMappedValue() ?: o.toString())
    private fun isBlockName(name: String): Boolean = name.removePrefix("CUSTOM:").substringBefore('.') in ownBlocks && name.startsWith("CUSTOM:") || name in mappings.vanillaBlockForms
    fun getGeneratorFlavor(): String = flavor
    fun getWorkspace() = workspace
    fun getGeneratorBuildFileVersion() = c.loaderVersion
    fun getGeneratorMinecraftVersion() = c.minecraftVersion
    fun map(value: String, table: String): String = if (table == "blockstateproperties" && value.startsWith("CUSTOM:")) value.removePrefix("CUSTOM:").uppercase() else mappings.map(value, table)
    fun map(value: MappedValue, table: String): String = mappings.map(value.getUnmappedValue(), table)
    fun map(value: MStep, table: String): String = mappings.map(value.key, table)
    fun map(value: String, table: String, index: Int): String {
        // custom block properties (CUSTOM:name) are not in the mapping table: 0 = constant name, 1 = JSON name, 2 = enum class of an enum property
        if (table == "blockstateproperties" && value.startsWith("CUSTOM:")) {
            val n = value.removePrefix("CUSTOM:")
            return when (index) { 0 -> n.uppercase(); 2 -> n.split('_').joinToString("") { it.replaceFirstChar(Char::uppercaseChar) } + "Property"; else -> n }
        }
        return mappings.map(value, table, index)
    }
    /** `CUSTOM:ruby_block` or `CUSTOM:ruby_block.png` -> `ruby_block`. */
    fun getElementPlainName(full: Any?): String = textOf(full).removePrefix("CUSTOM:").substringBefore('.')
    fun getElementPackage(): String = c.packageName
    /** `CUSTOM:ruby_block` or `CUSTOM:ruby_block.png` -> `ruby_block` (the registry name of a mod element). */
    /** `modid:name` of one of this mod's elements (as written in the editor, snake case). */
    fun getResourceLocationForModElement(name: Any?): String = c.modId + ":" + textOf(name).removePrefix("CUSTOM:")
    fun getRegistryNameFromFullName(full: Any?): String = textOf(full).let { it.substringAfter(':').substringBefore('.') }
    private fun textOf(o: Any?): String = (o as? MappedValue)?.getMappedValue() ?: (o as? MRecipeItem)?.getUnmappedValue() ?: o.toString()
    fun hasMapping(table: String) = mappings.has(table)
    /** Orders [list] by the position of each entry in the mapping table, as MCreator does for default biome features. */
    fun sortByMappings(list: Any?, table: String): List<Any?> {
        val order = mappings.keys(table)
        return (list as? List<*>).orEmpty().sortedBy { order.indexOf(it.toString()).let { i -> if (i < 0) Int.MAX_VALUE else i } }
    }
}

/** `thelper` in templates: small helpers MCreator's JSON templates call. */
object TemplateHelper {
    fun removeDuplicates(list: Any?): List<Any?> = (list as? List<*>).orEmpty().distinct()
    fun colorToHexString(c: Any?): String = c?.toString().orEmpty().let { if (it.startsWith("#")) it.lowercase() else "#" + it.lowercase() }
    /** A value as JSON text (maps, lists, strings, numbers, booleans), as MCreator's `thelper.obj2str` prints it with Gson. */
    fun obj2str(o: Any?): String = when (o) {
        null -> "null"
        is Map<*, *> -> o.entries.joinToString(",", "{", "}") { "${kotlinx.serialization.json.JsonPrimitive(it.key.toString()).toString()}:${obj2str(it.value)}" }
        is Iterable<*> -> o.joinToString(",", "[", "]") { obj2str(it) }
        is Number -> if (o is Double && o == Math.floor(o) && !o.isInfinite() && Math.abs(o) < 1e15) o.toLong().toString() else o.toString()
        is Boolean -> o.toString()
        else -> kotlinx.serialization.json.JsonPrimitive(o.toString()).toString()
    }
    /** A stable positive number from a name (the salt of a structure set). */
    fun randompositiveint(seed: Any?): Int = java.util.Random(seed.toString().hashCode().toLong()).nextInt(Int.MAX_VALUE)
    fun randomlong(seed: Any?): Long = java.util.Random(seed.toString().hashCode().toLong()).nextLong()
    fun hexToDec(hex: Any?): Int = hex.toString().toLong(16).toInt()
    fun clamp(v: Number, lo: Number, hi: Number): Int = v.toInt().coerceIn(lo.toInt(), hi.toInt())
    fun formatColor(r: Number, g: Number, b: Number, a: Number): String =
        if (a.toInt() == 255) "#%02x%02x%02x".format(r.toInt(), g.toInt(), b.toInt()) else "#%02x%02x%02x%02x".format(a.toInt(), r.toInt(), g.toInt(), b.toInt())
}

object StringUtils {
    fun camelToSnake(s: String) = s.replace(Regex("([a-z0-9])([A-Z])"), "$1_$2").lowercase()
    fun lowercaseFirstLetter(s: String) = s.replaceFirstChar(Char::lowercaseChar)
    fun snakeToCamel(s: String) = s.split('_').filter { it.isNotEmpty() }.joinToString("") { it.replaceFirstChar(Char::uppercaseChar) }
    /** Escapes backslash, quote and line breaks so the text can sit inside a quoted TOML/JSON string. */
    fun escapeStringWithNewlines(s: String?): String = (s ?: "").replace("\\", "\\\\").replace("\"", "\\\"").replace("\r\n", "\n").replace("\r", "\n").replace("\n", "\\n")
    fun uppercaseFirstLetter(s: String) = s.replaceFirstChar(Char::uppercaseChar)
    fun machineToReadableName(s: String) = s.split('_').filter { it.isNotEmpty() }.joinToString(" ") { it.replaceFirstChar(Char::uppercaseChar) }
}

object JavaConventions {
    fun escapeStringForJava(s: String): String = buildString {
        for (ch in s) when (ch) {
            '\\' -> append("\\\\"); '"' -> append("\\\""); '\n' -> append("\\n"); '\r' -> append("\\r"); '\t' -> append("\\t")
            else -> append(ch)
        }
    }
}

/** MCreator copies decompiled Minecraft source into some templates; that needs the Minecraft sources, which this app does not have. */
/**
 * `mcc`: the generators copy methods out of Minecraft's own source. This device has no copy of that source, so copying
 * stays unavailable, with one exception: the item-moving method of container menus, which this app provides as its own
 * code with the same behaviour (see [moveItemStackTo]).
 */
class McCodeCopier(private val minecraftVersion: String = "26.2") {
    fun getCodeFor(cls: Any?, from: Any?, to: Any?): String =
        throw UnsupportedFeatureException("Needs a copy of Minecraft's source code (MinecraftCodeCopier), which is not available on this device")

    fun getMethod(cls: Any?, name: Any?, vararg params: Any?): String =
        if (cls.toString() == "net.minecraft.world.inventory.AbstractContainerMenu" && name.toString() == "moveItemStackTo") moveItemStackTo()
        else throw UnsupportedFeatureException("Needs a copy of Minecraft's source code ($cls.$name), which is not available on this device")

    /** Shift-click item moving: fill matching stacks first, then the first slot that accepts the item; written to hand changes back to the slot. */
    private fun moveItemStackTo(): String {
        val same = if (minecraftVersion.startsWith("1.20.1")) "ItemStack.isSameItemSameTags" else "ItemStack.isSameItemSameComponents"
        return """protected boolean moveItemStackTo(ItemStack stack, int startIndex, int endIndex, boolean reverseDirection) {
	boolean moved = false;
	if (stack.isStackable()) {
		for (int i = reverseDirection ? endIndex - 1 : startIndex; !stack.isEmpty() && (reverseDirection ? i >= startIndex : i < endIndex); i += reverseDirection ? -1 : 1) {
			Slot slot = this.slots.get(i);
			ItemStack inSlot = slot.getItem();
			if (inSlot.isEmpty() || !slot.mayPlace(stack) || !$same(stack, inSlot))
				continue;
			int limit = Math.min(slot.getMaxStackSize(inSlot), inSlot.getMaxStackSize());
			int room = limit - inSlot.getCount();
			if (room <= 0)
				continue;
			int amount = Math.min(room, stack.getCount());
			inSlot.grow(amount);
			stack.shrink(amount);
			slot.set(inSlot);
			moved = true;
		}
	}
	if (!stack.isEmpty()) {
		for (int i = reverseDirection ? endIndex - 1 : startIndex; reverseDirection ? i >= startIndex : i < endIndex; i += reverseDirection ? -1 : 1) {
			Slot slot = this.slots.get(i);
			if (!slot.getItem().isEmpty() || !slot.mayPlace(stack))
				continue;
			int amount = Math.min(stack.getCount(), slot.getMaxStackSize(stack));
			slot.set(stack.split(amount));
			moved = true;
			break;
		}
	}
	return moved;
}"""
    }
}


/** `opt` in templates: how MCreator's procedure templates turn a value expression into an int or a float. */
object Opt {
    private const val INT_MARK = "/*@int*/"
    private val ATOM = Regex("[\\w.]+")
    fun removeParentheses(s: Any?): String {
        val t = s.toString().trim()
        if (!t.startsWith("(") || !t.endsWith(")")) return t
        var depth = 0
        for ((i, c) in t.withIndex()) { if (c == '(') depth++ else if (c == ')') { depth--; if (depth == 0 && i < t.length - 1) return t } }
        return t.substring(1, t.length - 1)
    }
    fun toInt(s: Any?): String {
        val t = s.toString().trim()
        if (t.startsWith(INT_MARK)) return t.removePrefix(INT_MARK)
        if (Regex("-?\\d+(\\.0+)?").matches(t)) return t.substringBefore('.')
        val inner = removeParentheses(t)
        return if (ATOM.matches(inner) && !inner.startsWith("(")) "(int) $inner" else "(int) ($inner)"
    }
    fun toFloat(s: Any?): String {
        val t = s.toString().trim()
        if (t.startsWith(INT_MARK)) return t.removePrefix(INT_MARK) + "f"
        if (Regex("-?\\d+(\\.\\d+)?").matches(t)) return t + "f"
        val inner = removeParentheses(t)
        return if (ATOM.matches(inner)) "(float) $inner" else "(float) ($inner)"
    }
    fun isPresent(s: Any?): Boolean = s != null && s.toString().isNotEmpty()
    fun get(s: Any?): String = s.toString()
}
