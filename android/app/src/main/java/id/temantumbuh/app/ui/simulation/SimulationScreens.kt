package id.temantumbuh.app.ui.simulation

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import id.temantumbuh.app.domain.simulation.demoObject
import id.temantumbuh.app.ui.home.ObjectArt
import androidx.compose.material3.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.heading
import id.temantumbuh.app.ui.common.UiState
import androidx.compose.runtime.*
import id.temantumbuh.app.domain.AppLocale
import id.temantumbuh.app.ui.common.userMessage
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import id.temantumbuh.app.ui.common.startActivitySafely
import id.temantumbuh.app.ui.learning.LearningGlyph
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.temantumbuh.app.ui.theme.*
import id.temantumbuh.app.AppContainer
import id.temantumbuh.app.domain.learning.LearningItemMapper
import id.temantumbuh.app.domain.simulation.RecognitionOutcome
import id.temantumbuh.app.ui.components.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import id.temantumbuh.app.R
import id.temantumbuh.app.ui.common.asString

@Composable
fun GestureSimulationScreen(container: AppContainer, onBack: () -> Unit, onFinished: (String?) -> Unit) =
    SimulationScreen(container, SimulationKind.GESTURE, onBack, onFinished)

@Composable
fun ObjectSimulationScreen(container: AppContainer, onBack: () -> Unit, onFinished: (String?) -> Unit) =
    SimulationScreen(container, SimulationKind.OBJECT, onBack, onFinished)

@Composable
private fun SimulationScreen(container: AppContainer, kind: SimulationKind, onBack: () -> Unit, onFinished: (String?) -> Unit) {
    val vm = viewModel(key = "sim-$kind") {
        // Demo mode (ADR 0017): no learning session is POSTed (the write guard refuses it); the object
        // recognizer is the local simulated one (AppContainer). Outside demo mode nothing changes.
        SimulationViewModel(
            kind, container.simulationApi, container.gestureRecognizer, container.objectRecognizer,
            container.learningRepository.takeUnless { container.demo.enabled },
        )
    }
    val s by vm.state.collectAsStateWithLifecycle()
    val title = stringResource(if (kind == SimulationKind.GESTURE) R.string.sim_title_gesture else R.string.sim_title_object)
    var info by rememberSaveable { mutableStateOf(false) }
    val disclaimer = (s.config as? UiState.Success)?.data?.disclaimer

    Column(Modifier.fillMaxSize()) {
        TtTopBar(title, onBack = onBack, actions = {
            TtIconButton(Icons.Filled.Info, contentDescription = stringResource(R.string.sim_about), onClick = { info = true })
        })
        StateContent(s.config, onRetry = vm::load) { cfg ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(TtSpacing.learningScreen),
                verticalArrangement = Arrangement.spacedBy(TtSpacing.s4),
            ) {
                SimulationBadgeButton(onClick = { info = true })
                if (!s.enabled) {
                    TtBanner(stringResource(R.string.sim_disabled_admin), BadgeTone.NEUTRAL)
                    TtSecondaryButton(stringResource(R.string.action_back), onClick = onBack, modifier = Modifier.fillMaxWidth())
                    return@Column
                }
                Text(
                    stringResource(if (kind == SimulationKind.GESTURE) R.string.sim_intro_gesture else R.string.sim_intro_object),
                    style = MaterialTheme.typography.bodyLarge,
                )
                CameraPreviewWithPermission(Modifier.align(Alignment.CenterHorizontally))
                Text(
                    stringResource(R.string.sim_camera_note),
                    style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText,
                )
                Text(
                    stringResource(if (kind == SimulationKind.GESTURE) R.string.sim_question_gesture else R.string.sim_question_object),
                    style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() },
                )
                val names = cfg.objectLabels.associate { it.label to (it.content?.let { c -> LearningItemMapper.map(c, AppLocale.language).word } ?: it.label) }
                if (kind == SimulationKind.OBJECT) ObjectChoices(s.labels, s.selected, names, vm::select)
                else LabelChips(s.labels, s.selected, kind, names, vm::select)
                TtPrimaryButton(
                    stringResource(R.string.sim_show_result),
                    onClick = vm::run,
                    enabled = s.selected != null,
                    loading = s.running,
                    modifier = Modifier.fillMaxWidth().heightIn(min = TtSize.captureButton),
                )
                if (s.selected == null && s.outcome == null) {
                    Text(stringResource(R.string.sim_pick_first), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
                }
                s.outcome?.let { OutcomeCard(it, kind, cfg.disclaimer, s.finishing, onInfo = { info = true }, onRetry = vm::reset, onNext = { vm.finish(onFinished) }) }
            }
        }
    }
    if (info) SimulationInfoSheet(onDismiss = { info = false }, disclaimer = disclaimer.orEmpty())
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LabelChips(labels: List<String>, selected: String?, kind: SimulationKind, names: Map<String, String>, onSelect: (String) -> Unit) {
    if (labels.isEmpty()) { TtBanner(stringResource(R.string.sim_no_choices_server), BadgeTone.NEUTRAL); return }
    FlowRow(
        Modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2),
        verticalArrangement = Arrangement.spacedBy(TtSpacing.s2),
    ) {
        labels.forEach { label ->
            TtChoiceChip(
                if (kind == SimulationKind.GESTURE) pluralStringResource(R.plurals.fingers, label.toIntOrNull() ?: 2, label) else names[label] ?: label,
                selected = selected == label,
                onClick = { onSelect(label) },
                large = true,
            )
        }
    }
}

