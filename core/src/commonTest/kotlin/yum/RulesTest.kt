package yum

import kotlin.test.*
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.*

class RulesTest {
    private val day = LocalDate(2027, 1, 15)
    private val now = day.atTime(8, 30)
    private val milk =
        Item("1", "123", "Молоко", 1, day, day, expiry = day.plus(1, DateTimeUnit.DAY))
    private val double = milk.copy(id = "2", expiry = day)
    private val fridge = Stock(records = listOf(milk, double), rules = Rules(enabled = true))

    @Test
    fun scheduleAggregatesAndCancelsOnlyFuture() {
        val batches = fridge.notices(now)
        assertEquals(listOf(2, 1), batches.map { it.ids.size })
        assertEquals(1, fridge.remove("1").notices(now).single().ids.size)
        assertEquals(1, fridge.notices(day.atTime(10, 0)).size)
        assertTrue(fridge.copy(rules = Rules()).notices(now).isEmpty())
        assertTrue(fridge.copy(records = listOf(milk.copy(expiry = null))).notices(now).isEmpty())
    }

    @Test
    fun adaptiveThresholdsAndOverride() {
        val rules = fridge.rules
        assertEquals(
            listOf(
                listOf(1, 0),
                listOf(2),
                listOf(2),
                listOf(5),
                listOf(5),
                listOf(14),
                listOf(14),
                listOf(30),
            ),
            listOf(3, 4, 14, 15, 60, 61, 181, 182).map {
                rules.offsets(day, day.plus(it, DateTimeUnit.DAY))
            },
        )
        val custom = milk.copy(custom = listOf(1, 1))
        assertEquals(listOf(day.atTime(9, 0)), custom.times(rules, now))
        assertEquals(
            listOf(LocalDate(2027, 1, 16).atTime(9, 0)),
            custom.copy(expiry = LocalDate(2027, 1, 17)).times(rules, now),
        )
        assertTrue(custom.copy(custom = emptyList()).times(rules, now).isEmpty())
    }

    @Test
    fun twinsNeedExactCodeAndLostFrameClearsPosition() {
        val sample = List(48) { (it * 17) % 255 }
        val learned = fridge.teach(milk.gtin, sample)
        val shot = Patch(.6f, .5f, sample)
        val guess = observe(learned, Frame(patches = listOf(shot))).single()
        assertFalse(guess.exact)
        assertEquals(2, guess.matches.size)
        assertTrue(observe(learned, Frame()).isEmpty())
        val exact = observe(learned, Frame(codes = listOf(Seen("2", .2f, .7f)))).single()
        assertTrue(exact.exact)
        assertEquals(double, exact.matches.single())
    }

    @Test
    fun atomicPersistenceAndFailure() = runTest {
        val disk = MemoryDisk()
        val repo = Repository(disk)
        repo.load()
        repo.update { fridge }
        val other = Repository(disk)
        other.load()
        assertEquals(fridge, other.stock.value)
        disk.broken = true
        assertFails { other.update { it.remove("1") } }
        assertEquals(fridge, other.stock.value)
    }

    class MemoryDisk : Disk {
        var content: String? = null
        var broken = false

        override fun read() = content

        override fun write(data: String) {
            check(!broken)
            content = data
        }
    }
}
