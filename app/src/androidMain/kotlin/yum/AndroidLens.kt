package yum

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.*
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.*

private fun Context.cameraGranted() =
    ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED

internal class AndroidLens(private val system: SystemBridge) : Lens {
    @Composable
    override fun Preview(
        mode: Mode,
        torch: Boolean,
        frozen: Boolean,
        modifier: Modifier,
        onShot: (Shot) -> Unit,
    ) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var granted by remember { mutableStateOf(context.cameraGranted()) }
        var denied by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        var still by remember { mutableStateOf<Bitmap?>(null) }
        var busy by remember { mutableStateOf(false) }
        val receive by rememberUpdatedState(onShot)
        LifecycleResumeEffect(Unit) {
            granted = context.cameraGranted()
            onPauseOrDispose {}
        }
        val permission =
            rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                granted = it
                denied = !it
            }
        LaunchedEffect(frozen) {
            if (mode == Mode.Label && !frozen && still != null) still = null
        }
        val photo =
            rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
                if (uri != null)
                    scope.launch {
                        busy = true
                        try {
                            val (picture, shot) =
                                withContext(Dispatchers.IO) {
                                    val bitmap = readPhoto(context, uri)
                                    bitmap to AndroidReader().use { it.read(bitmap, mode) }
                                }
                            still = picture
                            receive(shot)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            failed = true
                        } finally {
                            busy = false
                        }
                    }
            }
        Box(modifier.background(Ink), contentAlignment = Alignment.Center) {
            val image = still
            when {
                busy -> Txt("Распознаём…", 16, Color.White)
                image != null ->
                    Image(
                        image.asImageBitmap(),
                        "Выбранное фото",
                        Modifier.fillMaxSize(),
                        contentScale = ContentScale.FillBounds,
                    )
                failed -> Action("Попробовать ещё раз") { failed = false }
                granted ->
                    LivePreview(mode, torch, frozen, { failed = true }) { frame, bitmap, captured ->
                        receive(frame)
                        if (captured || mode == Mode.Label && frame.dates.isNotEmpty())
                            still = bitmap
                    }
                else ->
                    Column(
                        Modifier.padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Txt(
                            when (mode) {
                                Mode.Scan -> "Камера прочитает код на упаковке"
                                Mode.Label -> "Камера прочитает дату на этикетке"
                                else -> "Камера поможет найти продукты на полке"
                            },
                            15,
                            Color.White,
                        )
                        if (denied) Action("Открыть настройки", onClick = system::settings)
                        else
                            Action("Разрешить камеру", color = Mint) {
                                permission.launch(Manifest.permission.CAMERA)
                            }
                    }
            }
            if (!busy && !frozen)
                Row(
                    Modifier.align(Alignment.BottomStart).padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Pill("Фото") { photo.launch("image/*") }
                    if (image != null)
                        Pill("К камере") {
                            still = null
                            receive(Shot())
                        }
                }
        }
    }
}

private fun readPhoto(context: Context, uri: Uri): Bitmap {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
    val options =
        BitmapFactory.Options().apply {
            inSampleSize = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / inSampleSize > 3200) inSampleSize *= 2
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
    val bitmap =
        requireNotNull(
            resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, options) }
        )
    val rotation =
        resolver.openInputStream(uri)?.use {
            androidx.exifinterface.media.ExifInterface(it).rotationDegrees
        } ?: 0
    return bitmap.upright(rotation)
}

private fun Bitmap.upright(rotation: Int): Bitmap =
    if (rotation == 0) this
    else
        Bitmap.createBitmap(
            this,
            0,
            0,
            width,
            height,
            Matrix().apply { postRotate(rotation.toFloat()) },
            true,
        )

