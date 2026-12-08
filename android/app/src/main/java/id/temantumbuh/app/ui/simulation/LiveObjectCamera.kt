package id.temantumbuh.app.ui.simulation

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.util.Log
import android.util.TypedValue
import android.view.Surface
import android.view.View
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.camera.view.TransformExperimental
import androidx.camera.view.transform.CoordinateTransform
import androidx.camera.view.transform.ImageProxyTransformFactory
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.doOnLayout
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.ImageProcessingOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetector
import id.temantumbuh.app.domain.detection.CocoLabel
import id.temantumbuh.app.domain.detection.CocoLabels
import id.temantumbuh.app.domain.detection.DetectionSmoother
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

private const val OBJECT_MODEL_ASSET = "efficientdet_lite0_int8.tflite"
private const val TAG = "LiveObjectCamera"
/** Detections below this score are dropped (TT-038: 0.45 gave too many wrong guesses). */
private const val SCORE_THRESHOLD = 0.5f
/** Boxes smaller than this share of the frame are ignored. */
private const val MIN_BOX_AREA = 0.01f

internal enum class ObjectCameraError { CAMERA, DETECTOR }

private data class ObjectBox(val label: CocoLabel, val score: Float, val bounds: RectF)

@OptIn(TransformExperimental::class)
@Composable
internal fun LiveObjectCamera(
    language: String,
    onFrame: (Map<CocoLabel, Int>, Long) -> Unit,
    onError: (ObjectCameraError) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val reportFrame = rememberUpdatedState(onFrame)
    val reportError = rememberUpdatedState(onError)
    val accent = MaterialTheme.colorScheme.primaryContainer.toArgb()
    val preview = remember(context) {
        PreviewView(context).apply {
            // TextureView keeps the preview and overlay in the same coordinate space.
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    val overlay = remember(context) { ObjectBoxOverlay(context) }
    val cameraView = remember(context) {
        FrameLayout(context).apply {
            addView(preview, FrameLayout.LayoutParams(-1, -1))
            addView(overlay, FrameLayout.LayoutParams(-1, -1))
        }
    }
    AndroidView(factory = { cameraView }, modifier = modifier, update = { overlay.style(language, accent) })

    DisposableEffect(cameraView, owner) {
        val main = ContextCompat.getMainExecutor(context)
        val worker = Executors.newSingleThreadExecutor()
        val closed = AtomicBoolean(false)
        val transformFactory = ImageProxyTransformFactory()
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        var previewUseCase: Preview? = null
        var analysisUseCase: ImageAnalysis? = null
        // Only the analysis executor touches the detector and its timestamps.
        var detector: ObjectDetector? = null
        var lastTimestamp = -1L
        var failed = false
        // Main thread only: smooths labels and counts over the last frames (TT-038).
        val smoother = DetectionSmoother()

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
                        val capturedAt = SystemClock.elapsedRealtime()
                        val timestamp = maxOf(capturedAt, lastTimestamp + 1)
                        lastTimestamp = timestamp
                        val engine = detector ?: createDetector(context.applicationContext).also { detector = it }
                        val source = transformFactory.getOutputTransform(frame)
                        val options = ImageProcessingOptions.builder()
                            .setRotationDegrees(frame.imageInfo.rotationDegrees)
                            .build()
                        val bitmap = frame.toBitmap()
                        // Read the size first: closing the MPImage recycles the bitmap.
                        val frameArea = bitmap.width.toFloat() * bitmap.height
                        val boxes = BitmapImageBuilder(bitmap).build().use { input ->
                            // MediaPipe reports bounding boxes in the original, unrotated input.
                            engine.detectForVideo(input, options, timestamp).detections().mapNotNull { detection ->
                                val category = detection.categories().firstOrNull() ?: return@mapNotNull null
                                val label = CocoLabels.find(category.categoryName()) ?: return@mapNotNull null
                                val bounds = detection.boundingBox()
                                // Tiny boxes (under 1% of the frame) are mostly far-away guesses: skip them.
                                if (bounds.width() * bounds.height() < frameArea * MIN_BOX_AREA) return@mapNotNull null
                                ObjectBox(label, category.score(), bounds)
                            }
                        }
                        main.execute publish@{
                            if (closed.get()) return@publish
                            val target = preview.outputTransform ?: return@publish
                            val transform = CoordinateTransform(source, target)
                            val visible = boxes.filter { box ->
                                transform.mapRect(box.bounds)
                                box.bounds.intersect(0f, 0f, preview.width.toFloat(), preview.height.toFloat())
                            }
                            val steady = smoother.add(visible.groupingBy(ObjectBox::label).eachCount(), capturedAt)
                            // Draw only labels that are steady, so one-frame guesses do not flash on screen.
                            overlay.show(visible.filter { it.label in steady })
                            reportFrame.value(steady, capturedAt)
                        }
                    } catch (e: Exception) {
                        failed = true
                        Log.w(TAG, "Object detection failed", e)
                        main.execute { if (!closed.get()) reportError.value(ObjectCameraError.DETECTOR) }
                    } catch (e: LinkageError) {
                        failed = true
                        Log.w(TAG, "Object detection runtime unavailable", e)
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
            worker.execute { detector?.close() }
            worker.shutdown()
            overlay.show(emptyList())
        }
    }
}

private fun createDetector(context: Context): ObjectDetector =
    ObjectDetector.createFromOptions(
        context,
        ObjectDetector.ObjectDetectorOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath(OBJECT_MODEL_ASSET).build())
            .setRunningMode(RunningMode.VIDEO)
            .setScoreThreshold(SCORE_THRESHOLD)
            .build(),
    )

private class ObjectBoxOverlay(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
    }
    private val darkOutline = Paint(boxPaint).apply {
        color = Color.BLACK
        strokeWidth = 4f * density
    }
    private val background = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xE8000000.toInt() }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13f, resources.displayMetrics)
    }
    private var language = "id"
    private var boxes = emptyList<ObjectBox>()

    fun style(language: String, accent: Int) {
        this.language = language
        boxPaint.color = accent
        invalidate()
    }

    fun show(boxes: List<ObjectBox>) {
        this.boxes = boxes
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val padding = 4f * density
        val labelHeight = text.descent() - text.ascent() + padding * 2
        boxes.forEach { box ->
            canvas.drawRect(box.bounds, darkOutline)
            canvas.drawRect(box.bounds, boxPaint)
            val caption = "${box.label.name(language)} ${(box.score * 100).roundToInt()}%"
            val labelWidth = minOf(text.measureText(caption) + padding * 2, width.toFloat())
            val left = box.bounds.left.coerceIn(0f, width - labelWidth)
            val top = (box.bounds.top - labelHeight).coerceIn(0f, (height - labelHeight).coerceAtLeast(0f))
            canvas.drawRect(left, top, left + labelWidth, top + labelHeight, background)
            canvas.drawText(caption, left + padding, top + padding - text.ascent(), text)
        }
    }
}
