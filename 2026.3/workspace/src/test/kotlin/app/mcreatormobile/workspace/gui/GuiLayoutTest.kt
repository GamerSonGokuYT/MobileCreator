package app.mcreatormobile.workspace.gui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GuiLayoutTest {
    private val text = "label | Hello | 8 | 6 | #404040 | false\nbutton | Go | 20 | 30 | 60 | 20 | onClick=my_proc\ninputslot | 10 | 50\nslider | Vol: |  | 5 | 80 | 90 | 20 | 0 | 10 | 5 | 1"

    @Test fun parsesEveryKindWithItsPositionAndOptions() {
        val items = GuiLayout.parse(text)
        assertEquals(listOf("label", "button", "inputslot", "slider"), items.map { it.kind })
        assertEquals(8 to 6, items[0].x to items[0].y)
        assertEquals(20 to 30, items[1].x to items[1].y)
        assertEquals(60 to 20, items[1].width to items[1].height)
        assertEquals(listOf("onClick=my_proc"), items[1].options)
        assertEquals(10 to 50, items[2].x to items[2].y)
        assertEquals(5 to 80, items[3].x to items[3].y)
        assertEquals(90 to 20, items[3].width to items[3].height)
    }

    @Test fun movingKeepsEverythingElseAndRoundTrips() {
        val items = GuiLayout.parse(text)
        val moved = items.toMutableList().also { it[1] = it[1].moved(40, 44) }
        val out = GuiLayout.toText(moved)
        assertTrue("button | Go | 40 | 44 | 60 | 20 | onClick=my_proc" in out, out)
        assertEquals(moved, GuiLayout.parse(out))
        assertEquals(GuiLayout.parse(text)[0], GuiLayout.parse(GuiLayout.toText(GuiLayout.parse(text)))[0])
    }

    @Test fun newComponentsHaveTheFieldCountTheGeneratorExpects() {
        val counts = mapOf("label" to 6, "tooltip" to 6, "textfield" to 6, "button" to 6, "checkbox" to 4, "slider" to 11, "image" to 6, "inputslot" to 3, "outputslot" to 3)
        for (k in GuiLayout.KINDS) assertEquals(counts.getValue(k), 1 + GuiLayout.newItem(k, 3, 4).fields.size, k)
        for (k in GuiLayout.KINDS) { val i = GuiLayout.newItem(k, 3, 4); assertEquals(3 to 4, i.x to i.y, k) }
    }

    @Test fun hitPicksTheTopmostAndClampKeepsItInside() {
        val items = GuiLayout.parse("button | A | 10 | 10 | 50 | 20\nbutton | B | 30 | 15 | 50 | 20")
        assertEquals(1, GuiLayout.hit(items, 35, 20))
        assertEquals(0, GuiLayout.hit(items, 12, 12))
        assertEquals(-1, GuiLayout.hit(items, 200, 200))
        val c = GuiLayout.clamp(items[0], 500, -9, 176, 166)
        assertEquals(176 - 50 to 0, c.x to c.y)
    }

    @Test fun textEditsCannotBreakTheLine() {
        val b = GuiLayout.newItem("button", 1, 2)
        assertEquals(b, b.withTitle("a|b"))
        assertEquals("Hi", b.withTitle("Hi").title)
        assertEquals(null, GuiLayout.newItem("inputslot", 1, 2).title)
    }
}
