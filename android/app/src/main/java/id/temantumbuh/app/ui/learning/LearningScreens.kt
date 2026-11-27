package id.temantumbuh.app.ui.learning

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.temantumbuh.app.AppContainer
import id.temantumbuh.app.R
import id.temantumbuh.app.domain.formatDateTime
import id.temantumbuh.app.domain.formatDuration
import id.temantumbuh.app.domain.learning.LearningItem
import id.temantumbuh.app.domain.model.Category
import id.temantumbuh.app.domain.navigation.Routes
import id.temantumbuh.app.domain.tts.TtsAvailability
import id.temantumbuh.app.domain.tts.TtsDecision
import id.temantumbuh.app.ui.common.LoaderViewModel
import id.temantumbuh.app.ui.common.UiState
import id.temantumbuh.app.ui.common.adaptiveColumns
import id.temantumbuh.app.ui.components.*
import id.temantumbuh.app.ui.home.learningTileColor
import id.temantumbuh.app.ui.theme.*

// ---------------------------------------------------------------- hub

@Composable
fun LearningHubScreen(container: AppContainer, navigate: (String) -> Unit) {
    val vm = viewModel { LoaderViewModel { container.learningRepository.categories() } }
    val state by vm.state.collectAsStateWithLifecycle()
    var simInfo by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        TtTopBar("Belajar")
        when (val s = state) {
            UiState.Loading -> SkeletonList(count = 4)
            is UiState.Error -> ErrorView(s.message, s.offline, { vm.reload() })
            is UiState.Success -> {
                if (s.data.fromCache) OfflineBanner()
                // Categories come from the server (cached in Room); simulation tiles always carry the badge.
                val categories: List<Category> = s.data.data.filter { it.code != null }
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val cols = adaptiveColumns(
                        (maxWidth - TtSpacing.learningScreen * 2).value, TtSize.learningTileMinWidth.value, TtSpacing.cardGap.value,
                        LocalDensity.current.fontScale,
                    )
                    LazyVerticalGrid(
                        GridCells.Fixed(cols),
                        contentPadding = PaddingValues(TtSpacing.learningScreen),
                        horizontalArrangement = Arrangement.spacedBy(TtSpacing.cardGap),
                        verticalArrangement = Arrangement.spacedBy(TtSpacing.cardGap),
                    ) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Column {
                                Text("Mau belajar apa hari ini?", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
                                Text(
                                    "Pilih kegiatan, lalu temani si kecil mengikutinya. Ayah/Bunda yang memegang ponselnya.",
                                    style = MaterialTheme.typography.bodyLarge, color = TtTheme.colors.mutedText,
                                )
                            }
                        }
                        if (categories.isEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) { EmptyView("Belum ada kategori belajar.", description = "Coba lagi nanti, ya.") }
                        }
                        items(categories, key = { it.id }) { cat ->
                            LearningTile(
                                cat.name, categoryGlyph(cat.code), categoryHint(cat.code), learningTileColor(categories.indexOf(cat)),
                            ) { navigate(Routes.learning(cat.code!!)) }
                        }
                        item(span = { GridItemSpan(maxLineSpan) }, key = "sim-header") {
                            Column(Modifier.padding(top = TtSpacing.s3)) {
                                SectionTitle("Latihan dengan kamera")
                                Text(
                                    "Kamera hanya untuk pratinjau. Hasilnya simulasi, bukan AI sungguhan.",
                                    style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText,
                                )
                                SimulationBadgeButton(onClick = { simInfo = true })
                            }
                        }
                        item(key = "sim-object") {
                            LearningTile("Tebak Benda", "🔍", "Mode demo", TtTheme.colors.accentContainer, simulated = true) { navigate(Routes.OBJECT_SIM) }
                        }
                        // Gesture is deprecated (ADR 0008): kept and labelled as simulation until it is removed.
                        item(key = "sim-gesture") {
                            LearningTile("Gerakan Jari", "✋", "Mode demo", MaterialTheme.colorScheme.tertiaryContainer, simulated = true) { navigate(Routes.GESTURE) }
                        }
                        item(span = { GridItemSpan(maxLineSpan) }, key = "history") {
                            Box(Modifier.padding(top = TtSpacing.s3)) {
                                TtListGroup(null) {
                                    TtListRow("Riwayat Belajar", onClick = { navigate(Routes.HISTORY) }, icon = Icons.Filled.DateRange, description = "Lihat sesi yang sudah dilakukan")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (simInfo) SimulationInfoSheet(onDismiss = { simInfo = false })
}

@Composable
private fun LearningTile(label: String, glyph: String, hint: String, color: Color, simulated: Boolean = false, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = color, contentColor = MaterialTheme.colorScheme.onSurface),
        modifier = Modifier.fillMaxWidth().heightIn(min = TtSize.learningTileMin)
            .semantics(mergeDescendants = true) { contentDescription = "$label, $hint" },
    ) {
        Column(Modifier.fillMaxWidth().padding(TtSpacing.s4), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
            Text(glyph, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.clearAndSetSemantics { })
            Text(label, style = MaterialTheme.typography.titleLarge)
            Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (simulated) SimulationBadge()
        }
    }
}

// ---------------------------------------------------------------- player

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LearningScreen(container: AppContainer, category: String, onExit: () -> Unit, onFinished: (String) -> Unit) {
    val vm = viewModel(key = "learn-$category") { LearningViewModel(category, container.learningRepository, container.preferences) }
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val tts = remember { TtsController(context) }
    DisposableEffect(Unit) { onDispose { tts.shutdown() } }
    val availability by tts.availability.collectAsStateWithLifecycle()
    var muted by rememberSaveable { mutableStateOf(false) }
    var slow by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(s.language) { tts.setLanguage(s.language) }
    LaunchedEffect(slow) { tts.setRate(if (slow) 0.7f else 0.9f) }
    LaunchedEffect(s.current?.id, s.language, availability) {
        s.current?.let { if (!muted) tts.speak(it.speech) }
    }
    LaunchedEffect(s.finishedSessionId) {
        s.finishedSessionId?.let { if (it.isEmpty()) onExit() else onFinished(it) }
    }

    Column(Modifier.fillMaxSize()) {
        TtTopBar(categoryLabel(category), onBack = onExit, actions = {
            TextButton(
                onClick = vm::toggleLanguage,
                modifier = Modifier.heightIn(min = TtSize.minTouch).semantics {
                    contentDescription = "Bahasa: ${languageName(s.language)}. ${languageToggleLabel(s.language)}"
                },
            ) { Text(if (s.language == "id") "ID → EN" else "EN → ID", style = MaterialTheme.typography.labelLarge) }
        })
        when (val st = s.contents) {
            UiState.Loading -> LoadingView()
            is UiState.Error -> ErrorView(st.message, st.offline, vm::load)
            is UiState.Success -> {
                if (st.offline) OfflineBanner()
                val item = s.current
                if (st.data.isEmpty() || item == null) {
                    // Scrollable: in landscape with a large font the empty state is taller than the screen.
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        EmptyView("Belum ada konten untuk kategori ini.", description = "Coba kategori lain dulu, ya.", actionLabel = "Kembali", onAction = onExit)
                    }
                } else {
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(TtSpacing.learningScreen),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(TtSpacing.s4),
                    ) {
                        Column(Modifier.widthIn(max = TtSize.contentMaxWidth), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                            TtBanner("Tips: ${parentHint(category)}", BadgeTone.INFO)
                            TtsDecision.notice(availability)?.let { TtBanner(it, BadgeTone.WARNING, live = true) }
                            if (s.trackingUnavailable) TtBanner("Progres sesi belum tersimpan saat ini. Belajar tetap bisa dilanjutkan.", BadgeTone.NEUTRAL, live = true)
                        }
                        LearningCard(item)
                        AudioControls(
                            ready = availability == TtsAvailability.Ready,
                            muted = muted, slow = slow,
                            onPlay = { if (tts.speak(item.speech)) vm.audioPlayed() },
                            onMuted = { muted = it; if (it) tts.stop() },
                            onSlow = { slow = it },
                        )
                        if (category == "NUMBER") {
                            Text("Berapa jumlahnya?", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(TtSpacing.s3),
                            ) {
                                vm.choicesFor(item).forEach { choice ->
                                    OutlinedButton(
                                        onClick = { vm.answer(choice) },
                                        modifier = Modifier.sizeIn(minWidth = TtSize.learningChoice, minHeight = TtSize.learningChoice)
                                            .semantics { contentDescription = "Jawaban $choice" },
                                        shape = MaterialTheme.shapes.large,
                                        border = androidx.compose.foundation.BorderStroke(TtBorderWidth.strong, MaterialTheme.colorScheme.primary),
                                        contentPadding = PaddingValues(TtSpacing.s2),
                                    ) { Text(choice, style = TtLearningType.choice) }
                                }
                            }
                        } else {
                            TtPrimaryButton(
                                "Sudah bisa!", onClick = vm::markCompleted, leadingIcon = Icons.Filled.Check,
                                modifier = Modifier.widthIn(max = TtSize.formMaxWidth).fillMaxWidth().heightIn(min = TtSize.learningControl),
                            )
                        }
                        FeedbackText(s.feedback)
                        ProgressRow(s.index, s.items.size, onPrev = { vm.go(-1) }, onNext = { vm.go(1) })
                        TtSecondaryButton(
                            "Selesai belajar", onClick = vm::finish, loading = s.finishing,
                            modifier = Modifier.widthIn(max = TtSize.formMaxWidth).fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

/** Play / auto-sound / slow controls: 64dp each with a visible label (not icon-only). */
@Composable
private fun AudioControls(ready: Boolean, muted: Boolean, slow: Boolean, onPlay: () -> Unit, onMuted: (Boolean) -> Unit, onSlow: (Boolean) -> Unit) {
    // Each control gets an equal share of the row (weight, not fill): without it the Row measured the
    // labels one after another, and from font scale 1.3 on a 320dp phone the third 64dp control was
    // squeezed (smaller touch target, clipped label).
    Row(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s5, Alignment.CenterHorizontally), verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
        LabeledControl("Putar suara", Modifier.weight(1f, fill = false)) {
            FilledIconButton(
                onClick = onPlay, enabled = ready, modifier = Modifier.size(TtSize.learningControl),
            ) { Icon(Icons.Filled.PlayArrow, contentDescription = if (ready) "Putar suara" else "Putar suara, belum tersedia", modifier = Modifier.size(TtIconSize.xl)) }
        }
        LabeledControl(if (muted) "Suara otomatis mati" else "Suara otomatis", Modifier.weight(1f, fill = false)) {
            FilledTonalIconToggleButton(
                checked = !muted, onCheckedChange = { on -> onMuted(!on) },
                modifier = Modifier.size(TtSize.learningControl).semantics { stateDescription = if (muted) "Mati" else "Nyala" },
            ) {
                Icon(
                    ImageVector.vectorResource(if (muted) R.drawable.ic_tt_volume_off else R.drawable.ic_tt_volume_up),
                    contentDescription = "Suara otomatis", modifier = Modifier.size(TtIconSize.xl),
                )
            }
        }
        LabeledControl(if (slow) "Pelan" else "Kecepatan normal", Modifier.weight(1f, fill = false)) {
            FilledTonalIconToggleButton(
                checked = slow, onCheckedChange = onSlow,
                modifier = Modifier.size(TtSize.learningControl).semantics { stateDescription = if (slow) "Pelan" else "Normal" },
            ) { Icon(ImageVector.vectorResource(R.drawable.ic_tt_slow), contentDescription = "Suara pelan", modifier = Modifier.size(TtIconSize.xl)) }
        }
    }
}

@Composable
private fun LabeledControl(label: String, modifier: Modifier = Modifier, control: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier.widthIn(min = TtSize.learningControl, max = TtSize.learningTileMinWidth)) {
        control()
        Spacer(Modifier.height(TtSpacing.s1))
        // The control itself carries the accessible name; the visible label is not read twice.
        Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, modifier = Modifier.clearAndSetSemantics { })
    }
}

@Composable
private fun ProgressRow(index: Int, size: Int, onPrev: () -> Unit, onNext: () -> Unit) {
    Column(Modifier.widthIn(max = TtSize.formMaxWidth).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        LinearProgressIndicator(
            progress = { progressFraction(index, size) },
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics { },
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )
        Spacer(Modifier.height(TtSpacing.s3))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TtSpacing.s4)) {
            FilledTonalIconButton(onClick = onPrev, enabled = index > 0, modifier = Modifier.size(TtSize.learningControl)) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Sebelumnya", modifier = Modifier.size(TtIconSize.xl))
            }
            Text(progressText(index, size), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            FilledTonalIconButton(onClick = onNext, enabled = index < size - 1, modifier = Modifier.size(TtSize.learningControl)) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Berikutnya", modifier = Modifier.size(TtIconSize.xl))
            }
        }
    }
}

@Composable
private fun LearningCard(item: LearningItem) {
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = TtElevation.level1),
        modifier = Modifier.widthIn(max = TtSize.contentMaxWidth).fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = listOf(item.glyph, item.word).filter { it.isNotBlank() }.joinToString(" ") },
    ) {
        Column(Modifier.fillMaxWidth().padding(TtSpacing.s6), horizontalAlignment = Alignment.CenterHorizontally) {
            if (item.glyph.isNotEmpty()) LearningGlyph(item.glyph)
            if (item.pictures.isNotEmpty()) Text(item.pictures, style = TtLearningType.picture, textAlign = TextAlign.Center)
            Text(item.word, style = TtLearningType.word, textAlign = TextAlign.Center)
            item.sentence?.let { Text(it, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center) }
        }
    }
}

