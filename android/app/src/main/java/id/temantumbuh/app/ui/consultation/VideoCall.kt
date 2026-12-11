package id.temantumbuh.app.ui.consultation

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Face
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import id.temantumbuh.app.R
import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.domain.model.ConsultationVideo
import id.temantumbuh.app.ui.common.UiText
import id.temantumbuh.app.ui.common.asString
import id.temantumbuh.app.ui.components.*
import id.temantumbuh.app.ui.theme.*
import io.livekit.android.LiveKit
import io.livekit.android.events.RoomEvent
import io.livekit.android.events.collect
import io.livekit.android.renderer.TextureViewRenderer
import io.livekit.android.room.Room
import io.livekit.android.room.track.Track
import io.livekit.android.room.track.VideoTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Phase of the in-app video call inside an ACTIVE consultation session (TT-048, ADR 0025). */
enum class VideoPhase { IDLE, CONNECTING, CONNECTED, FAILED }

data class VideoCallState(
    val phase: VideoPhase = VideoPhase.IDLE,
    val remote: VideoTrack? = null,
    val local: VideoTrack? = null,
    val micOn: Boolean = true,
    val camOn: Boolean = true,
    val error: UiText? = null,
    val otherLeft: Boolean = false,
)

/** Error text for a failed video start (pure; unit-tested). */
fun videoErrorText(e: Throwable): UiText = when {
    e is AppError.Offline -> UiText.res(R.string.video_error_offline)
    e is AppError.Api && e.code == "VIDEO_NOT_CONFIGURED" -> UiText.res(R.string.video_error_not_configured)
    e is AppError.Api && e.code == "VIDEO_UNAVAILABLE" -> UiText.res(R.string.video_error_unavailable)
    e is AppError.Api && e.code == "VIDEO_NOT_AVAILABLE" -> UiText.res(R.string.video_error_chat_only)
    e is AppError.Api && e.code == "SESSION_ENDED" -> UiText.res(R.string.video_error_session_ended)
    else -> UiText.res(R.string.video_error_connect)
}

/** True when the service of a booking includes a video call. */
fun isVideoChannel(channel: String?): Boolean = channel == "VIDEO_CALL" || channel == "BOTH"

/**
 * One LiveKit room connection. The token lives only in memory for [connect]; nothing is persisted. [close]
 * disconnects and releases the room; it is called when the panel leaves the composition (session ended,
 * app or screen left), so a call never outlives its session.
 */
class VideoCallController(private val appContext: Context, private val scope: CoroutineScope) {
    private val _state = MutableStateFlow(VideoCallState())
    val state: StateFlow<VideoCallState> = _state.asStateFlow()
    private var room: Room? = null
    private var events: Job? = null

    fun start(fetch: suspend () -> Result<ConsultationVideo>) {
        if (_state.value.phase == VideoPhase.CONNECTING || _state.value.phase == VideoPhase.CONNECTED) return
        _state.value = VideoCallState(phase = VideoPhase.CONNECTING)
        scope.launch {
            val video = fetch().getOrElse { e ->
                _state.value = VideoCallState(phase = VideoPhase.FAILED, error = videoErrorText(e))
                return@launch
            }
            val r = LiveKit.create(appContext)
            room = r
            events = scope.launch {
                r.events.collect { e ->
                    when (e) {
                        is RoomEvent.TrackSubscribed -> (e.track as? VideoTrack)?.let { t -> _state.update { it.copy(remote = t, otherLeft = false) } }
                        is RoomEvent.TrackUnsubscribed -> if (e.track == _state.value.remote) _state.update { it.copy(remote = null) }
                        is RoomEvent.ParticipantDisconnected -> _state.update { it.copy(remote = null, otherLeft = true) }
                        is RoomEvent.Disconnected -> _state.update { it.copy(phase = VideoPhase.IDLE, remote = null, local = null) }
                        else -> Unit
                    }
                }
            }
            runCatching {
                r.connect(video.url, video.token)
                r.localParticipant.setMicrophoneEnabled(true)
                r.localParticipant.setCameraEnabled(true)
            }.onFailure {
                close()
                _state.value = VideoCallState(phase = VideoPhase.FAILED, error = UiText.res(R.string.video_error_connect))
                return@launch
            }
            val local = r.localParticipant.getTrackPublication(Track.Source.CAMERA)?.track as? VideoTrack
            _state.update { it.copy(phase = VideoPhase.CONNECTED, local = local, micOn = true, camOn = true) }
        }
    }

    fun room(): Room? = room

    fun toggleMic() {
        val r = room ?: return
        val on = !_state.value.micOn
        scope.launch { runCatching { r.localParticipant.setMicrophoneEnabled(on) }.onSuccess { _state.update { it.copy(micOn = on) } } }
    }

