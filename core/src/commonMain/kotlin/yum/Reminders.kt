package yum

import kotlinx.datetime.*
import kotlinx.serialization.Serializable

@Serializable
data class Rules(
    val enabled: Boolean = false,
    val asked: Boolean = false,
    val clock: LocalTime = LocalTime(9, 0),
    val bands: List<List<Int>> = listOf(listOf(1, 0), listOf(2), listOf(5), listOf(14), listOf(30)),
) {
    fun offsets(start: LocalDate, end: LocalDate): List<Int> {
        val days = start.daysUntil(end)
        return bands[
            when {
                days <= 3 -> 0
                days <= 14 -> 1
                days <= 60 -> 2
                end <= start.plus(6, DateTimeUnit.MONTH) -> 3
                else -> 4
            }]
    }
}

fun Item.times(rules: Rules, now: LocalDateTime): List<LocalDateTime> {
    val end = expiry ?: return emptyList()
    if (pending || end < now.date) return emptyList()
    return (custom ?: rules.offsets(anchor, end))
        .distinct()
        .map {
            end.minus(it, DateTimeUnit.DAY).atTime(time ?: rules.clock)
        }
        .filter { it > now }
        .sorted()
}

data class Notice(val at: LocalDateTime, val ids: List<String>, val title: String, val body: String)

fun Stock.notices(now: LocalDateTime): List<Notice> {
    if (!rules.enabled) return emptyList()
    return records
        .flatMap { item -> item.times(rules, now).map { (item.place to it) to item } }
        .groupBy({ it.first }, { it.second })
        .map { (key, items) ->
            val (place, at) = key
            val name = places.first { it.id == place }.name
            val text =
                items
                    .groupBy { it.expiry!! }
                    .toSortedList()
                    .joinToString(" · ") { (date, entries) ->
                        val whenDue =
                            when (at.date.daysUntil(date)) {
                                0 -> "сегодня"
                                1 -> "завтра"
                                else -> "до ${date.day}.${date.month.ordinal + 1}"
                            }
                        if (items.size == 1) "${entries.single().name} — срок $whenDue"
                        else "$whenDue: ${entries.size}"
                    }
            Notice(at, items.map { it.id }, name, text)
        }
        .sortedBy { it.at }
}

private fun Map<LocalDate, List<Item>>.toSortedList() = entries.sortedBy { it.key }
