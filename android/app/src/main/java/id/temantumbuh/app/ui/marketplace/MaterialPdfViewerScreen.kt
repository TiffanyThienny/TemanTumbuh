package id.temantumbuh.app.ui.marketplace

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import id.temantumbuh.app.R
import id.temantumbuh.app.ui.components.BadgeTone
import id.temantumbuh.app.ui.components.ErrorView
import id.temantumbuh.app.ui.components.TtBanner
import id.temantumbuh.app.ui.components.TtTopBar
import id.temantumbuh.app.ui.theme.TtBorderWidth
import id.temantumbuh.app.ui.theme.TtSpacing
import id.temantumbuh.app.ui.theme.TtTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * View-only in-app PDF viewer with [WindowManager.LayoutParams.FLAG_SECURE] enabled while visible so
 * screenshots and screen recording are blocked. Reads only from `cacheDir/materials/<safeName>`.
 */
@Composable
fun MaterialPdfViewerScreen(fileName: String, title: String, onBack: () -> Unit) {
    val context = LocalContext.current

    // Block screenshots & screen recording while this screen is active; restore previous flag on exit.
    DisposableEffect(context) {
        val window = (context as? Activity)?.window
        val hadSecure = window != null && (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            if (window != null && !hadSecure) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }

    var pages by remember(fileName) { mutableStateOf<List<Bitmap>?>(null) }
    var error by remember(fileName) { mutableStateOf<String?>(null) }
    val failedText = stringResource(R.string.pdf_open_failed)

    LaunchedEffect(fileName) {
        pages = null
        error = null
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val safeName = File(fileName).name
                val file = File(File(context.cacheDir, "materials"), safeName)
                require(file.exists() && file.isFile) { "PDF file not found" }
                renderPdfPages(file, maxWidthPx = context.resources.displayMetrics.widthPixels.coerceIn(720, 1440))
            }
        }
        result.fold(
            onSuccess = { pages = it },
            onFailure = { error = failedText },
        )
    }

    DisposableEffect(pages) {
        val toRecycle = pages
        onDispose {
            toRecycle?.forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TtTopBar(title.ifBlank { stringResource(R.string.material_type_pdf) }, onBack = onBack)
        Box(Modifier.padding(horizontal = TtSpacing.screen, vertical = TtSpacing.s2)) {
            TtBanner(stringResource(R.string.pdf_protected_note), BadgeTone.INFO)
        }
        when {
            error != null -> ErrorView(error!!, offline = false, onRetry = onBack)
            pages == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
            else -> {
                val list = pages.orEmpty()
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = TtSpacing.screen, vertical = TtSpacing.s2),
                    verticalArrangement = Arrangement.spacedBy(TtSpacing.s3),
                ) {
                    itemsIndexed(list) { index, bmp ->
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = Color.White,
                            border = BorderStroke(TtBorderWidth.hairline, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = stringResource(R.string.pdf_page_label, index + 1, list.size),
                                    contentScale = ContentScale.FillWidth,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Text(
                                    stringResource(R.string.pdf_page_label, index + 1, list.size),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TtTheme.colors.mutedText,
                                    modifier = Modifier.align(Alignment.End).padding(horizontal = TtSpacing.s3, vertical = TtSpacing.s1),
                                )
                            }
                        }
                    }
                    item { Spacer(Modifier.height(TtSpacing.s6)) }
                }
            }
        }
    }
}

private fun renderPdfPages(file: File, maxWidthPx: Int): List<Bitmap> {
    val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    return pfd.use { fd ->
        PdfRenderer(fd).use { renderer ->
            val out = ArrayList<Bitmap>(renderer.pageCount)
            for (i in 0 until renderer.pageCount) {
                renderer.openPage(i).use { page ->
                    val scale = maxWidthPx.toFloat() / page.width.coerceAtLeast(1)
                    val w = maxWidthPx
                    val h = (page.height * scale).toInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    out += bmp
                }
            }
            out
        }
    }
}
