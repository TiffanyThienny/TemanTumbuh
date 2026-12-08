package id.temantumbuh.app.ui.simulation

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.camera.core.ImageProxy
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.imageembedder.ImageEmbedder
import kotlin.math.max
import kotlin.math.roundToInt

private const val EMBEDDER_MODEL_ASSET = "mobilenet_v3_small_embedder.tflite"

/** Share of the camera box width covered by the centre guide square (also the crop that is embedded). */
internal const val GUIDE_FRACTION = 0.7f

/** Longest side of a stored photo thumbnail (ADR 0021). */
internal const val THUMBNAIL_MAX_PX = 256

/**
 * On-device MediaPipe Image Embedder, MobileNetV3 Small (TT-035, ADR 0021). Created lazily on first use, one
 * call at a time. After [close], [embed] returns null instead of throwing, so a camera frame that is still in
 * flight during dispose is simply dropped.
 */
internal class ImageEmbedderEngine(context: Context) : AutoCloseable {
    private val appContext = context.applicationContext
    private var embedder: ImageEmbedder? = null
    private var closed = false

    /** L2-normalised embedding of [bitmap], or null after [close]. Throws if the model cannot run. */
    @Synchronized
    fun embed(bitmap: Bitmap): FloatArray? {
        if (closed) return null
        val engine = embedder ?: ImageEmbedder.createFromOptions(
            appContext,
            ImageEmbedder.ImageEmbedderOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath(EMBEDDER_MODEL_ASSET).build())
                .setRunningMode(RunningMode.IMAGE)
                .setL2Normalize(true)
                .setQuantize(false)
                .build(),
        ).also { embedder = it }
        // Always a private copy: closing the MPImage recycles its bitmap, and callers still need theirs
        // (the photo thumbnail is made from the same bitmap; TT-038 fix for "photos cannot be added").
        val input = bitmap.copy(Bitmap.Config.ARGB_8888, false)
        return BitmapImageBuilder(input).build().use { image ->
            engine.embed(image).embeddingResult().embeddings().first().floatEmbedding()
        }
    }

    @Synchronized
    override fun close() {
        closed = true
        embedder?.close()
        embedder = null
    }
}

/** The camera frame upright and cropped to what the preview shows (the use-case group's viewport). */
internal fun ImageProxy.toUprightBitmap(): Bitmap {
    val full = toBitmap()
    val crop = cropRect
    val visible = if (crop.width() in 1 until full.width || crop.height() in 1 until full.height) {
        Bitmap.createBitmap(full, crop.left, crop.top, crop.width(), crop.height())
    } else full
    val degrees = imageInfo.rotationDegrees
    if (degrees == 0) return visible
    val m = Matrix().apply { postRotate(degrees.toFloat()) }
    return Bitmap.createBitmap(visible, 0, 0, visible.width, visible.height, m, true)
}

/** Centre square whose side is [fraction] of the shorter side of [bitmap]. */
internal fun centerSquare(bitmap: Bitmap, fraction: Float): Bitmap {
    val side = (minOf(bitmap.width, bitmap.height) * fraction.coerceIn(0.1f, 1f)).roundToInt().coerceAtLeast(1)
    val left = (bitmap.width - side) / 2
    val top = (bitmap.height - side) / 2
    return Bitmap.createBitmap(bitmap, left, top, side, side)
}

/** Copy scaled down so the longer side is at most [maxPx] (never scaled up). */
internal fun scaledThumbnail(bitmap: Bitmap, maxPx: Int = THUMBNAIL_MAX_PX): Bitmap {
    val longest = max(bitmap.width, bitmap.height)
    if (longest <= maxPx) return bitmap
    val scale = maxPx.toFloat() / longest
    return Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).roundToInt().coerceAtLeast(1), (bitmap.height * scale).roundToInt().coerceAtLeast(1), true)
}
