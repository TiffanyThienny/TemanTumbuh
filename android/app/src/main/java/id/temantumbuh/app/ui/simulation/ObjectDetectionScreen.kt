package id.temantumbuh.app.ui.simulation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.CheckCircle
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.temantumbuh.app.domain.detection.ObjectGroup
import id.temantumbuh.app.domain.detection.ObjectGroups
import id.temantumbuh.app.ui.theme.TtTheme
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
        if (started) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                ContentWidth {
                    Column(
                        Modifier.fillMaxWidth().padding(TtSpacing.learningScreen),
                        verticalArrangement = Arrangement.spacedBy(TtSpacing.s3),
                    ) {
                        key(attempt) {
                            LiveDetectionSession(
                                resumed, sound, { sound = it }, Modifier.align(Alignment.CenterHorizontally),
                                onRetry = { attempt++ },
                            )
                        }
                        TtSecondaryButton(
                            stringResource(R.string.detection_stop), { started = false }, Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        } else {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                ContentWidth {
                    Column(
                        Modifier.fillMaxWidth().padding(TtSpacing.learningScreen),
                        verticalArrangement = Arrangement.spacedBy(TtSpacing.s4),
                    ) {
                        DetectionHero()
                        PictureSteps(
                            listOf(
                                Icons.Filled.Search to stringResource(R.string.detection_step_1),
                                Icons.Filled.CheckCircle to stringResource(R.string.detection_step_2),
                                Icons.Filled.Face to stringResource(R.string.detection_step_3),
                            ),
                        )
                        DetectableObjects(AppLocale.language)
                        TtTextButton(stringResource(R.string.detection_open_demo), onClick = onOpenDemo, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
            CameraStartBar(sound, { sound = it }, stringResource(R.string.detection_start)) { started = true }
        }
    }
}

/** Short header: one line on what happens, and the privacy promise. */
@Composable
private fun DetectionHero() {
    val cs = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.extraLarge, color = cs.primaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(TtSpacing.s4), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
            Box(Modifier.size(72.dp).background(cs.surface, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Search, contentDescription = null, tint = cs.primary, modifier = Modifier.size(40.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                Text(
                    stringResource(R.string.detection_hero_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                    color = cs.onPrimaryContainer, modifier = Modifier.semantics { heading() },
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Lock, contentDescription = null, tint = cs.onPrimaryContainer, modifier = Modifier.size(16.dp))
                    Text(
                        stringResource(R.string.detection_privacy_short), style = MaterialTheme.typography.bodySmall,
                        color = cs.onPrimaryContainer, modifier = Modifier.padding(start = TtSpacing.s1),
                    )
                }
            }
        }
    }
}

@StringRes
private fun groupName(g: ObjectGroup): Int = when (g) {
    ObjectGroup.PEOPLE_ANIMALS -> R.string.detection_group_people_animals
    ObjectGroup.FOOD -> R.string.detection_group_food
    ObjectGroup.KITCHEN -> R.string.detection_group_kitchen
    ObjectGroup.HOME -> R.string.detection_group_home
    ObjectGroup.ELECTRONICS -> R.string.detection_group_electronics
    ObjectGroup.TOYS_SPORTS -> R.string.detection_group_toys_sports
    ObjectGroup.BAGS_CLOTHES -> R.string.detection_group_bags
    ObjectGroup.VEHICLES_STREET -> R.string.detection_group_vehicles
}

/**
 * The exact list of what the camera can name (TT-041/TT-042): 8 picture tiles; a tap shows every object of the
 * group. One short line says that anything else is not recognised.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetectableObjects(language: String) {
    val groups = remember { ObjectGroups.grouped() }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
        Text(
            stringResource(R.string.detection_list_title, CocoLabels.all.size), style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() },
        )
        Text(stringResource(R.string.detection_list_limit_short), style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText)
        groups.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                row.forEach { (g, labels) ->
                    val title = stringResource(groupName(g))
                    val cd = stringResource(R.string.detection_group_expand_cd, title, labels.size)
                    Surface(
                        onClick = { open = g.name },
                        shape = MaterialTheme.shapes.large,
                        color = groupColor(g),
                        modifier = Modifier.weight(1f).semantics { contentDescription = cd },
                    ) {
                        Row(Modifier.padding(TtSpacing.s3), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(44.dp).background(MaterialTheme.colorScheme.surface, CircleShape), contentAlignment = Alignment.Center) {
                                ObjectGroupIcon(g, Modifier.size(30.dp))
                            }
                            Column(Modifier.weight(1f).padding(start = TtSpacing.s2)) {
                                Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 2)
                                Text(stringResource(R.string.detection_group_count, labels.size), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Text(stringResource(R.string.detection_list_tip_short), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
    }
    val g = groups.firstOrNull { it.first.name == open }
    if (g != null) {
        AlertDialog(
            onDismissRequest = { open = null },
            confirmButton = { TextButton(onClick = { open = null }) { Text(stringResource(R.string.action_close)) } },
            title = { Text(stringResource(groupName(g.first))) },
            text = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                    g.second.forEach { l ->
                        Text(
                            l.name(language), style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.background(groupColor(g.first), CircleShape).padding(horizontal = TtSpacing.s3, vertical = TtSpacing.s1),
                        )
                    }
                }
            },
        )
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