/**
 * The big numeral / letter on one line: sized by [learningGlyphSizeDp] so it never wraps into two
 * "numbers" at large font scales or on narrow phones.
 */
@Composable
fun LearningGlyph(glyph: String, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        val sizeDp = learningGlyphSizeDp(maxWidth.value, glyph, density.fontScale)
        val fontSize = with(density) { sizeDp.dp.toSp() }
        val ratio = TtLearningType.glyph.lineHeight.value / TtLearningType.glyph.fontSize.value
        Text(
            glyph,
            style = TtLearningType.glyph.copy(fontSize = fontSize, lineHeight = fontSize * ratio),
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun FeedbackText(f: Feedback) {
    val (text, icon) = when (f) {
        Feedback.NONE -> return
        Feedback.CORRECT -> "Hebat! Jawabannya benar." to Icons.Filled.Star
        Feedback.TRY_AGAIN -> "Coba lagi, ya. Hitung pelan-pelan bersama." to Icons.Filled.Refresh
    }
    val correct = f == Feedback.CORRECT
    Surface(
        color = if (correct) TtTheme.colors.successContainer else MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = if (correct) TtTheme.colors.onSuccessContainer else MaterialTheme.colorScheme.onTertiaryContainer,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.widthIn(max = TtSize.contentMaxWidth),
    ) {
        Row(Modifier.padding(TtSpacing.s4).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(TtIconSize.lg))
            Spacer(Modifier.width(TtSpacing.s2))
            Text(text, style = MaterialTheme.typography.titleLarge)
        }
    }
}

// ---------------------------------------------------------------- summary / history

@Composable
fun SessionSummaryScreen(container: AppContainer, sessionId: String, onAgain: () -> Unit, onHome: () -> Unit) {
    val vm = viewModel(key = "session-$sessionId") { LoaderViewModel { container.learningRepository.session(sessionId) } }
    val state by vm.state.collectAsStateWithLifecycle()
    var simInfo by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        TtTopBar("Ringkasan Sesi", onBack = onHome)
        StateContent(state, onRetry = { vm.reload() }) { ses ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(TtSpacing.learningScreen),
                verticalArrangement = Arrangement.spacedBy(TtSpacing.s3),
            ) {
                TtCard(color = MaterialTheme.colorScheme.tertiaryContainer) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Star, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.size(TtIconSize.xl))
                        Spacer(Modifier.width(TtSpacing.s2))
                        Text("Sesi selesai!", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.semantics { heading() })
                    }
                    Spacer(Modifier.height(TtSpacing.s2))
                    Text(
                        "Terima kasih sudah menemani si kecil. Beri pujian untuk usahanya hari ini!",
                        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                    Spacer(Modifier.height(TtSpacing.s2))
                    Text("Durasi: ${formatDuration(ses.durationSeconds)}", color = MaterialTheme.colorScheme.onTertiaryContainer)
                    Text("Kategori: ${ses.categoryCodes.joinToString { categoryLabel(it) }.ifBlank { "-" }}", color = MaterialTheme.colorScheme.onTertiaryContainer)
                }
                TtCard {
                    SummaryRow(true, "Aktivitas selesai: ${ses.activitiesCompleted}")
                    SummaryRow(false, "Aktivitas dicoba: ${ses.activitiesAttempted}")
                    if (ses.simulatedEvents > 0) {
                        Spacer(Modifier.height(TtSpacing.s1))
                        Text("Latihan simulasi: ${ses.simulatedEvents}", style = MaterialTheme.typography.bodyLarge)
                        SimulationBadgeButton(onClick = { simInfo = true })
                    }
                }
                TtPrimaryButton("Belajar lagi", onClick = onAgain, modifier = Modifier.fillMaxWidth())
                TtSecondaryButton("Kembali ke Beranda", onClick = onHome, modifier = Modifier.fillMaxWidth())
            }
        }
    }
    if (simInfo) SimulationInfoSheet(onDismiss = { simInfo = false })
}

