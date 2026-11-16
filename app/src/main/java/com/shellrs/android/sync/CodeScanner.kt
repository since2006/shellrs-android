package com.shellrs.android.sync

import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.PlanarYUVLuminanceSource
import java.util.concurrent.Executors

/**
 * A viewfinder that reads QR codes, the one place the app uses the camera: CameraX's preview in its
 * Compose viewfinder, and each frame's brightness handed to ZXing. What it reads comes to [onText] on the main thread, as
 * often as it is in sight. The camera is let go when it leaves.
 */
@Composable
fun CodeScanner(modifier: Modifier, onText: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val current by rememberUpdatedState(onText)
    var surface by remember { mutableStateOf<SurfaceRequest?>(null) }
    DisposableEffect(lifecycle) {
        val main = ContextCompat.getMainExecutor(context)
        val frames = Executors.newSingleThreadExecutor()
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        var gone = false
        future.addListener({
            if (gone) {
                return@addListener
            }
            val cameras = runCatching { future.get() }.getOrNull() ?: return@addListener
            provider = cameras
            val preview = Preview.Builder().build().also { it.setSurfaceProvider { request -> surface = request } }
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(frames) { image ->
                val text = image.use(::read)
                if (text != null) {
                    main.execute {
                        if (!gone) {
                            current(text)
                        }
                    }
                }
            }
            // The back camera where there is one: a tablet may only have the front.
            val selector = if (runCatching { cameras.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) }.getOrDefault(false)) {
                CameraSelector.DEFAULT_BACK_CAMERA
            } else {
                CameraSelector.DEFAULT_FRONT_CAMERA
            }
            runCatching {
                cameras.unbindAll()
                cameras.bindToLifecycle(lifecycle, selector, preview, analysis)
            }
        }, main)
        onDispose {
            gone = true
            provider?.unbindAll()
            frames.shutdown()
        }
    }
    Box(modifier) {
        surface?.let { CameraXViewfinder(it, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

/** A frame's QR code, from its brightness: the first plane of CameraX's YUV. A code reads the same turned. */
private fun read(image: ImageProxy): String? {
    val plane = image.planes.firstOrNull() ?: return null
    val buffer = plane.buffer
    val rowStride = plane.rowStride
    val bytes = ByteArray(buffer.remaining()).also { buffer.get(it) }
    // The last row may stop short of the stride.
    val data = if (bytes.size >= rowStride * image.height) bytes else bytes.copyOf(rowStride * image.height)
    return QrCode.decode(PlanarYUVLuminanceSource(data, rowStride, image.height, 0, 0, image.width, image.height, false))
}
