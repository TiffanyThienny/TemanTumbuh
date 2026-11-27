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
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.heading
import id.temantumbuh.app.ui.common.UiState
import androidx.compose.runtime.*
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

@Composable
fun GestureSimulationScreen(container: AppContainer, onBack: () -> Unit, onFinished: (String?) -> Unit) =
    SimulationScreen(container, SimulationKind.GESTURE, onBack, onFinished)

@Composable
fun ObjectSimulationScreen(container: AppContainer, onBack: () -> Unit, onFinished: (String?) -> Unit) =
    SimulationScreen(container, SimulationKind.OBJECT, onBack, onFinished)

@Composable
private fun SimulationScreen(container: AppContainer, kind: SimulationKind, onBack: () -> Unit, onFinished: (String?) -> Unit) {
    val vm = viewModel(key = "sim-$kind") {
        SimulationViewModel(kind, container.simulationApi, container.gestureRecognizer, container.objectRecognizer, container.learningRepository)
    }
    val s by vm.state.collectAsStateWithLifecycle()
    val title = if (kind == SimulationKind.GESTURE) "Gerakan Jari (Simulasi)" else "Tebak Benda (Simulasi)"
    var info by rememberSaveable { mutableStateOf(false) }
    val disclaimer = (s.config as? UiState.Success)?.data?.disclaimer

    Column(Modifier.fillMaxSize()) {
        TtTopBar(title, onBack = onBack, actions = {
            TtIconButton(Icons.Filled.Info, contentDescription = "Tentang mode simulasi", onClick = { info = true })
        })
        StateContent(s.config, onRetry = vm::load) { cfg ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(TtSpacing.learningScreen),
                verticalArrangement = Arrangement.spacedBy(TtSpacing.s4),
            ) {
                SimulationBadgeButton(onClick = { info = true })
                if (!s.enabled) {
                    TtBanner("Simulasi ini sedang dinonaktifkan oleh admin. Coba kegiatan belajar lainnya dulu, ya.", BadgeTone.NEUTRAL)
                    TtSecondaryButton("Kembali", onClick = onBack, modifier = Modifier.fillMaxWidth())
                    return@Column
                }
                Text(
                    if (kind == SimulationKind.GESTURE) "Ajak si kecil menunjukkan jari ke kamera, lalu Ayah/Bunda memilih jumlahnya."
                    else "Ajak si kecil menunjukkan sebuah benda, lalu Ayah/Bunda memilih namanya.",
                    style = MaterialTheme.typography.bodyLarge,
                )
                CameraPreviewWithPermission(Modifier.align(Alignment.CenterHorizontally))
                Text(
                    "Mode Demo: kamera hanya menampilkan pratinjau. Tidak ada gambar yang dianalisis, disimpan, atau dikirim.",
                    style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText,
                )
                Text(
                    if (kind == SimulationKind.GESTURE) "Berapa jari yang ditunjukkan?" else "Benda apa yang ditunjukkan?",
                    style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() },
                )
                LabelChips(s.labels, s.selected, kind, cfg.objectLabels.associate { it.label to (it.content?.let { c -> LearningItemMapper.map(c, "id").word } ?: it.label) }, vm::select)
                TtPrimaryButton(
                    "Lihat Hasil Simulasi",
                    onClick = vm::run,
                    enabled = s.selected != null,
                    loading = s.running,
                    modifier = Modifier.fillMaxWidth().heightIn(min = TtSize.captureButton),
                )
                if (s.selected == null && s.outcome == null) {
                    Text("Pilih salah satu jawaban dulu.", style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
                }
                s.outcome?.let { OutcomeCard(it, kind, cfg.disclaimer, s.finishing, onInfo = { info = true }, onRetry = vm::reset, onNext = { vm.finish(onFinished) }) }
            }
        }
    }
    if (info) SimulationInfoSheet(onDismiss = { info = false }, disclaimer = simulationDisclaimerText(disclaimer))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LabelChips(labels: List<String>, selected: String?, kind: SimulationKind, names: Map<String, String>, onSelect: (String) -> Unit) {
    if (labels.isEmpty()) { TtBanner("Belum ada pilihan jawaban dari server.", BadgeTone.NEUTRAL); return }
    FlowRow(
        Modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2),
        verticalArrangement = Arrangement.spacedBy(TtSpacing.s2),
    ) {
        labels.forEach { label ->
            TtChoiceChip(
                if (kind == SimulationKind.GESTURE) "$label jari" else names[label] ?: label,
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
                is RecognitionOutcome.Simulated -> {
                    val r = outcome.result
                    val item = r.content?.let { LearningItemMapper.map(it, "id") }
                    val label = if (kind == SimulationKind.GESTURE) "${r.fingerCount ?: r.label} jari" else item?.word ?: r.label
                    Text("Hasil simulasi: $label", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                    item?.let {
                        if (it.glyph.isNotEmpty()) LearningGlyph(it.glyph)
                        if (it.pictures.isNotEmpty()) Text(it.pictures, style = TtLearningType.picture, textAlign = TextAlign.Center)
                        Text(it.word, style = TtLearningType.word, textAlign = TextAlign.Center)
                    }
                    Spacer(Modifier.height(TtSpacing.s2))
                    Text(simulationDisclaimerText(r.disclaimer.ifBlank { disclaimer }), style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText, textAlign = TextAlign.Center)
                }
                RecognitionOutcome.Disabled -> TtBanner("Simulasi sedang dinonaktifkan.", BadgeTone.NEUTRAL, live = true)
                is RecognitionOutcome.InvalidLabel -> TtBanner("Pilihan \"${outcome.label}\" tidak tersedia. Pilih jawaban lain, ya.", BadgeTone.WARNING, live = true)
                is RecognitionOutcome.Failed -> ErrorBanner(outcome.error.message ?: "Terjadi kesalahan. Coba lagi, ya.")
            }
        }
        Spacer(Modifier.height(TtSpacing.s3))
        Row(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
            TtSecondaryButton("Coba Lagi", onClick = onRetry, modifier = Modifier.weight(1f), enabled = !finishing)
            TtPrimaryButton("Selesai", onClick = onNext, modifier = Modifier.weight(1f), loading = finishing)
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
private fun CameraPreviewWithPermission(modifier: Modifier = Modifier) {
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
        if (permission != CamPermission.GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        ) permission = CamPermission.GRANTED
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
            !hasCamera -> CenterMessage("Kamera tidak tersedia. Kamu tetap bisa memilih jawaban di bawah.")
            permission == CamPermission.GRANTED -> CameraPreview(Modifier.fillMaxSize())
            permission == CamPermission.PERMANENTLY_DENIED -> CenterMessage("Izin kamera ditolak. Aktifkan di Pengaturan untuk melihat pratinjau.", "Buka Pengaturan") {
                if (!context.startActivitySafely(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))) {
                    context.startActivitySafely(Intent(Settings.ACTION_SETTINGS))
                }
            }
            permission == CamPermission.DENIED -> CenterMessage("Tanpa izin kamera, pratinjau tidak tampil. Simulasi tetap bisa dipakai.", "Izinkan Kamera") {
                launcher.launch(Manifest.permission.CAMERA)
            }
            else -> CenterMessage("Kamera dipakai hanya untuk pratinjau langsung. Tidak ada foto yang disimpan atau dikirim.", "Izinkan Kamera") {
                launcher.launch(Manifest.permission.CAMERA)
            }
        }
        SimulationBadge(Modifier.align(Alignment.TopCenter).padding(TtSpacing.s3))
    }
}

@Composable
private fun CenterMessage(text: String, action: String? = null, onAction: (() -> Unit)? = null) {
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
    var error by remember { mutableStateOf<String?>(null) }
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }

    DisposableEffect(lifecycleOwner) {
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        future.addListener({
            try {
                provider = future.get()
                val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                val selector = if (provider!!.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                provider!!.unbindAll()
                provider!!.bindToLifecycle(lifecycleOwner, selector, preview)
            } catch (e: Exception) {
                error = "Kamera tidak dapat dibuka."
            }
        }, ContextCompat.getMainExecutor(context))
        onDispose { provider?.unbindAll() }
    }
    if (error != null) CenterMessage(error!!) else AndroidView(factory = { previewView }, modifier = modifier)
}
