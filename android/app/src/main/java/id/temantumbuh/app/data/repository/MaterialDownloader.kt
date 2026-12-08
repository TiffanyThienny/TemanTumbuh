package id.temantumbuh.app.data.repository

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import id.temantumbuh.app.data.api.apiCall
import id.temantumbuh.app.data.api.parseApiError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import id.temantumbuh.app.R
import id.temantumbuh.app.ui.common.UiText

/**
 * Downloads `GET /materials/{id}/download` with the authenticated client (server checks entitlement)
 * into app-private cache, then opens it through a FileProvider. Files are not shared to public storage.
 */
class MaterialDownloader(
    private val context: Context,
    private val client: OkHttpClient,
    private val apiRoot: String,
) {
    data class Downloaded(val file: File, val mimeType: String)

    suspend fun download(materialId: String, title: String): Result<Downloaded> = apiCall {
        withContext(Dispatchers.IO) {
            val req = Request.Builder().url(apiRoot + "materials/$materialId/download").get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw parseApiError(resp.code, resp.body?.string())
                val mime = resp.body?.contentType()?.let { "${it.type}/${it.subtype}" } ?: "application/octet-stream"
                val dir = File(context.cacheDir, "materials").apply { mkdirs() }
                val safe = title.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().ifEmpty { materialId }.take(60)
                val file = File(dir, "$safe.${extensionFor(mime)}")
                resp.body!!.byteStream().use { input -> file.outputStream().use { input.copyTo(it) } }
                Downloaded(file, mime)
            }
        }
    }

    /** Returns an error message, or null when a viewer was opened. */
    fun open(ctx: Context, d: Downloaded): UiText? {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", d.file)
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, d.mimeType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return try { ctx.startActivity(intent); null } catch (e: ActivityNotFoundException) {
            UiText.res(R.string.no_app_for_file)
        }
    }

    companion object {
        fun extensionFor(mime: String) = when (mime) {
            "application/pdf" -> "pdf"
            "video/mp4" -> "mp4"
            "audio/mpeg" -> "mp3"
            "image/jpeg" -> "jpg"
            "image/png" -> "png"
            else -> "bin"
        }
    }
}
