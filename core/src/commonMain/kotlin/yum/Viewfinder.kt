package yum

import kotlin.math.abs

data class Pin(val index: Int, val left: Float, val top: Float)

/** Labels have a fixed footprint; items that do not fit remain in the accessible list. */
fun placePins(
    points: List<Patch>,
    width: Float,
    height: Float,
    labelWidth: Float,
    labelHeight: Float,
): List<Pin> {
    if (width < labelWidth || height < labelHeight) return emptyList()
    val placed = mutableListOf<Pin>()
    points.forEachIndexed { index, p ->
        val x = (p.x * width - labelWidth / 2).coerceIn(0f, width - labelWidth)
        val y = (p.y * height - labelHeight / 2).coerceIn(0f, height - labelHeight)
        for (offset in listOf(0, -1, 1, -2, 2)) {
            val top = y + offset * (labelHeight + 8f)
            if (top < 0 || top + labelHeight > height) continue
            if (
                placed.none {
                    abs(it.left - x) < labelWidth + 5 && abs(it.top - top) < labelHeight + 5
                }
            ) {
                placed.add(Pin(index, x, top))
                break
            }
        }
    }
    return placed
}
