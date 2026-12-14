package yum

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitViewController
import androidx.compose.ui.window.ComposeUIViewController
import kotlinx.cinterop.*
import platform.Foundation.NSData
import platform.UIKit.UIViewController
import platform.posix.memcpy

interface CameraFactory {
    fun build(sink: FrameSink, mode: String): UIViewController

    fun update(controller: UIViewController, torch: Boolean, frozen: Boolean)

    fun stop(controller: UIViewController)
}

// Swift pushes a small RGB grid and observations, never a photograph, across the bridge.
class FrameSink internal constructor(private val send: (Shot) -> Unit) {
    fun accept(
        grid: IntArray,
        codes: List<String>,
        positions: List<Float>,
        texts: List<String>,
        centers: List<Float>,
    ) {
        val marks = codes.mapIndexedNotNull { index, value ->
            val mark = parseMark(value) ?: return@mapIndexedNotNull null
            mark to Seen(mark.id, positions[index * 2], positions[index * 2 + 1])
        }
        val words = texts.mapIndexed { i, line -> Word(line, centers[i * 2], centers[i * 2 + 1]) }
        val (views, scene) =
            if (grid.size == 72 * 72) patches(72, 72) { x, y -> grid[y * 72 + x] }
            else emptyList<Patch>() to emptyList<Int>()
        send(Shot(Frame(marks.map { it.second }, views, scene, words), marks))
    }
}

private class IosLens(val factory: CameraFactory) : Lens {
    @Composable
    override fun Preview(
        mode: Mode,
        torch: Boolean,
        frozen: Boolean,
        modifier: Modifier,
        onShot: (Shot) -> Unit,
    ) {
        val latest by rememberUpdatedState(onShot)
        UIKitViewController(
            factory = { factory.build(FrameSink { latest(it) }, mode.name) },
            modifier = modifier,
            properties = UIKitInteropProperties(isNativeAccessibilityEnabled = true),
            update = { factory.update(it, torch, frozen) },
            onRelease = factory::stop,
        )
    }
}

fun mainController(directory: String, system: SystemBridge, camera: CameraFactory) =
    ComposeUIViewController {
        App(directory, system, remember { IosLens(camera) }) { _, _ -> }
    }

// Copy only the intensity plane, on the native frame queue. Do not retain it in the view model.
@OptIn(ExperimentalForeignApi::class)
fun printedDates(light: NSData, width: Int, height: Int): List<String> {
    if (light.length !in 1uL..14_000_000uL) return emptyList()
    val pixels = ByteArray(light.length.toInt())
    pixels.usePinned { memcpy(it.addressOf(0), light.bytes, light.length) }
    return dotDates(pixels, width, height)
}

// iOS consumes only a digest and validated suggestions, never a persisted barcode.
fun scannedId(raw: String): String? = parseMark(raw)?.id

fun labelSuggestions(lines: List<String>): List<String> =
    datesIn(lines.joinToString(" ")).map { it.toString() }