@Composable
private fun OutcomeCard(outcome: RecognitionOutcome, kind: SimulationKind, disclaimer: String, finishing: Boolean, onInfo: () -> Unit, onRetry: () -> Unit, onNext: () -> Unit) {
    TtCard(color = MaterialTheme.colorScheme.surface) {
        SimulationBadgeButton(onClick = onInfo)
        Spacer(Modifier.height(TtSpacing.s2))
        Column(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
            when (outcome) {
                is RecognitionOutcome.Simulated -> if (kind == SimulationKind.OBJECT) {
                    val r = outcome.result
                    val obj = demoObject(r.label)
                    // TT-030 A2: the word in the app language first, the other language below it.
                    val en = AppLocale.language == "en"
                    val word = (if (en) obj?.wordEn ?: r.content?.wordEn else obj?.wordId ?: r.content?.wordId) ?: r.label
                    Text(stringResource(R.string.sim_result, word), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(TtSpacing.s2))
                    // Cartoon drawing, never the API emoji (TT-027 decision 1).
                    ObjectArt(r.label, Modifier.size(SimSize.resultArt))
                    Text(word, style = TtLearningType.word, textAlign = TextAlign.Center)
                    (if (en) obj?.wordId ?: r.content?.wordId else obj?.wordEn ?: r.content?.wordEn)?.takeIf { it != word }?.let {
                        Text(it, style = MaterialTheme.typography.titleMedium, color = TtTheme.colors.mutedText, textAlign = TextAlign.Center)
                    }
                    Spacer(Modifier.height(TtSpacing.s2))
                    Text(simulationDisclaimerText(r.disclaimer.ifBlank { disclaimer }).asString(), style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText, textAlign = TextAlign.Center)
                } else {
                    val r = outcome.result
                    val item = r.content?.let { LearningItemMapper.map(it, AppLocale.language) }
                    val fingers = (r.fingerCount ?: r.label).toString()
                    val label = if (kind == SimulationKind.GESTURE) pluralStringResource(R.plurals.fingers, fingers.toIntOrNull() ?: 2, fingers) else item?.word ?: r.label
                    Text(stringResource(R.string.sim_result, label), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                    item?.let {
                        if (it.glyph.isNotEmpty()) LearningGlyph(it.glyph)
                        if (it.pictures.isNotEmpty()) Text(it.pictures, style = TtLearningType.picture, textAlign = TextAlign.Center)
                        Text(it.word, style = TtLearningType.word, textAlign = TextAlign.Center)
                    }
                    Spacer(Modifier.height(TtSpacing.s2))
                    Text(simulationDisclaimerText(r.disclaimer.ifBlank { disclaimer }).asString(), style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText, textAlign = TextAlign.Center)
                }
                RecognitionOutcome.Disabled -> TtBanner(stringResource(R.string.sim_disabled), BadgeTone.NEUTRAL, live = true)
                is RecognitionOutcome.InvalidLabel -> TtBanner(stringResource(R.string.sim_invalid_label, outcome.label), BadgeTone.WARNING, live = true)
                is RecognitionOutcome.Failed -> ErrorBanner(outcome.error.userMessage)
            }
        }
        Spacer(Modifier.height(TtSpacing.s3))
        Row(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
            TtSecondaryButton(stringResource(R.string.action_retry), onClick = onRetry, modifier = Modifier.weight(1f), enabled = !finishing)
            TtPrimaryButton(stringResource(R.string.action_done), onClick = onNext, modifier = Modifier.weight(1f), loading = finishing)
        }
    }
}

/** Component-internal sizes of the simulation screen. */
private object SimSize {
    val resultArt = 120.dp
    val choiceArt = 56.dp
}

/**
 * Object answers as cartoon tiles (2 columns, each >= 48dp, one radio group): the parent picks what the
 * child showed. Labels without a drawing get the neutral drawn placeholder, never an emoji.
 */
@Composable
private fun ObjectChoices(labels: List<String>, selected: String?, names: Map<String, String>, onSelect: (String) -> Unit) {
    if (labels.isEmpty()) { TtBanner(stringResource(R.string.sim_no_choices), BadgeTone.NEUTRAL); return }
    val cs = MaterialTheme.colorScheme
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
        labels.chunked(2).forEach { row ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                row.forEach { label ->
                    val on = selected == label
                    val name = demoObject(label)?.wordId ?: names[label] ?: label
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = if (on) cs.secondaryContainer else cs.surface,
                        border = BorderStroke(if (on) TtBorderWidth.strong else TtBorderWidth.hairline, if (on) cs.primary else cs.outlineVariant),
                        modifier = Modifier.weight(1f).fillMaxHeight()
                            .selectable(selected = on, role = Role.RadioButton, onClick = { onSelect(label) })
                            .semantics(mergeDescendants = true) { contentDescription = name },
                    ) {
                        Row(Modifier.padding(TtSpacing.s2).heightIn(min = TtSize.minTouch), verticalAlignment = Alignment.CenterVertically) {
                            ObjectArt(label, Modifier.size(SimSize.choiceArt))
                            Spacer(Modifier.width(TtSpacing.s2))
                            Text(name, style = TtTypeA.rowTitle, modifier = Modifier.weight(1f))
                            if (on) Icon(Icons.Filled.Check, contentDescription = null, tint = cs.primary, modifier = Modifier.size(TtIconSize.md))
                        }
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** Camera box: at most 480dp wide and never taller (3:4) than 2/3 of the screen height; at least 200dp wide (pure, unit-tested). */
fun cameraBoxMaxWidthDp(screenHeightDp: Int): Float = (screenHeightDp * 0.5f).coerceIn(200f, 480f)

private enum class CamPermission { UNKNOWN, GRANTED, DENIED, PERMANENTLY_DENIED }

private fun Context.findActivity(): Activity? {
    var c = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}

/** Rationale → request → preview; denied and permanently denied ("Buka Pengaturan") states. */
@Composable
internal fun CameraPreviewWithPermission(
    modifier: Modifier = Modifier,
    simulated: Boolean = true,
    content: @Composable () -> Unit = { CameraPreview(Modifier.fillMaxSize()) },
) {
    val context = LocalContext.current
    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var permission by remember { mutableStateOf(if (granted) CamPermission.GRANTED else CamPermission.UNKNOWN) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        permission = when {
            ok -> CamPermission.GRANTED
            context.findActivity()?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) == true -> CamPermission.DENIED
            else -> CamPermission.PERMANENTLY_DENIED
        }
    }
    // Coming back from "Buka Pengaturan" (or any return to the app): pick up a permission granted meanwhile,
    // instead of keeping the "ditolak" message until the screen is reopened.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (allowed) permission = CamPermission.GRANTED
        else if (permission == CamPermission.GRANTED) permission = CamPermission.UNKNOWN
    }
    val hasCamera = context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)

    // Max width from the screen height: a full-width 3:4 box was taller than the screen on tablets and in
    // landscape, pushing the answer chips far below. Layout only; the camera binding is unchanged.
    val maxWidth = cameraBoxMaxWidthDp(LocalConfiguration.current.screenHeightDp).dp
    Box(
        modifier.widthIn(max = maxWidth).fillMaxWidth().aspectRatio(3f / 4f).clip(MaterialTheme.shapes.extraLarge)
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        when {
            !hasCamera -> CenterMessage(stringResource(if (simulated) R.string.camera_unavailable else R.string.detection_no_camera))
            permission == CamPermission.GRANTED -> content()
            permission == CamPermission.PERMANENTLY_DENIED -> CenterMessage(
                stringResource(if (simulated) R.string.camera_denied_permanent else R.string.detection_camera_settings),
                stringResource(R.string.open_settings),
            ) {
                if (!context.startActivitySafely(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))) {
                    context.startActivitySafely(Intent(Settings.ACTION_SETTINGS))
                }
            }
            permission == CamPermission.DENIED -> CenterMessage(
                stringResource(if (simulated) R.string.camera_denied else R.string.detection_camera_required),
                stringResource(R.string.allow_camera),
            ) {
                launcher.launch(Manifest.permission.CAMERA)
            }
            else -> CenterMessage(
                stringResource(if (simulated) R.string.camera_rationale else R.string.detection_camera_required),
                stringResource(R.string.allow_camera),
            ) {
                launcher.launch(Manifest.permission.CAMERA)
            }
        }
        if (simulated) SimulationBadge(Modifier.align(Alignment.TopCenter).padding(TtSpacing.s3))
    }
}

@Composable
internal fun CenterMessage(text: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(TtSpacing.s6),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(TtIconSize.xl))
        Spacer(Modifier.height(TtSpacing.s2))
        Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        if (action != null && onAction != null) {
            Spacer(Modifier.height(TtSpacing.s3))
            TtPrimaryButton(action, onClick = onAction)
        }
    }
}

/** Live preview only: binds just the Preview use case (no ImageAnalysis / ImageCapture). */
@Composable
private fun CameraPreview(modifier: Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var error by remember { mutableStateOf<Int?>(null) }
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }

    DisposableEffect(lifecycleOwner) {
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        var useCase: Preview? = null
        var disposed = false
        future.addListener({
            if (disposed) return@addListener
            try {
                provider = future.get()
                val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                useCase = preview
                val selector = if (provider!!.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                provider!!.bindToLifecycle(lifecycleOwner, selector, preview)
            } catch (e: Exception) {
                error = R.string.camera_open_failed
            }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            disposed = true
            useCase?.let { provider?.unbind(it) }
        }
    }
    if (error != null) CenterMessage(stringResource(error!!)) else AndroidView(factory = { previewView }, modifier = modifier)
}
