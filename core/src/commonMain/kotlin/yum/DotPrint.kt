package yum

import kotlin.math.*

/** Fallback for high-resolution photos of dot matrix DD.MM.YY ink. Never selects a date. */
fun dotDates(light: ByteArray, width: Int, height: Int): List<String> {
    if (
        width < 120 ||
            height < 120 ||
            light.size.toLong() != width.toLong() * height ||
            light.size > 14_000_000
    )
        return emptyList()
    val marks = components(light, width, height)
    if (marks.size !in 24..5000) return emptyList()
    val results = mutableListOf<Reading>()
    for (turn in 0..3) {
        val image = Paper(light, width, height, turn)
        val points = marks.map { image.rotate(it) }.sortedBy { it.y }
        // An oval zero provides two parallel stems to estimate the pitch and baseline.
        for ((i, left) in points.withIndex()) {
            for (j in i + 1 until points.size) {
                val right = points[j]
                if (right.y - left.y > left.size * .6f) break
                val dx = abs(right.x - left.x)
                if (
                    dx < left.size * 1.5f ||
                        dx > left.size * 5.5f ||
                        abs(right.size - left.size) > left.size * .5f
                )
                    continue
                val x = (left.x + right.x) * .5f
                val y = (left.y + right.y) * .5f
                val font = if (dx > (left.size + right.size) * 1.55f) shortPrint else tallPrint
                if (image.dark(x, y)) continue
                for (scale in font.aspect) {
                    val sx = dx / (font.cols - 1)
                    val sy = scale * sx
                    if (sy < left.size * .85f || sy > left.size * 2.15f) continue
                    for (row in 1 until font.rows - 1) {
                        val origin =
                            Grid(image, font, x - (row - 1) * sy * .07f, y - row * sy, sx, sy)
                        if (!origin.zero()) continue
                        origin.read()?.let { results.add(it) }
                    }
                }
            }
        }
    }
    val rows = mutableListOf<Reading>()
    for (r in results.sortedBy { it.cost }) {
        if (rows.none { it.turn == r.turn && abs(it.y - r.y) < r.height * .5f }) rows += r
    }
    return rows.take(5).map { it.text }.distinct()
}

private data class Dot(val x: Float, val y: Float, val size: Float)

private data class Reading(
    val text: String,
    val cost: Float,
    val y: Float,
    val height: Float,
    val turn: Int,
)

// Track small, approximately circular connected components using a bounded flood fill.
private fun components(light: ByteArray, w: Int, h: Int): List<Dot> {
    val visited = BooleanArray(light.size)
    val stack = IntArray(4096)
    val result = mutableListOf<Dot>()
    for (start in light.indices) {
        if (visited[start] || (light[start].toInt() and 255) >= 136) continue
        var minX = w
        var maxX = 0
        var minY = h
        var maxY = 0
        var count = 0
        var top = 1
        stack[0] = start
        visited[start] = true
        while (top > 0) {
            val index = stack[--top]
            val y = index / w
            val x = index - y * w
            minX = min(minX, x)
            maxX = max(maxX, x)
            minY = min(minY, y)
            maxY = max(maxY, y)
            count++
            for (k in 0..3) {
                val next =
                    when (k) {
                        0 -> if (x > 0) index - 1 else continue
                        1 -> if (x < w - 1) index + 1 else continue
                        2 -> index - w
                        else -> index + w
                    }
                if (
                    next in light.indices &&
                        !visited[next] &&
                        (light[next].toInt() and 255) < 136 &&
                        top < stack.size
                ) {
                    stack[top++] = next
                    visited[next] = true
                }
            }
        }
        val dx = maxX - minX + 1
        val dy = maxY - minY + 1
        if (dx in 3..26 && dy in 3..26 && max(dx, dy) <= min(dx, dy) * 2 && count >= dx * dy * .4f)
            result += Dot((minX + maxX) * .5f, (minY + maxY) * .5f, (dx + dy) * .5f)
        if (result.size > 5000) break
    }
    return result
}

private class Paper(val pixels: ByteArray, val w: Int, val h: Int, val turn: Int) {
    fun rotate(dot: Dot) =
        when (turn) {
            0 -> dot
            1 -> Dot(dot.y, w - 1 - dot.x, dot.size)
            2 -> Dot(w - 1 - dot.x, h - 1 - dot.y, dot.size)
            else -> Dot(h - 1 - dot.y, dot.x, dot.size)
        }

    fun dark(u: Float, v: Float): Boolean {
        val a = u.roundToInt()
        val b = v.roundToInt()
        val x =
            when (turn) {
                0 -> a
                1 -> w - 1 - b
                2 -> w - 1 - a
                else -> b
            }
        val y =
            when (turn) {
                0 -> b
                1 -> a
                2 -> h - 1 - b
                else -> h - 1 - a
            }
        return x in 0 until w && y in 0 until h && (pixels[y * w + x].toInt() and 255) < 165
    }
}

