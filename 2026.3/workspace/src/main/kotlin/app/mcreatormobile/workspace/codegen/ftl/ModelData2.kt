package app.mcreatormobile.workspace.codegen.ftl

import app.mcreatormobile.workspace.elements.ModElement

/** `function` element: the text of an `.mcfunction` file. */
class MFunction(el: ModElement, ref: ModElementRef, modId: String) : ElementData(el, ref, modId) {
    val code: String = s("code")
}

/** One loot entry typed as `item [weight [minCount [maxCount]]]`. */
class MLootEntry(line: String, mappings: Mappings, own: Set<String>, pool: MLootPool) {
    private val t = line.trim().split(Regex("\\s+"))
    val item = MRecipeItem(t[0], mappings, own)
    val type: String = "item" // MCreator loot tables take items only; tags are rejected when typing the entry
    val weight = t.getOrNull(1)?.toIntOrNull() ?: 1
    val minCount = t.getOrNull(2)?.toIntOrNull() ?: 1
    val maxCount = t.getOrNull(3)?.toIntOrNull() ?: minCount
    val silkTouchMode = pool.silkTouchMode
    val explosionDecay = pool.explosionDecay
    val affectedByFortune = pool.affectedByFortune
    val minEnchantmentLevel = 0
    val maxEnchantmentLevel = 0
}

class MLootPool(private val el: ModElement, mappings: Mappings, own: Set<String>) {
    val minrolls = el.values["minrolls"]?.toIntOrNull() ?: 1
    val maxrolls = el.values["maxrolls"]?.toIntOrNull() ?: minrolls
    val minbonusrolls = el.values["minbonusrolls"]?.toIntOrNull() ?: 0
    val maxbonusrolls = el.values["maxbonusrolls"]?.toIntOrNull() ?: minbonusrolls
    val hasbonusrolls = minbonusrolls > 0 || maxbonusrolls > 0
    val silkTouchMode = when (el.values["silkTouch"]) { "requires" -> 1; "forbids" -> 2; else -> 0 }
    val explosionDecay = el.values["explosionDecay"] == "true"
    val affectedByFortune = el.values["affectedByFortune"] == "true"
    val entries: List<MLootEntry> = (el.values["entries"] ?: "").lines().filter { it.isNotBlank() }.map { MLootEntry(it, mappings, own, this) }
}

/** `loottable` element with one pool. */
class MLootTable(el: ModElement, mappings: Mappings, ref: ModElementRef, modId: String, own: Set<String>) : ElementData(el, ref, modId) {
    val type: String = s("lootType", "Block")
    val pools: List<MLootPool> = listOf(MLootPool(el, mappings, own))
    /** MCreator 2026.3 loot modifier: id of the vanilla/mod loot table this table changes (empty = a normal loot table). */
    val lootTableToModify: String = s("lootTableToModify").trim()
    fun hasLootModifier() = lootTableToModify.isNotEmpty()
    fun getResourceLocation() = ""
}

/** One effect typed as `EFFECT duration amplifier`, e.g. `SPEED 3600 1`. */
class MPotionEffect(line: String, mappings: Mappings) {
    private val t = line.trim().split(Regex("\\s+"))
    val effect: String = MappedValue(t[0].uppercase(), "effects", mappings, strict = true).getMappedValue(0)
    private val duration = t.getOrNull(1)?.toIntOrNull() ?: 3600
    fun getDuration() = duration
    val amplifier = t.getOrNull(2)?.toIntOrNull() ?: 0
    val ambient = false
    val showParticles = true
}

/** `potion` element. */
class MPotion(el: ModElement, mappings: Mappings, ref: ModElementRef, modId: String) : ElementData(el, ref, modId) {
    val effects: List<MPotionEffect> = s("effects").lines().filter { it.isNotBlank() }.map { MPotionEffect(it, mappings) }
    val potionName: String = s("potionName").ifBlank { el.name }
    val splashName: String = s("splashName").ifBlank { "Splash $potionName" }
    val lingeringName: String = s("lingeringName").ifBlank { "Lingering $potionName" }
    val arrowName: String = s("arrowName").ifBlank { "Arrow of $potionName" }
}

/** `itemextension` element: fuel value and/or compost chance for any item. */
class MItemExtension(el: ModElement, mappings: Mappings, ref: ModElementRef, modId: String, own: Set<String>) : ElementData(el, ref, modId) {
    val item = MRecipeItem(s("item"), mappings, own)
    val compostLayerChance = d("compostLayerChance", 0.0)
    val enableFuel = b("enableFuel")
    private val fixedPower = i("fuelPower", 1600)
    /** 2026.3: the fuel burn time and the success condition may come from procedures that get the `itemstack`. */
    private val powerProc: Procedure = procedureReturning("fuelPowerProcedure", el.name, "number", "itemstack")
    private val conditionProc: Procedure = procedureReturning("fuelSuccessConditionProcedure", el.name, "logic", "itemstack")
    val fuelPower: Procedure = if (powerProc.getName() != null) powerProc else FixedProcedure(fixedPower)
    val fuelSuccessCondition: Procedure = if (conditionProc.getName() != null) conditionProc else FixedProcedure(true)
    fun hasFuelProcedure() = fuelPower.getName() != null || fuelSuccessCondition.getName() != null
    /** Dispenser behaviours are not editable in this app. */
    val hasDispenseBehavior = false
}

