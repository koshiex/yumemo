package yum

import kotlinx.datetime.LocalDate
import okio.ByteString.Companion.encodeUtf8

// Not serializable or a data class: the transport payload must not surface in toString().
class Mark
internal constructor(
    val id: String,
    val gtin: String,
    val expiry: LocalDate?,
    internal val code: String,
)

// Only a digest of the GS1 instance key persists, never the serial or verification tail.
fun parseMark(raw: String): Mark? {
    val code = raw.removePrefix("]d2").trimStart('\u001d')
    if (code.length < 19 || !code.startsWith("01")) return null
    val gtin = code.substring(2, 16)
    if (gtin.any { it !in '0'..'9' } || gtin.all { it == '0' }) return null
    if (gtin.indices.sumOf { (gtin[it] - '0') * if (it % 2 == 0) 3 else 1 } % 10 != 0) return null
    var serial: String? = null
    val dates = mutableSetOf<LocalDate>()
    for (segment in code.drop(16).split('\u001d')) {
        var field = segment
        while (field.length >= 2) {
            when (field.take(2)) {
                "21" -> {
                    if (serial != null) return null
                    serial = field.drop(2)
                    if (serial.length !in 1..20 || serial.any { it !in '!'..'~' }) return null
                    break
                }
                "11",
                "13",
                "15",
                "17" -> {
                    if (field.length < 8) return null
                    if (field.startsWith("17")) {
                        val d = field.substring(2, 8)
                        parseDate("${d.takeLast(2)}.${d.substring(2,4)}.20${d.take(2)}")
                            ?.let(dates::add)
                    }
                    field = field.drop(8)
                }
                else ->
                    break // variable length, e.g. lot or crypto; don't search for dates inside it
            }
        }
    }
    val key = (gtin + (serial ?: return null)).encodeUtf8().sha256().hex()
    return Mark(key, gtin, dates.singleOrNull(), code)
}

private val printedDate = Regex("""\b(\d{1,2})[./-](\d{1,2})[./-](\d{4}|\d{2})\b""")

fun parseDate(value: String): LocalDate? {
    val (d, m, y) = printedDate.matchEntire(value.trim())?.destructured ?: return null
    return try {
        LocalDate(if (y.length == 2) 2000 + y.toInt() else y.toInt(), m.toInt(), d.toInt()).takeIf {
            it.year in 1900..9999
        }
    } catch (_: IllegalArgumentException) {
        null
    }
}

fun datesIn(text: String) =
    printedDate.findAll(text).mapNotNull { parseDate(it.value) }.distinct().toList()
