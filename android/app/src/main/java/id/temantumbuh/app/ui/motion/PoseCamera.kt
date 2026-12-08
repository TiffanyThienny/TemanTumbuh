package id.temantumbuh.app.ui.motion

import android.content.Context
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
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.doOnLayout
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import id.temantumbuh.app.domain.pose.Body
import id.temantumbuh.app.domain.pose.Lm
import id.temantumbuh.app.domain.pose.MIN_VISIBILITY
import id.temantumbuh.app.domain.pose.Pt
import id.temantumbuh.app.ui.simulation.ObjectCameraError
import id.temantumbuh.app.ui.simulation.toUprightBitmap
import id.temantumbuh.app.ui.theme.TtIllustration
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

private const val TAG = "PoseCamera"
private const val POSE_MODEL_ASSET = "pose_landmarker_lite.task"

/**
 * One analysed camera frame (TT-036, ADR 0022). [body] is in pixels of the visible (upright, mirrored for the
 * front camera) frame, for scoring; [normalized] is 0..1 of the visible frame, for drawing. Null when no person.
 */
internal class PoseFrame(val body: Body?, val normalized: List<Pt>?, val timeMs: Long)

/** On-device MediaPipe Pose Landmarker Lite, one person, VIDEO mode, one call at a time. */
internal class PoseEngine(context: Context) : AutoCloseable {
    private val appContext = context.applicationContext
    private var landmarker: PoseLandmarker? = null
    private var closed = false
    private var lastTs = 0L

    /** Normalised landmarks of the most visible person, an empty list when none, or null after [close]. */
    @Synchronized
    fun detect(bitmap: Bitmap, timestampMs: Long): List<Pt>? {
        if (closed) return null
        val engine = landmarker ?: PoseLandmarker.createFromOptions(
            appContext,
            PoseLandmarker.PoseLandmarkerOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath(POSE_MODEL_ASSET).build())
                .setRunningMode(RunningMode.VIDEO)
                .setNumPoses(1)
                .setMinPoseDetectionConfidence(0.5f)
                .setMinPosePresenceConfidence(0.5f)
                .setMinTrackingConfidence(0.5f)
                .build(),
        ).also { landmarker = it }
        val ts = if (timestampMs > lastTs) timestampMs else lastTs + 1 // VIDEO mode needs increasing timestamps
        lastTs = ts
        val input = if (bitmap.config == Bitmap.Config.ARGB_8888) bitmap else bitmap.copy(Bitmap.Config.ARGB_8888, false)
        val result = BitmapImageBuilder(input).build().use { engine.detectForVideo(it, ts) }
        val person = result.landmarks().firstOrNull() ?: return emptyList()
        return person.map { Pt(it.x(), it.y(), it.visibility().orElse(0f)) }
    }

    @Synchronized
    override fun close() {
        closed = true
        landmarker?.close()
        landmarker = null
    }
}

/**
 * Front camera (back camera if the device has none) with a live skeleton overlay. Frames are analysed in
 * memory only, never saved. [onFrame] runs on the main thread.
 */
@Composable
internal fun PoseCamera(
    onFrame: (PoseFrame) -> Unit,
    onError: (ObjectCameraError) -> Unit,
    modifier: Modifier = Modifier,
    intervalMs: Long = 60,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val reportFrame = rememberUpdatedState(onFrame)
    val reportError = rememberUpdatedState(onError)
    var skeleton by remember { mutableStateOf<List<Pt>?>(null) }
    val preview = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    Box(modifier) {
        AndroidView(factory = { preview }, modifier = Modifier.fillMaxSize())
        SkeletonOverlay(skeleton, Modifier.fillMaxSize())
    }

    DisposableEffect(preview, owner) {
        val main = ContextCompat.getMainExecutor(context)
        val worker = Executors.newSingleThreadExecutor()
        val closed = AtomicBoolean(false)
        val engine = PoseEngine(context)
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        var previewUseCase: Preview? = null
        var analysisUseCase: ImageAnalysis? = null
        var lastAt = 0L
        var failed = false

        fun fail(error: ObjectCameraError, e: Throwable) {
            failed = true
            Log.w(TAG, "Pose analysis failed", e)
            main.execute { if (!closed.get()) reportError.value(error) }
        }

        fun bindCamera() {
            if (closed.get()) return
            try {
                val cameraProvider = checkNotNull(provider)
                val front = cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
                val selector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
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
                        val bitmap = frame.toUprightBitmap()
                        // Read the size first: detection closes the MPImage, which recycles the bitmap.
                        val w = bitmap.width
                        val h = bitmap.height
                        val raw = engine.detect(bitmap, now) ?: return@setAnalyzer
                        // The front preview is mirrored; mirror the landmarks so they sit on the player.
                        val normalized = raw.takeIf { it.size >= Lm.COUNT }?.map { if (front) it.copy(x = 1f - it.x) else it }
                        val body = normalized?.let { pts -> Body(pts.map { Pt(it.x * w, it.y * h, it.visibility) }) }
                        val result = PoseFrame(body, normalized, now)
                        main.execute {
                            if (!closed.get()) {
                                skeleton = normalized
                                reportFrame.value(result)
                            }
                        }
                    } catch (e: Exception) {
                        fail(ObjectCameraError.DETECTOR, e)
                    } catch (e: LinkageError) {
                        fail(ObjectCameraError.DETECTOR, e)
                    } finally {
                        frame.close()
                    }
                }
                val group = UseCaseGroup.Builder().setViewPort(viewPort).addUseCase(feed).addUseCase(analysis).build()
                cameraProvider.bindToLifecycle(owner, selector, group)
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
            worker.execute { engine.close() }
            worker.shutdown()
        }
    }
}

/** The detected skeleton drawn over the preview (decorative; the game reports results in text). */
@Composable
private fun SkeletonOverlay(points: List<Pt>?, modifier: Modifier) {
    val bone = TtIllustration.mustard
    val joint = TtIllustration.cream
    Canvas(modifier.clearAndSetSemantics { }) {
        val pts = points ?: return@Canvas
        fun at(i: Int) = Offset(pts[i].x * size.width, pts[i].y * size.height)
        fun shown(i: Int) = pts[i].visibility >= MIN_VISIBILITY
        Lm.BONES.forEach { (a, b) ->
            if (shown(a) && shown(b)) drawLine(bone, at(a), at(b), strokeWidth = 6.dp.toPx(), cap = StrokeCap.Round)
        }
        (Lm.BONES.flatMap { listOf(it.first, it.second) } + Lm.NOSE).toSet().forEach { i ->
            if (shown(i)) drawCircle(joint, radius = 4.dp.toPx(), center = at(i))
        }
    }
}
