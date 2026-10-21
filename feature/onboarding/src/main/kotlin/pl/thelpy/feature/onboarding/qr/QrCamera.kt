package pl.thelpy.feature.onboarding.qr

import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Camera seam of P04 (T-080): shows the live preview and reports link codes read from it. The app uses
 * [CameraXQrCamera]; Robolectric tests pass a fake, because the JVM has no camera.
 */
internal interface QrCamera {
    /**
     * Live preview filling [modifier]; [onCodeScan] receives a link code ([parseLinkCode]) on the main thread.
     * Only called while the camera permission is granted.
     */
    @Composable
    fun Preview(
        onCodeScan: (String) -> Unit,
        modifier: Modifier = Modifier,
    )
}

/**
 * CameraX implementation: back camera, preview + image analysis only (no capture use case, so no photo can be
 * taken). Each frame's luminance plane is decoded in memory by [decodeLinkCode] and dropped; nothing is written to
 * storage or sent. Bound to the screen's lifecycle and unbound when the preview leaves the composition.
 */
internal object CameraXQrCamera : QrCamera {
    @Composable
    override fun Preview(
        onCodeScan: (String) -> Unit,
        modifier: Modifier,
    ) {
        val context = LocalContext.current
        val lifecycleOwner = LocalLifecycleOwner.current
        val currentOnCodeScan by rememberUpdatedState(onCodeScan)
        val controller =
            remember(context) {
                LifecycleCameraController(context).apply {
                    cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
                    setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
                }
            }
        DisposableEffect(controller, lifecycleOwner) {
            val analysisExecutor = Executors.newSingleThreadExecutor()
            val mainExecutor = context.mainExecutor
            val active = AtomicBoolean(true)
            val analyzer =
                QrCodeAnalyzer { code ->
                    // A code found just before the screen was left must not navigate any more.
                    mainExecutor.execute { if (active.get()) currentOnCodeScan(code) }
                }
            controller.setImageAnalysisAnalyzer(analysisExecutor, analyzer)
            controller.bindToLifecycle(lifecycleOwner)
            onDispose {
                active.set(false)
                controller.unbind()
                controller.clearImageAnalysisAnalyzer()
                analysisExecutor.shutdown()
            }
        }
        AndroidView(
            factory = { viewContext ->
                PreviewView(viewContext).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    this.controller = controller
                }
            },
            modifier = modifier,
        )
    }
}

/**
 * Decodes the luminance (Y) plane of each analysis frame with [decodeLinkCode] and reports the first link code once.
 * The frame bytes are copied into one reused in-memory buffer only for decoding.
 */
internal class QrCodeAnalyzer(
    private val onCodeFound: (String) -> Unit,
) : ImageAnalysis.Analyzer {
    private val found = AtomicBoolean(false)
    private var luminance = ByteArray(0)

    override fun analyze(image: ImageProxy) {
        image.use { frame ->
            if (found.get()) return
            val plane = frame.planes.firstOrNull() ?: return
            val buffer = plane.buffer
            val size = buffer.remaining()
            if (luminance.size != size) luminance = ByteArray(size)
            buffer.get(luminance)
            val code = decodeLinkCode(luminance, frame.width, frame.height, plane.rowStride)
            if (code != null && found.compareAndSet(false, true)) onCodeFound(code)
        }
    }
}
