package yum

import android.graphics.Bitmap
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.Closeable
import kotlinx.coroutines.tasks.await
import zxingcpp.BarcodeReader

internal class AndroidReader : Closeable {
    private val filters = CodeFilters()
    private val reader =
        BarcodeReader(
            BarcodeReader.Options(
                formats = setOf(BarcodeReader.Format.DATA_MATRIX),
                tryHarder = true,
                tryRotate = true,
                tryInvert = true,
                tryDownscale = true,
                textMode = BarcodeReader.TextMode.PLAIN,
            )
        )
    private val engine = lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val fallback = lazy {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_DATA_MATRIX).build()
        )
    }

    override fun close() {
        if (engine.isInitialized()) engine.value.close()
        if (fallback.isInitialized()) fallback.value.close()
    }

    suspend fun read(image: Bitmap, mode: Mode, still: Boolean = true): Shot {
        val marks = if (mode == Mode.Scan || mode == Mode.Inspect) codes(image) else emptyList()
        if (mode == Mode.Scan && marks.isEmpty()) return Shot()
        val recognized =
            if (
                mode == Mode.Label ||
                    mode == Mode.Inspect ||
                    (mode == Mode.Scan && still && marks.size == 1)
            ) {
                val text = engine.value.process(InputImage.fromBitmap(image, 0)).await()
                text.textBlocks
                    .flatMap { it.lines }
                    .mapNotNull { line ->
                        val rect = line.boundingBox ?: return@mapNotNull null
                        Word(
                            line.text,
                            rect.exactCenterX() / image.width,
                            rect.exactCenterY() / image.height,
                        )
                    }
            } else emptyList()
        val words =
            if (still && (mode == Mode.Label || (mode == Mode.Scan && marks.size == 1)))
                recognized + image.dottedWords()
            else recognized
        val thumb = Bitmap.createScaledBitmap(image, 72, 72, true)
        val (samples, scene) = patches(72, 72, thumb::getPixel)
        if (thumb !== image) thumb.recycle()
        return Shot(Frame(marks.map { it.second }, samples, scene, words), marks)
    }

    private suspend fun codes(image: Bitmap): List<Pair<Mark, Seen>> {
        val direct = decode(image)
        if (direct.isNotEmpty()) return direct
        if (maxOf(image.width, image.height) > 1400) {
            val retry = filters.retry(image, ::decode)
            return retry.ifEmpty { centeredCodes(image) }
        }
        val small = Bitmap.createScaledBitmap(image, image.width / 2, image.height / 2, true)
        return try {
            decode(small)
        } finally {
            if (small !== image) small.recycle()
        }
    }

    // ML Kit detects a Data Matrix only if it intersects the center of its input.
    private suspend fun centeredCodes(image: Bitmap): List<Pair<Mark, Seen>> {
        val w = image.width / 2
        val h = image.height / 2
        for ((x, y) in listOf(2 to 2, 3 to 2, 1 to 2, 2 to 1, 2 to 3)) {
            val left = w * x / 4
            val top = h * y / 4
            val crop = Bitmap.createBitmap(image, left, top, w, h)
            try {
                val codes = fallback.value.process(InputImage.fromBitmap(crop, 0)).await()
                val marks = codes.mapNotNull { result ->
                    val mark =
                        parseMark(result.rawBytes?.decodeToString() ?: return@mapNotNull null)
                            ?: return@mapNotNull null
                    val rect = result.boundingBox ?: return@mapNotNull null
                    mark to
                        Seen(
                            mark.id,
                            (left + rect.exactCenterX()) / image.width,
                            (top + rect.exactCenterY()) / image.height,
                        )
                }
                if (marks.isNotEmpty()) return marks
            } finally {
                crop.recycle()
            }
        }
        return emptyList()
    }

    private fun decode(source: Bitmap) =
        reader.read(source).mapNotNull { code ->
            val bytes = code.bytes ?: return@mapNotNull null
            val mark = parseMark(bytes.decodeToString()) ?: return@mapNotNull null
            val p = code.position
            mark to
                Seen(
                    mark.id,
                    (p.topLeft.x + p.bottomRight.x) * .5f / source.width,
                    (p.topLeft.y + p.bottomRight.y) * .5f / source.height,
                )
        }
}

private fun Bitmap.dottedWords(): List<Word> {
    val light = ByteArray(width * height)
    val row = IntArray(width)
    for (y in 0 until height) {
        getPixels(row, 0, width, 0, y, width, 1)
        for (x in row.indices) {
            val rgb = row[x]
            light[y * width + x] =
                maxOf((rgb ushr 16) and 255, (rgb ushr 8) and 255, rgb and 255).toByte()
        }
    }
    return dotDates(light, width, height).map { Word(it, .5f, .5f) }
}
