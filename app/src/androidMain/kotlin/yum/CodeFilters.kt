package yum

import android.graphics.Bitmap
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

// Retry difficult stills only; the continuous analyzer must not queue multi-megapixel frames.
internal class CodeFilters {
    private val available by lazy { OpenCVLoader.initLocal() }

    fun retry(image: Bitmap, decode: (Bitmap) -> List<Pair<Mark, Seen>>): List<Pair<Mark, Seen>> {
        if (!available) return emptyList()
        val rgba = Mat()
        val gray = Mat()
        val scaled = Mat()
        val filtered = Mat()
        try {
            Utils.bitmapToMat(image, rgba)
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            val regions = listOf(0.0, .2, .30)
            for (margin in regions) {
                val dx = (gray.width() * margin).toInt()
                val dy = (gray.height() * margin).toInt()
                val roi = gray.submat(dy, gray.height() - dy, dx, gray.width() - dx)
                try {
                    val result = tryRegion(roi, scaled, filtered, decode)
                    if (result.isNotEmpty())
                        return result.map { (mark, point) ->
                            val x = (dx + point.x * roi.width()) / gray.width()
                            val y = (dy + point.y * roi.height()) / gray.height()
                            mark to point.copy(x = x, y = y)
                        }
                } finally {
                    roi.release()
                }
            }
        } finally {
            rgba.release()
            gray.release()
            scaled.release()
            filtered.release()
        }
        return emptyList()
    }

    private fun tryRegion(
        gray: Mat,
        scaled: Mat,
        filtered: Mat,
        decode: (Bitmap) -> List<Pair<Mark, Seen>>,
    ): List<Pair<Mark, Seen>> {
        for (scale in listOf(.36, .25, .30, .40, .28, .34, .24, .5, 1.0)) {
            Imgproc.resize(gray, scaled, Size(), scale, scale, Imgproc.INTER_AREA)
            val out = Bitmap.createBitmap(scaled.width(), scaled.height(), Bitmap.Config.ARGB_8888)
            try {
                Imgproc.GaussianBlur(scaled, filtered, Size(3.0, 3.0), 1.0)
                Utils.matToBitmap(filtered, out)
                val soft = decode(out)
                if (soft.isNotEmpty()) return soft
                Imgproc.adaptiveThreshold(
                    scaled,
                    filtered,
                    255.0,
                    Imgproc.ADAPTIVE_THRESH_MEAN_C,
                    Imgproc.THRESH_BINARY,
                    31,
                    5.0,
                )
                Utils.matToBitmap(filtered, out)
                val sharp = decode(out)
                if (sharp.isNotEmpty()) return sharp
            } finally {
                out.recycle()
            }
        }
        return emptyList()
    }
}
