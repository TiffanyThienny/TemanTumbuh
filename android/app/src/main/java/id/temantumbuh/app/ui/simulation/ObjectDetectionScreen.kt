package id.temantumbuh.app.ui.simulation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.temantumbuh.app.R
import id.temantumbuh.app.domain.AppLocale
import id.temantumbuh.app.domain.detection.CocoLabel
import id.temantumbuh.app.domain.detection.CocoLabels
import id.temantumbuh.app.domain.detection.StableObjectAnnouncement
import id.temantumbuh.app.domain.detection.objectAnnouncement
import id.temantumbuh.app.domain.tts.TtsDecision
import id.temantumbuh.app.ui.common.asString
import id.temantumbuh.app.ui.components.BadgeTone
import id.temantumbuh.app.ui.components.ContentWidth
import id.temantumbuh.app.ui.components.TtBanner
import id.temantumbuh.app.ui.components.TtCard
import id.temantumbuh.app.ui.components.TtPrimaryButton
import id.temantumbuh.app.ui.components.TtSecondaryButton
import id.temantumbuh.app.ui.components.TtSwitchRow
import id.temantumbuh.app.ui.components.TtTextButton
import id.temantumbuh.app.ui.components.TtTopBar
import id.temantumbuh.app.ui.learning.TtsController
import id.temantumbuh.app.ui.theme.TtSpacing

@Composable
fun ObjectDetectionScreen(onBack: () -> Unit, onOpenDemo: () -> Unit) {
    // A recreation or a new visit starts without access to the camera.
    var started by remember { mutableStateOf(false) }
    var sound by rememberSaveable { mutableStateOf(true) }
    var attempt by remember { mutableIntStateOf(0) }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val resumed = lifecycle == Lifecycle.State.RESUMED

    BackHandler(enabled = started) {
        started = false
        onBack()
    }

    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(R.string.object_guess), onBack = {
            started = false
            onBack()
        })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            ContentWidth {
                Column(
                    Modifier.fillMaxWidth().padding(TtSpacing.learningScreen),
                    verticalArrangement = Arrangement.spacedBy(TtSpacing.s3),
                ) {
                    Text(stringResource(R.string.detection_intro), style = MaterialTheme.typography.bodyLarge)
                    if (started) {
                        key(attempt) {
                            LiveDetectionSession(
                                resumed, sound, { sound = it }, Modifier.align(Alignment.CenterHorizontally),
                                onRetry = { attempt++ },
                            )
                        }
                        TtSecondaryButton(
                            stringResource(R.string.detection_stop), { started = false }, Modifier.fillMaxWidth(),
                        )
                    } else {
                        TtSwitchRow(stringResource(R.string.detection_sound), sound, { sound = it })
                        TtPrimaryButton(
                            stringResource(R.string.detection_start), { started = true }, Modifier.fillMaxWidth(),
                        )
                        TtTextButton(stringResource(R.string.detection_open_demo), onClick = onOpenDemo)
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveDetectionSession(
    resumed: Boolean,
    sound: Boolean,
    onSoundChange: (Boolean) -> Unit,
    cameraModifier: Modifier,
    onRetry: () -> Unit,
) {
    val context = LocalContext.current
    val language = AppLocale.language
    // Keep the permission launcher present during system dialogs. Only the camera and speech are paused.
    val controller = if (resumed) remember(context) { TtsController(context) } else null
    val speech = remember(controller) { StableObjectAnnouncement() }
    var counts by remember(controller) { mutableStateOf<Map<CocoLabel, Int>?>(null) }
    var speechFailed by remember(controller) { mutableStateOf(false) }
    var error by remember(controller) { mutableStateOf<ObjectCameraError?>(null) }
    val availability = if (controller != null) controller.availability.collectAsStateWithLifecycle().value else null

    fun announce() {
        val pending = speech.pending ?: return
        if (!resumed || error != null || !sound || speechFailed || controller == null ||
            !TtsDecision.canSpeak(controller.availability.value)
        ) return
        if (controller.speak(objectAnnouncement(pending, language))) speech.spoken(pending)
        else speechFailed = true
    }

    DisposableEffect(controller) {
        onDispose { controller?.shutdown() }
    }
    LaunchedEffect(controller, language) { controller?.setLanguage(language) }
    LaunchedEffect(controller, availability, sound) {
        if (sound) announce() else controller?.stop()
    }

    CameraPreviewWithPermission(
        modifier = cameraModifier,
        simulated = false,
    ) {
        val cameraError = error
        when {
            cameraError != null -> CenterMessage(
                stringResource(if (cameraError == ObjectCameraError.CAMERA) R.string.camera_open_failed else R.string.detection_failed),
                stringResource(R.string.action_retry), onRetry,
            )
            resumed -> LiveObjectCamera(
                language = language,
                onFrame = { visible, time ->
                    counts = visible
                    speech.observe(visible, time)
                    announce()
                },
                onError = {
                    controller?.stop()
                    counts = null
                    error = it
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
    TtSwitchRow(
        stringResource(R.string.detection_sound), sound, { enabled ->
            if (!enabled) controller?.stop()
            speechFailed = false
            onSoundChange(enabled)
        },
    )
    if (sound) {
        val notice = if (speechFailed) stringResource(R.string.tts_engine_unavailable)
        else availability?.let { TtsDecision.notice(it)?.asString() }
        if (notice != null) TtBanner(notice, BadgeTone.WARNING, live = true)
    }
    counts?.let { visible ->
        TtCard {
            Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                Text(
                    stringResource(R.string.detection_counts),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() },
                )
                if (visible.isEmpty()) Text(stringResource(R.string.detection_empty))
                else CocoLabels.inModelOrder(visible).forEach { (label, count) ->
                    Text(stringResource(R.string.detection_count_row, count, label.name(language, count)))
                }
            }
        }
    }
}
