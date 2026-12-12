package app.mcreatormobile.workspace.structures

import app.mcreatormobile.workspace.codegen.ftl.StructureNbt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StructureImportTest {
    private fun file(): ByteArray {
        val palette = listOf(
            StructureNbt.State("minecraft:stone_bricks", emptyMap()),
            StructureNbt.State("minecraft:oak_log", mapOf("axis" to "y")),
            StructureNbt.State("minecraft:air", emptyMap()),
            StructureNbt.State("minecraft:structure_void", emptyMap()),
        )
        val blocks = listOf(
            StructureNbt.Block(0, 0, 0, 0), StructureNbt.Block(1, 0, 0, 0), StructureNbt.Block(0, 0, 1, 0), StructureNbt.Block(1, 0, 1, 3),
            StructureNbt.Block(0, 1, 0, 1), StructureNbt.Block(1, 1, 0, 2),
        )
        return StructureNbt.write(3955, Triple(2, 2, 2), palette, blocks)
    }

    @Test fun readsPaletteAndLayersOfAStructureFile() {
        val r = StructureImport.import(file())
        assertEquals(Triple(2, 2, 2), Triple(r.width, r.height, r.depth))
        assertEquals(5, r.blockCount) // structure void is left out
        val pal = r.palette.lines().associate { it.substringBefore(" = ") to it.substringAfter(" = ") }
        assertTrue(pal.values.any { it == "minecraft:stone_bricks" } && pal.values.any { it == "minecraft:oak_log [axis=y]" }, r.palette)
        val s = pal.entries.first { it.value == "minecraft:stone_bricks" }.key
        val l = pal.entries.first { it.value.startsWith("minecraft:oak_log") }.key
        // layer 0 (bottom): row z=0 "SS", row z=1 "S." ; layer 1: row z=0 "L_", row z=1 ".."
        assertEquals("$s$s\n$s.\n---\n$l" + "_\n..", r.layers)
    }

    @Test fun badFilesAreRefusedWithAReason() {
        assertTrue(runCatching { StructureImport.import("hello".toByteArray()) }.exceptionOrNull()!!.message!!.contains("not a structure"))
        val big = StructureNbt.write(1, Triple(200, 1, 1), listOf(StructureNbt.State("minecraft:stone", emptyMap())), listOf(StructureNbt.Block(0, 0, 0, 0)))
        assertTrue(runCatching { StructureImport.import(big) }.exceptionOrNull()!!.message!!.contains("128"))
    }
}
