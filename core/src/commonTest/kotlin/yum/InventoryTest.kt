package yum

import kotlin.test.*
import kotlinx.datetime.*

private val today = LocalDate(2027, 1, 15)

private fun mark(serial: Int, tail: String = "") =
    parseMark("]d2010460123456789321X00${serial.toString().padStart(3, '0')}\u001d93AZ91$tail")!!

class InventoryTest {
    @Test
    fun gs1RespectsSeparatorsAndCheckDigit() {
        assertNull(parseMark("04601234567893"))
        assertNull(parseMark("010460123456789421X00001\u001d93AZ91"))
        assertNull(parseMark("010460123456789321"))
        assertNull(mark(1).expiry)
        assertEquals(today, mark(1, "\u001d17270115").expiry)
        assertNull(mark(1, "\u001d17270231").expiry)
        assertEquals(mark(1).id, mark(1, "\u001d17270115").id)
        assertNotEquals(mark(1).id, mark(2).id)
    }

    @Test
    fun offlineBatchKeepsUnknownsAndNeverCopiesExpiry() {
        var stock = Stock()
        repeat(15) { stock = stock.scan(mark(it, if (it < 12) "\u001d17270115" else ""), today) }
        assertEquals(15, stock.draft.size)
        assertEquals(0, stock.items.size)
        assertEquals(stock, stock.scan(mark(0), today))
        for (i in 12..13) stock =
            stock.edit(mark(i).id) { it.copy(expiry = today, source = Origin.Manual) }
        stock = stock.commit(today)
        assertEquals(14, stock.items.count { it.expiry != null })
        assertEquals(15, stock.items.size)
        assertEquals(stock, stock.commit(today).scan(mark(0), today))
        assertTrue(stock.draft.isEmpty())
        val removed = stock.items.first()
        val left = stock.remove(removed.id)
        assertEquals(14, left.items.size)
        assertEquals(stock.items.toSet(), left.restore(removed).items.toSet())
        assertEquals(left, left.edit(removed.id) { it.copy(name = "late") })
    }

    @Test
    fun placesIsolateDraftsAndGroups() {
        val home = Stock().scan(mark(1), today)
        val cottage = home.addPlace("Дача", "Кухня")
        assertTrue(cottage.draft.isEmpty())
        assertEquals(home.draft, cottage.copy(active = home.active).draft)
        assertEquals(
            listOf(Group.Expired, Group.Today, Group.Soon, Group.Soon, Group.Later, Group.Unknown),
            listOf(-1, 0, 1, 3, 4, null).map {
                group(it?.let { today.plus(it, DateTimeUnit.DAY) }, today)
            },
        )
    }

    @Test
    fun suggestedDatesAreStrict() {
        assertEquals(
            listOf(today, LocalDate(2021, 1, 16)),
            datesIn("15.01.27 31/02/2026 16-01-2021 15.01.2027"),
        )
        assertNull(parseDate("31.02.2027"))
        assertNull(parseDate("01.01.2"))
    }

    @Test
    fun suggestionsStayWithTheirPackageAndDoNotTriggerAlerts() =
        kotlinx.coroutines.test.runTest {
            val label = listOf(today, LocalDate(2027, 1, 16))
            val original =
                Stock(rules = Rules(enabled = true))
                    .scan(mark(1), today, suggestions = label)
                    .scan(mark(1), today, suggestions = listOf(LocalDate(2026, 1, 1)))
                    .scan(mark(2), today)
            val disk = RulesTest.MemoryDisk()
            Repository(disk).update { original }
            val reloaded = Repository(disk).also { it.load() }.stock.value.commit(today)
            assertEquals(label, reloaded.items.first().suggestions)
            assertTrue(reloaded.items.last().suggestions.isEmpty())
            assertTrue(reloaded.items.all { it.expiry == null })
            assertTrue(reloaded.notices(today.atTime(8, 0)).isEmpty())
            val conflict =
                Stock().scan(mark(1, "\u001d17270115"), today, suggestions = label).draft.single()
            assertNull(conflict.expiry)
            assertEquals(today, conflict.codeExpiry)
            assertEquals(
                today,
                Stock()
                    .scan(mark(1, "\u001d17270115"), today, suggestions = listOf(today))
                    .draft
                    .single()
                    .expiry,
            )
        }

    @Test
    fun detailedShotAfterLiveScanEnrichesOnlyAnUnresolvedDraft() {
        val captured = listOf(today)
        val live = Stock().scan(mark(1), today)
        val detailed = live.scan(mark(1), today, suggestions = captured)
        assertEquals(captured, detailed.draft.single().suggestions)
        assertNull(detailed.draft.single().expiry)
        val typed = live.edit(mark(1).id) { it.copy(expiry = today, source = Origin.Manual) }
        for (locked in listOf(typed, live.commit(today), live.addPlace("Дом", "Кухня"))) {
            assertEquals(locked, locked.scan(mark(1), today, suggestions = captured))
        }
        val coded = Stock().scan(mark(1, "\u001d17270116"), today)
        val conflict = coded.scan(mark(1), today, suggestions = captured).draft.single()
        assertNull(conflict.expiry)
        assertEquals(LocalDate(2027, 1, 16), conflict.codeExpiry)
    }
}
