package yum

import kotlinx.datetime.*

internal val months =
    "января февраля марта апреля мая июня июля августа сентября октября ноября декабря".split(' ')
private val weekdays = "Понедельник Вторник Среда Четверг Пятница Суббота Воскресенье".split(' ')

internal fun LocalDate.heading() = "${weekdays[dayOfWeek.ordinal]}, $day ${months[month.ordinal]}"

internal fun LocalDate.printed() = "$day ${months[month.ordinal]} $year"

internal fun LocalDate.short() = "$day ${months[month.ordinal].take(3)}"

internal fun LocalDate?.field() =
    this?.toString()?.split('-')?.reversed()?.joinToString(".").orEmpty()

internal fun LocalDateTime.friendly() = "${date.printed()} · ${time.toString().take(5)}"

internal fun Item.status(today: LocalDate) =
    when (group(expiry, today)) {
        Group.Unknown -> "Без даты"
        Group.Today -> "Срок сегодня"
        Group.Expired -> "Срок истёк"
        else -> if (today.daysUntil(expiry!!) == 1) "Завтра" else "До ${expiry!!.short()}"
    }

internal fun Item.origin() =
    if (expiry == null) "Нужно уточнить"
    else
        when (source) {
            Origin.Online -> online?.provider ?: "Поиск по коду"
            Origin.Code -> "По маркировке"
            Origin.Manual -> "Указано вручную"
            Origin.Label -> "С этикетки"
        }

internal fun Item.label(stock: Stock): String {
    val same =
        stock.records.filter {
            it.place == place && it.pending == pending && (it.gtin == gtin || it.name == name)
        }
    val number = same.indexOfFirst { it.id == id }
    return if (same.size > 1 && number >= 0) "$name · № ${number+1}" else name
}