    fun toggleCamera() {
        val r = room ?: return
        val on = !_state.value.camOn
        scope.launch {
            runCatching { r.localParticipant.setCameraEnabled(on) }.onSuccess {
                val local = if (on) r.localParticipant.getTrackPublication(Track.Source.CAMERA)?.track as? VideoTrack else null
                _state.update { it.copy(camOn = on, local = local) }
            }
        }
    }

    fun close() {
        events?.cancel()
        events = null
        room?.let { runCatching { it.disconnect() }; runCatching { it.release() } }
        room = null
        _state.update { it.copy(phase = if (it.phase == VideoPhase.FAILED) VideoPhase.FAILED else VideoPhase.IDLE, remote = null, local = null) }
    }
}

private object VideoSize {
    val panelHeight = 260.dp
    val selfWidth = 96.dp
    val selfHeight = 128.dp
}

/**
 * Video area at the top of an ACTIVE Video Call session. The camera and microphone permissions are asked only
 * when the parent taps "Mulai video call". Leaving the screen or the app ends the session (ADR 0019), which
 * removes this panel and closes the call.
 */
@Composable
fun VideoCallPanel(fetch: suspend () -> Result<ConsultationVideo>, teacherName: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val controller = remember { VideoCallController(context.applicationContext, scope) }
    DisposableEffect(controller) { onDispose { controller.close() } }
    val s by controller.state.collectAsState()
    var denied by remember { mutableStateOf(false) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.all { it }) { denied = false; controller.start(fetch) } else denied = true
    }
    val start = {
        val needed = listOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
            .filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
        if (needed.isEmpty()) controller.start(fetch) else permissions.launch(needed.toTypedArray())
    }
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = TtSpacing.s5, vertical = TtSpacing.s2), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
        when (s.phase) {
            VideoPhase.CONNECTED -> {
                Box(
                    Modifier.fillMaxWidth().height(VideoSize.panelHeight).clip(MaterialTheme.shapes.large).background(TtIllustration.ink),
                ) {
                    val remote = s.remote
                    if (remote != null) {
                        TrackView(controller, remote, mirror = false, Modifier.fillMaxSize()
                            .semantics { contentDescription = context.getString(R.string.video_remote_cd, teacherName) })
                    } else {
                        Column(Modifier.align(Alignment.Center).padding(TtSpacing.s4), horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Filled.Face, contentDescription = null, tint = TtIllustration.cream, modifier = Modifier.size(TtIconSize.md * 2))
                            Text(
                                stringResource(if (s.otherLeft) R.string.video_other_left else R.string.video_waiting, teacherName),
                                style = MaterialTheme.typography.bodyMedium, color = TtIllustration.cream,
                            )
                        }
                    }
                    val local = s.local
                    if (local != null) {
                        TrackView(controller, local, mirror = true,
                            Modifier.align(Alignment.BottomEnd).padding(TtSpacing.s2).size(VideoSize.selfWidth, VideoSize.selfHeight).clip(MaterialTheme.shapes.medium))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2), verticalAlignment = Alignment.CenterVertically) {
                    TtSecondaryButton(stringResource(if (s.micOn) R.string.video_mic_off else R.string.video_mic_on), onClick = controller::toggleMic, modifier = Modifier.weight(1f))
                    TtSecondaryButton(stringResource(if (s.camOn) R.string.video_cam_off else R.string.video_cam_on), onClick = controller::toggleCamera, modifier = Modifier.weight(1f))
                    IconButton(
                        onClick = controller::close,
                        colors = IconButtonDefaults.iconButtonColors(containerColor = cs.errorContainer, contentColor = cs.onErrorContainer),
                        modifier = Modifier.size(TtSize.minTouch).clip(CircleShape),
                    ) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.video_hang_up)) }
                }
            }
            else -> {
                TtPrimaryButton(
                    stringResource(R.string.video_start), onClick = start, modifier = Modifier.fillMaxWidth(),
                    loading = s.phase == VideoPhase.CONNECTING,
                )
                Text(stringResource(R.string.video_note), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
                if (denied) TtBanner(stringResource(R.string.video_permission_denied), BadgeTone.WARNING, live = true)
                s.error?.let { TtBanner(it.asString(), BadgeTone.WARNING, live = true) }
            }
        }
    }
}

/** Renders one LiveKit video track; the renderer is detached and released when it leaves the composition. */
@Composable
private fun TrackView(controller: VideoCallController, track: VideoTrack, mirror: Boolean, modifier: Modifier) {
    val room = controller.room() ?: return
    var renderer by remember { mutableStateOf<TextureViewRenderer?>(null) }
    DisposableEffect(track, renderer) {
        val r = renderer
        if (r != null) track.addRenderer(r)
        onDispose { if (r != null) runCatching { track.removeRenderer(r) } }
    }
    DisposableEffect(Unit) { onDispose { renderer?.let { runCatching { it.release() } } } }
    AndroidView(
        factory = { ctx ->
            TextureViewRenderer(ctx).also {
                room.initVideoRenderer(it)
                it.setMirror(mirror)
                renderer = it
            }
        },
        modifier = modifier,
    )
}