private class PrintFont(
    val cols: Int,
    val aspect: List<Float>,
    val advances: List<Float>,
    val patterns: List<List<Int>>,
) {
    val rows = patterns.first().size
    val masks =
        patterns
            .map { rows -> rows.fold(0L) { bits, row -> (bits shl cols) or row.toLong() } }
            .toLongArray()
}

// Each number describes one row of an inkjet glyph, most significant bit first.
private val shortPrint =
    PrintFont(
        4,
        listOf(.85f, .9f, .95f, 1f),
        listOf(5.8f, 6f, 6.2f),
        listOf(
            listOf(6, 9, 9, 9, 6),
            listOf(4, 12, 4, 4, 4),
            listOf(6, 9, 2, 4, 15),
            listOf(14, 1, 6, 1, 14),
            listOf(3, 5, 9, 15, 1),
            listOf(15, 8, 14, 1, 14),
            listOf(6, 8, 14, 9, 6),
            listOf(15, 1, 2, 4, 4),
            listOf(6, 9, 6, 9, 6),
            listOf(6, 9, 7, 1, 6),
        ),
    )
private val tallPrint =
    PrintFont(
        5,
        listOf(2.45f, 2.65f, 2.8f, 3f),
        listOf(8f, 8.5f, 9f),
        listOf(
            listOf(14, 17, 17, 17, 17, 17, 14),
            listOf(4, 12, 20, 4, 4, 4, 4),
            listOf(14, 17, 1, 6, 8, 16, 31),
            listOf(30, 1, 1, 14, 1, 1, 30),
            listOf(2, 6, 10, 18, 31, 2, 2),
            listOf(31, 16, 16, 30, 1, 1, 30),
            listOf(7, 8, 16, 30, 17, 17, 14),
            listOf(31, 1, 2, 4, 8, 8, 8),
            listOf(14, 17, 17, 14, 17, 17, 14),
            listOf(14, 17, 17, 15, 1, 2, 28),
        ),
    )

private class Grid(
    val paper: Paper,
    val font: PrintFont,
    val x: Float,
    val y: Float,
    val sx: Float,
    val sy: Float,
) {
    fun zero(): Boolean {
        val half = sx * (font.cols - 1) * .5f
        val base = y + sy * (font.rows - 1)
        if (!paper.dark(x - sx * .5f, y) && !paper.dark(x + sx * .5f, y)) return false
        if (!paper.dark(x, base) && !paper.dark(x + sx, base)) return false
        var matches = 0
        for (i in 1 until font.rows - 1) {
            val v = y + i * sy
            val u = x + (i - 1) * sy * .07f
            if (paper.dark(u - half, v)) matches++
            if (paper.dark(u + half, v)) matches++
            if (paper.dark(u, v)) matches--
        }
        return matches >= (font.rows - 2) * 2 - 1
    }

    fun read(): Reading? {
        var best: Reading? = null
        for (advance in font.advances) for (slope in listOf(0f, -.08f, .08f)) {
            val spacing = advance * sx
            val digits = StringBuilder()
            var cost = 0f
            for (pos in -3..4) {
                if (pos == -1 || pos == 2) {
                    digits.append('.')
                    continue
                }
                val u = x + pos * spacing
                val v = y + pos * spacing * slope
                var loss = Float.MAX_VALUE
                var digit = 0
                for (ox in -3..3) for (oy in -2..2) {
                    val dx = ox * spacing * .08f
                    val dy = oy * sy * .18f
                    var bits = 0L
                    for (r in 0 until font.rows) for (c in 0 until font.cols) {
                        val px = u + dx + (c - (font.cols - 1) * .5f) * sx + (r - 1) * sy * .075f
                        val py = v + dy + r * sy
                        bits = (bits shl 1) or if (paper.dark(px, py)) 1 else 0
                    }
                    for ((n, template) in font.masks.withIndex()) {
                        val score = (template xor bits).countOneBits() + .25f * (abs(ox) + abs(oy))
                        if (score < loss) {
                            loss = score
                            digit = n
                        }
                    }
                }
                if (loss > font.rows * 1.2f) break
                digits.append(digit)
                cost += loss
            }
            // Short glyphs share many strokes (e.g. 3/8). Permit at most one mismatch per digit on
            // average.
            val maxCost = if (font === shortPrint) 6f else 24f
            if (
                digits.length == 8 &&
                    cost <= maxCost &&
                    cost < (best?.cost ?: Float.MAX_VALUE) &&
                    parseDate(digits.toString()) != null
            )
                best = Reading(digits.toString(), cost, y, sy * font.rows, paper.turn)
        }
        return best
    }
}
