package yum

import kotlin.math.abs
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.Serializable

@Serializable data class Sighting(val zone: String, val at: LocalDateTime)

data class Seen(val id: String, val x: Float, val y: Float)

data class Patch(val x: Float, val y: Float, val colors: List<Int>)

data class Frame(
    val codes: List<Seen> = emptyList(),
    val patches: List<Patch> = emptyList(),
    val scene: List<Int> = emptyList(),
    val words: List<Word> = emptyList(),
)

data class Word(val text: String, val x: Float, val y: Float)

data class Hint(val matches: List<Item>, val exact: Boolean, val point: Patch) {
    val zone: String
        get() = zoneAt(point.x, point.y)
}

fun zoneAt(x: Float, y: Float): String {
    val shelf = if (y < .34f) "Верхняя" else if (y < .67f) "Средняя" else "Нижняя"
    val side = if (x < .34f) "слева" else if (x < .67f) "по центру" else "справа"
    return "$shelf полка, $side"
}

// 4x4 mean RGB signature. Samples contain no recoverable barcode or readable image.
fun patches(width: Int, height: Int, pixel: (x: Int, y: Int) -> Int): Pair<List<Patch>, List<Int>> {
    fun sample(x: Float, y: Float, size: Float): List<Int> = buildList {
        for (row in 0..3) for (column in 0..3) {
            var r = 0
            var g = 0
            var b = 0
            for (i in 0..2) for (j in 0..2) {
                val u = x + ((column + (i + .5f) / 3) / 4 - .5f) * size
                val v = y + ((row + (j + .5f) / 3) / 4 - .5f) * size
                val rgb =
                    pixel(
                        (u * width).toInt().coerceIn(0, width - 1),
                        (v * height).toInt().coerceIn(0, height - 1),
                    )
                r += (rgb shr 16) and 255
                g += (rgb shr 8) and 255
                b += rgb and 255
            }
            add(r / 9)
            add(g / 9)
            add(b / 9)
        }
    }
    val grid = buildList {
        add(Patch(.5f, .5f, sample(.5f, .5f, .55f)))
        for (size in listOf(.25f, .4f)) for (row in 1..7) for (col in 1..7) {
            val x = col / 8f
            val y = row / 8f
            add(Patch(x, y, sample(x, y, size)))
        }
    }
    return grid to sample(.5f, .5f, 1f)
}

fun distance(a: List<Int>, b: List<Int>): Int {
    if (a.size != b.size || a.isEmpty()) return Int.MAX_VALUE
    return a.indices.sumOf { abs(a[it] - b[it]) } / a.size
}

private val wordBoundary = Regex("[^а-яёa-z0-9]+")

private fun String.labelTokens() =
    lowercase().split(wordBoundary).filter { it.length >= 4 && it != "продукт" }.toSet()

// Only assign an OCR line to a single product. A common brand is not sufficient.
private fun namedProducts(items: List<Item>, words: List<Word>): Map<String, Word> {
    if (words.isEmpty()) return emptyMap()
    val catalog =
        items
            .groupBy { it.gtin }
            .mapValues { (_, group) ->
                group.flatMap { (it.name + " " + it.brand).labelTokens() }.toSet()
            }
    return buildMap {
        for (word in words) {
            val text = word.text.labelTokens()
            if (text.isEmpty()) continue
            val scores = catalog.mapValues { (_, terms) -> terms.count { it in text } }
            val best = scores.values.maxOrNull() ?: continue
            if (best == 0) continue
            val winner = scores.filterValues { it == best }.keys.singleOrNull() ?: continue
            put(winner, word)
        }
    }
}

fun observe(stock: Stock, frame: Frame): List<Hint> {
    val items = stock.items
    val exact =
        frame.codes
            .distinctBy { it.id }
            .mapNotNull { seen ->
                val match = items.find { it.id == seen.id } ?: return@mapNotNull null
                Hint(listOf(match), true, Patch(seen.x, seen.y, emptyList()))
            }
    val labels = namedProducts(items, frame.words)
    val groups = items.groupBy { it.gtin }
    val fuzzy = groups.mapNotNull { (gtin, group) ->
        if (exact.any { it.matches.first().gtin == gtin }) return@mapNotNull null
        val word = labels[gtin]
        val views = stock.views[gtin].orEmpty()
        val patch =
            if (word != null) Patch(word.x, word.y, emptyList())
            else {
                if (views.isEmpty()) return@mapNotNull null
                val best =
                    frame.patches.minByOrNull { p -> views.minOf { distance(it, p.colors) } }
                        ?: return@mapNotNull null
                val score = views.minOf { distance(it, best.colors) }
                if (score > 23 || best.colors.distinct().size < 8) return@mapNotNull null
                // Similar products sharing one patch require a label or an instance code.
                if (
                    groups.keys.any { key ->
                        key != gtin &&
                            stock.views[key].orEmpty().any {
                                distance(it, best.colors) <= score + 4
                            }
                    }
                )
                    return@mapNotNull null
                best
            }
        Hint(group.sortedBy { it.expiry ?: kotlinx.datetime.LocalDate(9999, 12, 31) }, false, patch)
    }
    return exact + fuzzy
}
