package yum

import android.graphics.BitmapFactory
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

class FrameTest {
    @Test
    fun originalPicturesThroughProductionReader() = runBlocking {
        val folder =
            InstrumentationRegistry.getInstrumentation().targetContext.cacheDir.resolve("fixtures")
        assumeTrue(folder.isDirectory)
        val ids =
            (0..3).map { index ->
                val image =
                    requireNotNull(BitmapFactory.decodeFile(folder.resolve("$index.jpg").path))
                val shot = AndroidReader().use { it.read(image, Mode.Scan) }
                image.recycle()
                val expected = listOf("13.04.2027", "16.01.2027").getOrNull(index)?.let(::parseDate)
                assertEquals("Date on photo $index", listOfNotNull(expected), shot.suggestions)
                shot.marks.singleOrNull()?.first?.id
            }
        assertEquals(
            "Unreadable positions: ${ids.indices.filter { ids[it] == null }}",
            4,
            ids.filterNotNull().distinct().size,
        )
    }
}
