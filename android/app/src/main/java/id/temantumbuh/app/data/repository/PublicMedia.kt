package id.temantumbuh.app.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import id.temantumbuh.app.data.api.apiCall
import id.temantumbuh.app.data.api.parseApiError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/**
 * TT-042: public marketplace media without credentials: material covers (`cover_url`, public storage) and the
 * free preview (`GET /materials/{id}/preview`). Uses the client WITHOUT the auth interceptor, so no token is ever
 * sent to a cover URL. Previews go to app-private cache (`cacheDir/materials`), next to the paid downloads.
 */
class PublicMedia(private val context: Context, private val client: OkHttpClient, private val apiRoot: String) {
    private val images = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun cached(url: String): Bitmap? = images.get(url)

    /** Decoded cover, downscaled to at most [maxPx] on the longer side; null when it cannot be loaded. */
    suspend fun image(url: String, maxPx: Int = 900): Bitmap? = images.get(url) ?: withContext(Dispatchers.IO) {
        runCatching {
            client.newCall(Request.Builder().url(url).get().build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val bytes = resp.body?.bytes() ?: return@use null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxPx) sample *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            }
        }.getOrNull()?.also { images.put(url, it) }
    }

    /** Downloads the free preview of a material into the private cache. */
    suspend fun preview(materialId: String): Result<MaterialDownloader.Downloaded> = apiCall {
        withContext(Dispatchers.IO) {
            client.newCall(Request.Builder().url(apiRoot + "materials/$materialId/preview").get().build()).execute().use { resp ->
                if (!resp.isSuccessful) throw parseApiError(resp.code, resp.body?.string())
                val mime = resp.body?.contentType()?.let { "${it.type}/${it.subtype}" } ?: "application/octet-stream"
                val dir = File(context.cacheDir, "materials").apply { mkdirs() }
                val safe = materialId.replace(Regex("[^A-Za-z0-9-]"), "")
                val file = File(dir, "contoh-$safe.${MaterialDownloader.extensionFor(mime)}")
                resp.body!!.byteStream().use { input -> file.outputStream().use { input.copyTo(it) } }
                MaterialDownloader.Downloaded(file, mime)
            }
        }
    }
}
