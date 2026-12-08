package id.temantumbuh.app.ui.marketplace

import android.app.Activity
import android.graphics.Bitmap
import android.media.MediaPlayer
import android.net.Uri
import android.view.WindowManager
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import id.temantumbuh.app.AppContainer
import id.temantumbuh.app.R
import id.temantumbuh.app.ui.components.ContentWidth
import id.temantumbuh.app.ui.components.ErrorView
import id.temantumbuh.app.ui.components.TtTopBar
import id.temantumbuh.app.ui.theme.TtSpacing
import id.temantumbuh.app.ui.theme.TtTheme
import kotlinx.coroutines.delay
import java.io.File

/**
 * TT-042: plays a video (MP4) or audio (MP3) material inside the app, from `cacheDir/materials/<file>` only (the
 * same private folder as the PDF viewer). Screenshots and recording are blocked while it is open, like the PDF.
 * Uses the platform VideoView / MediaPlayer (no extra library).
 */
@Composable
fun MaterialMediaScreen(container: AppContainer, fileName: String, title: String, coverUrl: String?, onBack: () -> Unit) {
    val context = LocalContext.current
    DisposableEffect(context) {
        val window = (context as? Activity)?.window
        val hadSecure = window != null && (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { if (window != null && !hadSecure) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
    val file = remember(fileName) { File(File(context.cacheDir, "materials"), File(fileName).name) }
    val isVideo = file.extension.equals("mp4", ignoreCase = true)
    Column(Modifier.fillMaxSize()) {
        TtTopBar(title.ifBlank { stringResource(R.string.material_media_title) }, onBack = onBack)
        when {
            !file.isFile -> ErrorView(stringResource(R.string.media_open_failed), offline = false, onRetry = onBack)
            isVideo -> VideoPlayer(file)
            else -> AudioPlayer(container, file, title, coverUrl)
        }
    }
}

@Composable
private fun VideoPlayer(file: File) {
    val label = stringResource(R.string.media_video_cd)
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState())) {
        ContentWidth {
            Column(Modifier.fillMaxWidth().padding(TtSpacing.screen), verticalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.inverseSurface)) {
                    AndroidView(
                        factory = { ctx ->
                            VideoView(ctx).apply {
                                val controller = MediaController(ctx)
                                controller.setAnchorView(this)
                                setMediaController(controller)
                                setVideoURI(Uri.fromFile(file))
                                setOnPreparedListener { start() }
                                contentDescription = label
                            }
                        },
                        onRelease = { it.stopPlayback() },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Text(stringResource(R.string.media_video_hint), style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText)
            }
        }
    }
}

@Composable
private fun AudioPlayer(container: AppContainer, file: File, title: String, coverUrl: String?) {
    val player = remember(file) { runCatching { MediaPlayer().apply { setDataSource(file.path); prepare() } }.getOrNull() }
    DisposableEffect(player) { onDispose { player?.release() } }
    if (player == null) {
        ErrorView(stringResource(R.string.media_open_failed), offline = false, onRetry = {})
        return
    }
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    val duration = remember(player) { player.duration.coerceAtLeast(1) }
    LaunchedEffect(player) {
        player.setOnCompletionListener { playing = false; position = duration }
        player.start(); playing = true
        while (true) { if (!dragging) position = runCatching { player.currentPosition }.getOrDefault(position); delay(250) }
    }
    val cover by produceState<Bitmap?>(null, coverUrl) { value = coverUrl?.let { container.publicMedia.image(it) } }
    val stateLabel = stringResource(if (playing) R.string.media_playing else R.string.media_paused)
    val positionLabel = stringResource(R.string.media_position)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        ContentWidth {
            Column(Modifier.fillMaxWidth().padding(TtSpacing.screen), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(TtSpacing.s4)) {
                Box(
                    Modifier.widthIn(max = 360.dp).fillMaxWidth().aspectRatio(4f / 3f).clip(MaterialTheme.shapes.extraLarge)
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    cover?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                }
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Slider(
                    value = if (dragging) dragValue else position.toFloat() / duration,
                    onValueChange = { dragging = true; dragValue = it },
                    onValueChangeFinished = { player.seekTo((dragValue * duration).toInt()); position = (dragValue * duration).toInt(); dragging = false },
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = positionLabel },
                )
                Row(Modifier.fillMaxWidth()) {
                    Text(formatMs(position), style = MaterialTheme.typography.labelMedium, color = TtTheme.colors.mutedText, modifier = Modifier.weight(1f))
                    Text(formatMs(duration), style = MaterialTheme.typography.labelMedium, color = TtTheme.colors.mutedText)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s4), verticalAlignment = Alignment.CenterVertically) {
                    FilledIconButton(
                        onClick = { player.seekTo(0); position = 0; if (!playing) { player.start(); playing = true } },
                        modifier = Modifier.size(56.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer),
                    ) { Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.media_restart)) }
                    FilledIconButton(
                        onClick = { if (playing) { player.pause(); playing = false } else { if (position >= duration) player.seekTo(0); player.start(); playing = true } },
                        modifier = Modifier.size(80.dp).semantics { stateDescription = stateLabel },
                        shape = CircleShape,
                    ) {
                        if (playing) PauseGlyph() else Icon(Icons.Filled.PlayArrow, contentDescription = stringResource(R.string.media_play), modifier = Modifier.size(44.dp))
                    }
                }
                Text(stringResource(R.string.media_audio_hint), style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText)
            }
        }
    }
}

/** Two bars (core icons have no pause glyph). */
@Composable
private fun PauseGlyph() {
    val cd = stringResource(R.string.media_pause)
    Row(Modifier.semantics { contentDescription = cd }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(2) { Box(Modifier.size(width = 10.dp, height = 32.dp).background(MaterialTheme.colorScheme.onPrimary, MaterialTheme.shapes.small)) }
    }
}

private fun formatMs(ms: Int): String {
    val s = ms / 1000
    return "%d:%02d".format(s / 60, s % 60)
}
