package id.temantumbuh.app.ui.simulation

import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.doOnLayout
import androidx.lifecycle.compose.LocalLifecycleOwner
import id.temantumbuh.app.ui.theme.TtBorderWidth
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

private const val TAG = "CenterCropCamera"

/**
 * Back camera preview with a centre guide square (TT-035, ADR 0021). Every [intervalMs] the analyser crops
 * the upright frame to that square ([GUIDE_FRACTION] of the visible width) and calls [onFrame] with it ON THE
 * CAMERA WORKER THREAD, so the caller can run the embedder there. Frames stay in memory only.
 */
@Composable
internal fun CenterCropCamera(
    onFrame: (Bitmap, Long) -> Unit,
    onError: (ObjectCameraError) -> Unit,
    modifier: Modifier = Modifier,
    intervalMs: Long = 120,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val reportFrame = rememberUpdatedState(onFrame)
    val reportError = rememberUpdatedState(onError)
    val preview = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    Box(modifier) {
        AndroidView(factory = { preview }, modifier = Modifier.fillMaxSize())
        Box(
            Modifier.align(Alignment.Center).fillMaxWidth(GUIDE_FRACTION).aspectRatio(1f)
                .border(TtBorderWidth.strong * 2, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.large)
                .clearAndSetSemantics { },
        )
    }

    DisposableEffect(preview, owner) {
        val main = ContextCompat.getMainExecutor(context)
        val worker = Executors.newSingleThreadExecutor()
        val closed = AtomicBoolean(false)
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        var previewUseCase: Preview? = null
        var analysisUseCase: ImageAnalysis? = null
        var lastAt = 0L
        var failed = false

        fun bindCamera() {
            if (closed.get()) return
            try {
                val viewPort = checkNotNull(preview.viewPort)
                val rotation = preview.display?.rotation ?: Surface.ROTATION_0
                val feed = Preview.Builder().setTargetRotation(rotation).build()
                previewUseCase = feed
                feed.surfaceProvider = preview.surfaceProvider
                val analysis = ImageAnalysis.Builder()
                    .setTargetRotation(rotation)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysisUseCase = analysis
                analysis.setAnalyzer(worker) { frame ->
                    try {
                        if (closed.get() || failed) return@setAnalyzer
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastAt < intervalMs) return@setAnalyzer
                        lastAt = now
                        val square = centerSquare(frame.toUprightBitmap(), GUIDE_FRACTION)
                        if (!closed.get()) reportFrame.value(square, now)
                    } catch (e: Exception) {
                        failed = true
                        Log.w(TAG, "Frame analysis failed", e)
                        main.execute { if (!closed.get()) reportError.value(ObjectCameraError.DETECTOR) }
                    } catch (e: LinkageError) {
                        failed = true
                        Log.w(TAG, "Embedder runtime unavailable", e)
                        main.execute { if (!closed.get()) reportError.value(ObjectCameraError.DETECTOR) }
                    } finally {
                        frame.close()
                    }
                }
                val group = UseCaseGroup.Builder().setViewPort(viewPort).addUseCase(feed).addUseCase(analysis).build()
                checkNotNull(provider).bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, group)
            } catch (e: Exception) {
                Log.w(TAG, "Camera setup failed", e)
                reportError.value(ObjectCameraError.CAMERA)
            }
        }

        future.addListener({
            if (!closed.get()) {
                try {
                    provider = future.get()
                    preview.doOnLayout { bindCamera() }
                } catch (e: Exception) {
                    Log.w(TAG, "Camera provider unavailable", e)
                    reportError.value(ObjectCameraError.CAMERA)
                }
            }
        }, main)

        onDispose {
            closed.set(true)
            analysisUseCase?.clearAnalyzer()
            provider?.unbind(*listOfNotNull(previewUseCase, analysisUseCase).toTypedArray())
            worker.shutdown()
        }
    }
}