/** `tab` (creative mode tab) element. */
class MTab(el: ModElement, mappings: Mappings, ref: ModElementRef, modId: String, own: Set<String>) : ElementData(el, ref, modId) {
    override fun getName(): String = s("name").ifBlank { el.name }
    val icon = MRecipeItem(s("icon"), mappings, own)
    val showSearch = b("showSearch")
    /** 2026.3 creative tab option: the tab title is always shown here. */
    val hideTitle = b("hideTitle")
}

/** `keybind` element. The procedures run on both sides, so they only get the values a player has. */
class MKeyBind(el: ModElement, ref: ModElementRef, modId: String) : ElementData(el, ref, modId) {
    val keyBindingName: String = s("keyBindingName").ifBlank { el.name }
    val triggerKey: KeyRef = KeyRef(s("triggerKey", "G"))
    val keyBindingCategoryKey: String = s("keyBindingCategoryKey", "misc")
    val onKeyPressed = procedure("onKeyPressed", el.name, "x", "y", "z", "world", "entity")
    val onKeyReleased = procedure("onKeyReleased", el.name, "x", "y", "z", "world", "entity")
}

/** `command` element: `/name` running one procedure. */
class MCommand(el: ModElement, ref: ModElementRef, modId: String) : ElementData(el, ref, modId) {
    val commandName: String = s("commandName").ifBlank { el.name }
    val type: String = s("commandType", "SERVERSIDE")
    val permissionLevel: String = s("permissionLevel", "No requirement")
    val onCommand = procedure("onCommand", el.name, "x", "y", "z", "world", "entity", "direction")
}

/** `achievement` (advancement) element with one preset trigger. */
class MAchievement(el: ModElement, private val mappings: Mappings, ref: ModElementRef, modId: String, private val own: Set<String>) : ElementData(el, ref, modId) {
    val achievementName: String = s("achievementName").ifBlank { el.name }
    val achievementDescription: String = s("achievementDescription")
    val achievementIcon = MRecipeItem(s("achievementIcon", "minecraft:stone"), mappings, own)
    val achievementType: String = s("achievementType", "task")
    val showPopup = b("showPopup", true)
    val announceToChat = b("announceToChat", true)
    val hideIfNotCompleted = b("hideIfNotCompleted")
    val disableDisplay = b("disableDisplay")
    val background: String = "Default"
    val parent = Text(s("parent", "none").ifBlank { "none" })
    val rewardXP = i("rewardXP", 0)
    val rewardFunction: String = s("rewardFunction")
    val rewardLoot: List<String> = s("rewardLoot").split(',').map { it.trim() }.filter { it.isNotEmpty() }
    val rewardRecipes: List<String> = s("rewardRecipes").split(',').map { it.trim() }.filter { it.isNotEmpty() }
    fun hasRewards() = rewardXP > 0 || rewardFunction.isNotBlank() || rewardLoot.isNotEmpty() || rewardRecipes.isNotEmpty()

    /** Registry id of the trigger item (`minecraft:diamond`, `modid:ruby`). */
    private fun itemId(): String {
        val r = MRecipeItem(s("triggerItem"), mappings, own)
        require(!r.isEmpty()) { "choose the item for this trigger" }
        val u = r.getUnmappedValue()
        return when {
            u.startsWith("CUSTOM:") -> "$modId:" + u.removePrefix("CUSTOM:").substringBefore('.')
            u.startsWith("TAG:") -> error("tags are not supported for this trigger")
            else -> r.getMappedValue(1).let { if (':' in it) it else "minecraft:" + it.lowercase() }
        }
    }

    /** The `"criteria"` entries MCreator builds from its trigger blocks. */
    fun triggerCode(): String = when (s("trigger", "impossible")) {
        "tick" -> "\"trigger_0\": { \"trigger\": \"minecraft:tick\" },"
        "inventory_changed" -> "\"trigger_0\": { \"trigger\": \"minecraft:inventory_changed\", \"conditions\": { \"items\": [ { \"items\": [\"${itemId()}\"] } ] } },"
        "consume_item" -> "\"trigger_0\": { \"trigger\": \"minecraft:consume_item\", \"conditions\": { \"item\": { \"items\": [\"${itemId()}\"] } } },"
        else -> "\"trigger_0\": { \"trigger\": \"minecraft:impossible\" },"
    }
}

/** A string the templates can call `.toString()` on, as they do on MCreator's reference objects. */
class Text(private val v: String) { override fun toString() = v }

/** A key bind's trigger key as 2026.3 templates read it: prints as the GLFW constant, `getUnmappedValue()` is the plain name (`G`, `MOUSE_BUTTON_1`). */
class KeyRef(private val raw: String) {
    fun getUnmappedValue() = raw
    override fun toString() = if (raw.startsWith("MOUSE")) "GLFW.GLFW_$raw" else "GLFW.GLFW_KEY_$raw"
}
