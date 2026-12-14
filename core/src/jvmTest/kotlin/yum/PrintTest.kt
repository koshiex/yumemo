package yum

import java.io.File
import kotlin.test.*

class PrintTest {
    @Test
    fun originalDotPrints() {
        val dir = System.getenv("YUMEMO_PRINTS") ?: return
        val expected = listOf("13.04.27", "16.01.27", null, null)
        val found =
            expected.indices.map { i ->
                val width = if (i == 0) 2560 else 1920
                val paper = File(dir, "$i.bin").readBytes()
                dotDates(paper, width, paper.size / width)
            }
        for ((index, date) in expected.withIndex()) {
            if (date == null) assertTrue(found[index].isEmpty(), "Unprinted label: $found")
            else assertEquals(listOf(date), found[index], "Spurious or missing label: $found")
        }
    }
}
