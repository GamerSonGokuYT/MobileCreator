package app.mcreatormobile.workspace.elements

/**
 * Vanilla Minecraft material values used to pre-fill tool and armor stats when a tier is picked.
 * They are suggestions the user may edit afterwards; picking CUSTOM leaves every value untouched.
 */
object TierPresets {
    private data class ToolTier(val uses: Int, val speed: Double, val enchant: Int, val attackBonus: Double)

    private val tools = mapOf(
        "WOOD" to ToolTier(59, 2.0, 15, 0.0),
        "STONE" to ToolTier(131, 4.0, 5, 1.0),
        "IRON" to ToolTier(250, 6.0, 14, 2.0),
        "GOLD" to ToolTier(32, 12.0, 22, 0.0),
        "DIAMOND" to ToolTier(1561, 8.0, 10, 3.0),
        "NETHERITE" to ToolTier(2031, 9.0, 15, 4.0),
    )

    /** Base damage (before tier bonus) and attack speed per tool type, as in vanilla. */
    private val toolBase = mapOf(
        "Sword" to (3.0 to 1.6), "Axe" to (6.0 to 1.0), "Pickaxe" to (1.0 to 1.2),
        "Spade" to (1.5 to 1.0), "Hoe" to (0.0 to 1.0),
    )

    private data class ArmorTier(
        val helmet: Int, val body: Int, val legs: Int, val boots: Int,
        val multiplier: Int, val enchant: Int, val toughness: Double, val knockback: Double,
    )

    private val armor = mapOf(
        "LEATHER" to ArmorTier(1, 3, 2, 1, 5, 15, 0.0, 0.0),
        "CHAINMAIL" to ArmorTier(2, 5, 4, 1, 15, 12, 0.0, 0.0),
        "IRON" to ArmorTier(2, 6, 5, 2, 15, 9, 0.0, 0.0),
        "GOLD" to ArmorTier(2, 5, 3, 1, 7, 25, 0.0, 0.0),
        "DIAMOND" to ArmorTier(3, 8, 6, 3, 33, 10, 2.0, 0.0),
        "NETHERITE" to ArmorTier(3, 8, 6, 3, 37, 15, 3.0, 0.1),
    )

    /** Values to write into a tool element for [tier]; empty for CUSTOM/unknown tiers. */
    fun tool(tier: String, toolType: String): Map<String, String> {
        val t = tools[tier] ?: return emptyMap()
        val out = linkedMapOf(
            "usageCount" to t.uses.toString(),
            "efficiency" to t.speed.toString(),
            "enchantability" to t.enchant.toString(),
        )
        toolBase[toolType]?.let { (dmg, spd) ->
            out["damageVsEntity"] = (dmg + t.attackBonus).toString()
            out["attackSpeed"] = spd.toString()
        }
        return out
    }

    /** Values to write into an armor element for [tier]; empty for CUSTOM/unknown tiers. */
    fun armor(tier: String): Map<String, String> {
        val a = armor[tier] ?: return emptyMap()
        return linkedMapOf(
            "damageValueHelmet" to a.helmet.toString(),
            "damageValueBody" to a.body.toString(),
            "damageValueLeggings" to a.legs.toString(),
            "damageValueBoots" to a.boots.toString(),
            "maxDamage" to a.multiplier.toString(),
            "enchantability" to a.enchant.toString(),
            "toughness" to a.toughness.toString(),
            "knockbackResistance" to a.knockback.toString(),
        )
    }

    /** Preset for any element type whose tier or tool type just changed. */
    fun forElement(typeId: String, values: Map<String, String>): Map<String, String> {
        val tier = values["tier"] ?: return emptyMap()
        return when (typeId) {
            "tool" -> tool(tier, values["toolType"] ?: "")
            "armor" -> armor(tier)
            else -> emptyMap()
        }
    }
}