@Composable
private fun BoxScope.LivePreview(
    mode: Mode,
    torch: Boolean,
    frozen: Boolean,
    failure: () -> Unit,
    emit: (Shot, Bitmap, Boolean) -> Unit,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val listener by rememberUpdatedState(emit)
    val pause by rememberUpdatedState(frozen)
    val surface = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    var camera by remember { mutableStateOf<androidx.camera.core.Camera?>(null) }
    val capture =
        remember(owner, mode) {
            ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .build()
        }
    var capturing by remember { mutableStateOf(false) }
    val shooting = remember { AtomicBoolean() }
    val worker = remember(owner, mode) { Executors.newSingleThreadExecutor() }
    val active = remember(owner, mode) { AtomicBoolean(true) }
    val reader = remember(owner, mode) { AndroidReader() }
    val main = ContextCompat.getMainExecutor(context)
    AndroidView({ surface }, Modifier.fillMaxSize())
    LaunchedEffect(camera, torch) { camera?.cameraControl?.enableTorch(torch) }
    DisposableEffect(owner, mode) {
        val provider = ProcessCameraProvider.getInstance(context)
        val analysis =
            ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
        val preview =
            Preview.Builder().build().apply { setSurfaceProvider(surface.surfaceProvider) }
        provider.addListener(
            {
                if (active.get())
                    try {
                        camera =
                            provider
                                .get()
                                .bindToLifecycle(
                                    owner,
                                    CameraSelector.DEFAULT_BACK_CAMERA,
                                    preview,
                                    analysis,
                                    capture,
                                )
                    } catch (_: Exception) {
                        failure()
                    }
            },
            main,
        )
        analysis.setAnalyzer(worker) { proxy ->
            try {
                if (!pause && active.get() && !shooting.get()) {
                    val bitmap = proxy.toBitmap().upright(proxy.imageInfo.rotationDegrees)
                    val shot = runBlocking { reader.read(bitmap, mode, still = false) }
                    main.execute {
                        if (active.get() && !pause && !shooting.get()) listener(shot, bitmap, false)
                    }
                }
            } catch (_: Exception) {
                main.execute { if (active.get()) failure() }
            } finally {
                proxy.close()
            }
        }
        onDispose {
            active.set(false)
            analysis.clearAnalyzer()
            if (provider.isDone) runCatching { provider.get().unbind(preview, analysis, capture) }
            worker.execute { reader.close() }
            worker.shutdown()
        }
    }
    if (camera != null && !frozen)
        Box(Modifier.align(Alignment.BottomEnd).padding(8.dp)) {
            if (capturing) Txt("Распознаём…", 14, Color.White)
            else
                Pill("Снять") {
                    if (shooting.compareAndSet(false, true)) {
                        capturing = true
                        capture.targetRotation = surface.display.rotation
                        capture.takePicture(
                            main,
                            object : ImageCapture.OnImageCapturedCallback() {
                                override fun onError(exception: ImageCaptureException) {
                                    if (active.get()) failure()
                                }

                                override fun onCaptureSuccess(image: ImageProxy) {
                                    if (!active.get()) {
                                        image.close()
                                        return
                                    }
                                    worker.execute {
                                        try {
                                            val original = image.toBitmap()
                                            val ratio =
                                                3200f / maxOf(original.width, original.height)
                                            val scaled =
                                                if (ratio >= 1f) original
                                                else
                                                    Bitmap.createScaledBitmap(
                                                        original,
                                                        (original.width * ratio).toInt(),
                                                        (original.height * ratio).toInt(),
                                                        true,
                                                    )
                                            if (scaled !== original) original.recycle()
                                            val bitmap =
                                                scaled.upright(image.imageInfo.rotationDegrees)
                                            if (scaled !== bitmap) scaled.recycle()
                                            val shot = runBlocking {
                                                reader.read(bitmap, mode, still = true)
                                            }
                                            main.execute {
                                                if (active.get()) listener(shot, bitmap, true)
                                            }
                                        } catch (_: Exception) {
                                            main.execute { if (active.get()) failure() }
                                        } finally {
                                            image.close()
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
        }
}
