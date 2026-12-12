package app.mcreatormobile.workspace.elements

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FieldSupportTest {
    @Test fun builtInGeneratorsAreFlaggedOnlyForOptionsTheirTemplatesIgnore() {
        assertTrue(FieldSupport.isUnused("neoforge-1.21.1", "dryFoliageColor"))
        assertFalse(FieldSupport.isUnused("neoforge-26.3", "hideTitle"))
        assertTrue(FieldSupport.isUnused("neoforge-26.3", "spawnEggBaseColor"))
        assertFalse(FieldSupport.isUnused("neoforge-1.21.1", "spawnEggBaseColor"))
        assertFalse(FieldSupport.isUnused("neoforge-1.21.1", "translucentLayers"))
    }
    @Test fun multipartAndLootModifierAreNotFlaggedWhereTheTemplatesReadThem() {
        assertFalse(FieldSupport.isUnused("neoforge-26.3", "multipartModel"))
        assertFalse(FieldSupport.isUnused("neoforge-1.21.1", "lootTableToModify"))
        assertFalse(FieldSupport.isUnused("neoforge-26.1.2", "multipartModel")) // not a built-in generator any more: never flagged
    }
    @Test fun unknownGeneratorsAndPlainFieldsAreNeverFlagged() {
        assertFalse(FieldSupport.isUnused("forge-1.20.1", "hideTitle"))
        assertFalse(FieldSupport.isUnused(null, "hideTitle"))
        assertFalse(FieldSupport.isUnused("neoforge-26.3", "displayName"))
    }
    @Test fun newFieldsExistInTheCatalog() {
        val keys = ElementTypes.all.flatMap { t -> t.fields.map { t.id to it.key } }
        for (p in listOf("armor" to "translucentLayers", "tab" to "hideTitle", "block" to "forceRedstoneConductor", "mob" to "spawnEggBaseColor", "mob" to "spawnEggDotColor",
            "block" to "strippingResult", "block" to "blockProperties", "block" to "blockStates", "block" to "multipartModel", "plant" to "strippingResult", "loottable" to "lootTableToModify", "itemextension" to "fuelPowerProcedure", "itemextension" to "fuelSuccessConditionProcedure"))
            assertTrue(p.toString(), p in keys)
        assertEquals(1, ElementTypes.find("tab")!!.fields.count { it.key == "hideTitle" })
    }
}