@Composable
private fun SummaryRow(done: Boolean, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = TtSpacing.s1)) {
        Icon(if (done) Icons.Filled.Check else Icons.Filled.Refresh, contentDescription = null, tint = if (done) TtTheme.colors.success else MaterialTheme.colorScheme.secondary)
        Spacer(Modifier.width(TtSpacing.s2)); Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun LearningHistoryScreen(container: AppContainer, onBack: () -> Unit, navigate: (String) -> Unit) {
    val vm = viewModel { LoaderViewModel { container.learningRepository.sessions() } }
    val state by vm.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        TtTopBar("Riwayat Belajar", onBack = onBack)
        when (val st = state) {
            UiState.Loading -> SkeletonList()
            is UiState.Error -> ErrorView(st.message, st.offline, { vm.reload() })
            is UiState.Success -> if (st.data.isEmpty()) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    EmptyView(
                        "Belum ada sesi belajar",
                        description = "Sesi yang sudah dilakukan bersama si kecil akan tercatat di sini.",
                        actionLabel = "Mulai belajar", onAction = { navigate(Routes.learning("NUMBER")) },
                    )
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(TtSpacing.screen), verticalArrangement = Arrangement.spacedBy(TtSpacing.cardGap)) {
                    items(st.data, key = { it.id }) { ses ->
                        TtCard(onClick = { navigate(Routes.summary(ses.id)) }) {
                            val sessionTitle = ses.categoryCodes.joinToString { categoryLabel(it) }.ifBlank { "Sesi belajar" }
                            if (ses.endedAt == null) TtTitleRow(sessionTitle) { TtBadge("Belum selesai", BadgeTone.WARNING) }
                            else Text(sessionTitle, style = MaterialTheme.typography.titleMedium)
                            Text(formatDateTime(ses.startedAt), style = MaterialTheme.typography.bodyMedium)
                            Text("${ses.activitiesCompleted} aktivitas selesai · ${formatDuration(ses.durationSeconds)}", color = TtTheme.colors.mutedText)
                        }
                    }
                }
            }
        }
    }
}
