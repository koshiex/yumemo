package yum

import android.graphics.*
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

class LabelTest {
    @Test
    fun ocrProposesTwoLabelsWithoutChoosingOne() = runBlocking {
        val image = Bitmap.createBitmap(1200, 500, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        canvas.drawColor(Color.WHITE)
        val paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = 90f
                color = Color.BLACK
            }
        canvas.drawText("13.12.2026", 150f, 160f, paint)
        canvas.drawText("16.01.2027", 150f, 350f, paint)
        val shot = AndroidReader().use { it.read(image, Mode.Label) }
        assertEquals(
            setOf(parseDate("13.12.2026"), parseDate("16.01.2027")),
            datesIn(shot.frame.words.joinToString(" ") { it.text }).toSet(),
        )
        assertEquals(0, shot.marks.size)
    }

    @Test
    fun readableProductDates() = runBlocking {
        val folder =
            InstrumentationRegistry.getInstrumentation().targetContext.cacheDir.resolve("fixtures")
        assumeTrue(folder.isDirectory)
        val seen = mutableSetOf<kotlinx.datetime.LocalDate>()
        AndroidReader().use { reader ->
            for (i in 0..3) {
                val image = BitmapFactory.decodeFile(folder.resolve("$i.jpg").path)
                val shot = reader.read(image, Mode.Label)
                seen += datesIn(shot.frame.words.joinToString(" ") { it.text })
                image.recycle()
            }
        }
        val expected = setOf(parseDate("13.04.2027"), parseDate("16.01.2027"))
        assertEquals(2, seen.count { it in expected })
    }
}
