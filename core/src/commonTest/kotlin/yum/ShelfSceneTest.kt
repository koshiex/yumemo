package yum

import kotlin.test.*
import kotlinx.datetime.LocalDate

class ShelfSceneTest {
    private val day = LocalDate(2027, 1, 15)
    private val milk = Item("1", "A", "Молоко", 1, day, day, day)
    private val soda = Item("2", "B", "Напиток", 1, day, day)
    private val twins = Stock(records = listOf(milk, milk.copy(id = "3", expiry = null), soda))
    private val red = intArrayOf(0xd41c32, 0xffcf24, 0x891c33, 0xffdf35)
    private val blue = intArrayOf(0x1588c7, 0x22f3b1, 0x1833ef, 0x146671)

    private fun sample(pattern: IntArray) =
        patches(72, 72) { x, y ->
                pattern[(((x - 16).coerceAtLeast(0) / 10) + ((y - 16).coerceAtLeast(0) / 10)) % 4]
            }
            .first
            .first()
            .colors

    private fun scene(left: Boolean, right: Boolean): Frame {
        val (areas, full) =
            patches(72, 72) { x, y ->
                val block =
                    when {
                        left && x in 9..26 && y in 27..44 -> red
                        right && x in 45..62 && y in 27..44 -> blue
                        else -> null
                    }
                if (block == null) 0xeeeeee
                else block[(((x - 9) % 36) * 4 / 18 + ((y - 27) * 4) / 18) % 4]
            }
        return Frame(patches = areas, scene = full)
    }

    @Test
    fun twoTargetsAndOcclusionWithNoCodes() {
        val stock = twins.teach("A", sample(red)).teach("B", sample(blue))
        val hints = observe(stock, scene(true, true))
        assertEquals(2, hints.size)
        assertEquals(2, hints.first().matches.size)
        assertTrue(hints.all { !it.exact })
        assertTrue(hints.first().point.x < hints.last().point.x)
        assertEquals(soda, observe(stock, scene(false, true)).single().matches.single())
        assertTrue(observe(stock, scene(false, false)).isEmpty())
    }

    @Test
    fun staleShelfAndAmbiguousLabelNeverCreateFalsePin() {
        val stock = twins.copy(records = listOf(milk, soda.copy(name = "Молоко овсяное")))
        val text = Frame(words = listOf(Word("Молоко", .5f, .4f)))
        assertTrue(observe(stock, text).isEmpty())
        assertTrue(observe(twins, Frame(words = listOf(Word("Молокозавод", .5f, .4f)))).isEmpty())
        assertTrue(
            observe(twins, Frame(words = listOf(Word("МОЛОКО", .4f, .5f)))).single().matches.size ==
                2
        )
    }
}

class ViewfinderTest {
    @Test
    fun preserveBothPinsOnSameShelfAndRejectAmbiguousPattern() {
        val points =
            listOf(
                Patch(.21f, .46f, emptyList()),
                Patch(.8f, .46f, emptyList()),
                Patch(.4f, .46f, emptyList()),
            )
        val pins =
            placePins(points, width = 350f, height = 300f, labelWidth = 160f, labelHeight = 72f)
        assertEquals(3, pins.size)
        assertEquals(pins.first().top, pins[1].top)
        assertNotEquals(pins.first().top, pins.last().top)
        assertTrue(placePins(points, 300f, 64f, 140f, 72f).isEmpty())
        val today = LocalDate(2027, 1, 15)
        val first = Item("t1", "A", "Молоко", 1, today, today)
        val stock =
            Stock(records = listOf(first, first.copy(id = "t2", gtin = "B", name = "Кефир")))
        val p = Patch(.4f, .5f, List(48) { it * 3 })
        val learned = stock.teach("A", p.colors).teach("B", p.colors)
        assertTrue(observe(learned, Frame(patches = listOf(p))).isEmpty())
    }
}
