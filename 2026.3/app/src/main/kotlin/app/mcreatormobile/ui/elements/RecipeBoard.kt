package app.mcreatormobile.ui.elements

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.mcreatormobile.R

/** The fields the board draws itself; the plain text fields for them are not shown. */
val RECIPE_BOARD_KEYS: Set<String> = (0..8).map { "slot$it" }.toSet() +
    setOf("recipeReturnStack", "smeltingInputStack", "smeltingReturnStack", "smithingTemplate", "smithingBase", "smithingAddition")

private val COMMON = listOf(
    "stick", "stone", "cobblestone", "oak_planks", "oak_log", "iron_ingot", "gold_ingot", "copper_ingot", "diamond", "emerald",
    "netherite_ingot", "redstone", "coal", "charcoal", "string", "leather", "paper", "glass", "sand", "gravel", "clay_ball", "brick",
    "wheat", "sugar", "egg", "milk_bucket", "water_bucket", "lapis_lazuli", "quartz", "slime_ball", "ender_pearl", "blaze_rod",
    "bone", "flint", "feather", "gunpowder", "obsidian", "white_wool", "iron_ore", "raw_iron", "netherite_upgrade_smithing_template",
    "netherite_scrap", "diamond_sword", "iron_sword", "iron_pickaxe",
)

/** Short name shown inside a slot. */
fun recipeSlotName(v: String): String = when {
    v.isBlank() -> ""
    v.startsWith("CUSTOM:") -> v.removePrefix("CUSTOM:")
    v.startsWith("TAG:") -> "#" + v.removePrefix("TAG:").substringAfter(':')
    v.startsWith("Items.") || v.startsWith("Blocks.") -> v.substringAfter('.').lowercase()
    else -> v.substringAfter(':')
}

/** What the person typed, as the value the generator understands (`#tag` -> `TAG:tag`, bare names -> `minecraft:`). */
fun recipeSlotValue(typed: String): String {
    val t = typed.trim()
    return when {
        t.isEmpty() -> ""
        t.startsWith("#") -> "TAG:" + t.drop(1)
        t.startsWith("CUSTOM:") || t.startsWith("TAG:") || t.startsWith("Items.") || t.startsWith("Blocks.") || ':' in t -> t
        else -> "minecraft:" + t.lowercase().replace(' ', '_')
    }
}

@Composable
private fun SlotBox(value: String, size: Int = 60, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(2.dp, if (value.isBlank()) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary),
        modifier = Modifier.size(size.dp).clickable(onClick = onClick),
    ) {
        Box(Modifier.padding(3.dp), contentAlignment = Alignment.Center) {
            Text(
                recipeSlotName(value).ifBlank { "+" }, fontSize = 10.sp, lineHeight = 11.sp, maxLines = 3, overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center, color = if (value.isBlank()) Color.Gray else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun Labeled(label: Int, content: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        content()
        Text(stringResource(label), fontSize = 10.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 2.dp))
    }
}

/**
 * The recipe as it looks in the game: a 3x3 grid and a result box for crafting, one input and a result for cooking and
 * stone cutting, three inputs and a result for smithing. Tapping a box opens the item picker.
 */
@Composable
fun RecipeBoard(values: Map<String, String>, ownItems: List<String>, vanilla: List<String>, onSet: (String, String) -> Unit) {
    var picking by remember { mutableStateOf<String?>(null) }
    fun v(k: String) = values[k].orEmpty()
    val type = v("recipeType").ifBlank { "Crafting" }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            when (type) {
                "Crafting" -> {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (r in 0..2) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (c in 0..2) { val k = "slot${r * 3 + c}"; SlotBox(v(k)) { picking = k } }
                        }
                    }
                    Text("→", fontSize = 28.sp)
                    Labeled(R.string.el_recipe_return_stack) { SlotBox(v("recipeReturnStack"), 72) { picking = "recipeReturnStack" } }
                }
                "Smithing" -> {
                    Labeled(R.string.el_smithing_template) { SlotBox(v("smithingTemplate")) { picking = "smithingTemplate" } }
                    Text("+", fontSize = 24.sp)
                    Labeled(R.string.el_smithing_base) { SlotBox(v("smithingBase")) { picking = "smithingBase" } }
                    Text("+", fontSize = 24.sp)
                    Labeled(R.string.el_smithing_addition) { SlotBox(v("smithingAddition")) { picking = "smithingAddition" } }
                    Text("→", fontSize = 28.sp)
                    Labeled(R.string.el_smelting_return_stack) { SlotBox(v("smeltingReturnStack"), 72) { picking = "smeltingReturnStack" } }
                }
                else -> {
                    Labeled(R.string.el_smelting_input_stack) { SlotBox(v("smeltingInputStack"), 72) { picking = "smeltingInputStack" } }
                    Text("→", fontSize = 28.sp)
                    Labeled(R.string.el_smelting_return_stack) { SlotBox(v("smeltingReturnStack"), 72) { picking = "smeltingReturnStack" } }
                }
            }
        }
    }
    picking?.let { key ->
        RecipeItemPicker(current = v(key), ownItems = ownItems, vanilla = vanilla, onPick = { onSet(key, it); picking = null }, onClose = { picking = null })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecipeItemPicker(current: String, ownItems: List<String>, vanilla: List<String>, onPick: (String) -> Unit, onClose: () -> Unit) {
    var typed by remember { mutableStateOf(current) }
    val q = typed.trim().lowercase()
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.recipe_pick_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = typed, onValueChange = { typed = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.recipe_search_hint)) },
                )
                Column(Modifier.androidxScroll(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val own = ownItems.filter { q.isEmpty() || q in it.lowercase() }
                    if (own.isNotEmpty()) {
                        Text(stringResource(R.string.recipe_own_items), style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            own.forEach { n -> AssistChip(onClick = { onPick("CUSTOM:$n") }, label = { Text(n) }) }
                        }
                    }
                    val all = vanilla.ifEmpty { COMMON }
                    val needle = q.removePrefix("minecraft:")
                    val shown = if (needle.isEmpty()) COMMON.filter { it in all || vanilla.isEmpty() } else all.filter { needle in it }.sortedBy { if (it.startsWith(needle)) 0 else 1 }
                    if (shown.isNotEmpty()) {
                        Text(stringResource(R.string.recipe_common_items), style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            shown.take(80).forEach { n -> AssistChip(onClick = { onPick("minecraft:$n") }, label = { Text(n) }) }
                        }
                        if (shown.size > 80) Text(stringResource(R.string.recipe_more, shown.size - 80), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(recipeSlotValue(typed)) }) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(onClick = { onPick("") }) { Text(stringResource(R.string.recipe_clear)) } },
    )
}

@Composable
private fun Modifier.androidxScroll(): Modifier =
    this.then(Modifier.heightIn(max = 280.dp)).verticalScroll(rememberScrollState())
