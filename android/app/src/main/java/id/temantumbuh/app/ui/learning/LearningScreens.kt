package id.temantumbuh.app.ui.learning

import id.temantumbuh.app.domain.pose.PoseId
import id.temantumbuh.app.ui.motion.DanceBuddy
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.temantumbuh.app.AppContainer
import id.temantumbuh.app.R
import id.temantumbuh.app.data.demo.DateSort
import id.temantumbuh.app.data.demo.LearningHistoryEntry
import id.temantumbuh.app.data.demo.ProgressStatus
import id.temantumbuh.app.domain.JAKARTA

import id.temantumbuh.app.domain.learning.LearningItem
import id.temantumbuh.app.domain.learning.nextItemKey
import id.temantumbuh.app.domain.learning.progressLabel
import id.temantumbuh.app.domain.model.LearningContent
import id.temantumbuh.app.domain.navigation.Routes
import id.temantumbuh.app.domain.parseInstant
import id.temantumbuh.app.domain.simulation.demoObject
import id.temantumbuh.app.domain.tts.TtsAvailability
import id.temantumbuh.app.domain.tts.TtsDecision
import id.temantumbuh.app.domain.tts.PlayButtonState
import id.temantumbuh.app.ui.common.LoaderViewModel
import id.temantumbuh.app.ui.common.UiState
import id.temantumbuh.app.ui.common.adaptiveColumns
import id.temantumbuh.app.ui.components.*
import id.temantumbuh.app.ui.home.CategoryArt
import id.temantumbuh.app.ui.home.CategoryMark
import id.temantumbuh.app.ui.home.CelebrationArt
import id.temantumbuh.app.ui.home.HomeArtSize
import id.temantumbuh.app.ui.home.ObjectArt
import id.temantumbuh.app.ui.home.categoryPalette
import id.temantumbuh.app.ui.home.homeCategoryColumns
import id.temantumbuh.app.ui.home.homeCategoryLabel
import id.temantumbuh.app.ui.theme.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import id.temantumbuh.app.ui.common.UiText
import id.temantumbuh.app.ui.common.asString

private val ID = Locale("id", "ID")

/** Component-internal sizes of the learning screens (not shared design tokens). */
private object LearnSize {
    val categoryArt = 72.dp
    val disc = 56.dp
    val discArt = 44.dp
    val ring = 3.dp
    val itemArt = 132.dp
    val countingArt = 48.dp
    val countingDot = 28.dp
    val playButton = 56.dp
    val pathLine = 4.dp
    val dateBlock = 46.dp
    /** Category mark of the compact Belajar rows. */
    val rowMark = 40.dp
    /** Category list (TT-047): hero drawing, progress bar and activity tiles. */
    val heroArtWidth = 80.dp
    val heroArtHeight = 48.dp
    val heroBar = 6.dp
    val tileBadge = 40.dp
    val tileBadgeArt = 32.dp
    val tileMini = 12.dp
    val tileCheck = 22.dp
    const val TILE_MAX_COUNT = 10
    /** Session summary (TT-032): celebration drawing, category mark and stat icon disc. */
    val celebrationWidth = 176.dp
    val celebrationHeight = 132.dp
    val summaryMark = 28.dp
    val statIcon = 36.dp
    /** Numeral above the counting pictures: smaller than the default glyph, so the drawing is the focus. */
    const val NUMBER_GLYPH = 84f
}

// ================================================================ Belajar hub (TT-030: compact list)

@Composable
fun LearningHubScreen(container: AppContainer, navigate: (String) -> Unit) {
    val vm = viewModel { LearningHubViewModel(container) }
    val s by vm.state.collectAsStateWithLifecycle()
    var infoCategory by rememberSaveable { mutableStateOf<Pair<String, String>?>(null) }
    // Coming back from a learning detail: show the new progress and history count.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshProgress() }

    Column(Modifier.fillMaxSize()) {
        when (val cats = s.categories) {
            UiState.Loading -> { HubHeader(s.childName); SkeletonList(count = 4) }
            is UiState.Error -> { HubHeader(s.childName); ErrorView(cats.message.asString(), cats.offline, vm::load) }
            is UiState.Success -> {
                if (s.offline) OfflineBanner()
                ContentWidth(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                            .padding(start = TtSpacing.learningScreen, end = TtSpacing.learningScreen, bottom = TtSpacing.s8),
                    ) {
                        HubHeader(s.childName, padded = false)
                        if (cats.data.isEmpty()) {
                            EmptyView(stringResource(R.string.learn_no_categories), description = stringResource(R.string.try_later), actionLabel = stringResource(R.string.action_retry), onAction = vm::load)
                            return@Column
                        }
                        Spacer(Modifier.height(TtSpacing.s3))
                        val validCats = cats.data.filter { it.code != null }
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val cols = homeCategoryColumns(maxWidth.value, TtSpacing.cardGap.value, LocalDensity.current.fontScale)
                            Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.cardGap)) {
                                validCats.chunked(cols).forEach { row ->
                                    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(TtSpacing.cardGap)) {
                                        row.forEach { c ->
                                            val code = c.code!!
                                            val name = shortCategoryName(code, c.name).asString()
                                            LearnCategoryCard(
                                                code = code,
                                                name = name,
                                                count = s.contents[code]?.size,
                                                failed = code in s.contentErrors,
                                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                                onOpen = { navigate(Routes.learnCategory(code)) },
                                                onInfo = { infoCategory = code to name },
                                            )
                                        }
                                        if (row.size < cols) repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                }
                            }
                        }
                        if (s.contentErrors.isNotEmpty()) {
                            Spacer(Modifier.height(TtSpacing.s2))
                            TtBanner(stringResource(R.string.learn_some_failed), BadgeTone.WARNING, actionLabel = stringResource(R.string.action_retry), onAction = vm::retryContents, live = true)
                        }
                        Spacer(Modifier.height(TtSpacing.s4))
                        TtRowGroup {
                            TtCompactRow(
                                stringResource(R.string.account_learning_history),
                                onClick = { navigate(Routes.HISTORY) },
                                meta = stringResource(R.string.learn_history_meta),
                                leading = {
                                    Box(Modifier.size(TtSize.avatar).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                                        Icon(painterResource(R.drawable.ic_tt_school), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    }
                                },
                                trailing = { s.historyCount?.let { Text(pluralStringResource(R.plurals.session_count, it, it), style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText) } },
                            )
                        }
                        Spacer(Modifier.height(TtSpacing.s5))
                        TtSectionLabel(stringResource(R.string.camera_practice))
                        Spacer(Modifier.height(TtSpacing.s2))
                        Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                            CameraPracticeCard(
                                title = stringResource(R.string.object_guess),
                                description = stringResource(R.string.object_guess_meta),
                                leading = { ObjectArt("ball", Modifier.size(TtSize.minTouch)) },
                                onClick = { navigate(Routes.OBJECT_CAMERA) },
                            )
                            // TT-035: separate feature, parent-taught objects (ADR 0021).
                            CameraPracticeCard(
                                title = stringResource(R.string.my_objects_title),
                                description = stringResource(R.string.my_objects_meta),
                                leading = { ObjectArt("bintang", Modifier.size(TtSize.minTouch)) },
                                onClick = { navigate(Routes.MY_OBJECTS) },
                            )
                            // TT-036: pose dance game (ADR 0022).
                            CameraPracticeCard(
                                title = stringResource(R.string.motion_title),
                                description = stringResource(R.string.motion_meta),
                                leading = { DanceBuddy(PoseId.STAR, Modifier.size(TtSize.minTouch)) },
                                onClick = { navigate(Routes.MOTION_GAME) },
                            )
                        }
                        // TT-037: tracing (ADR 0023).
                        Spacer(Modifier.height(TtSpacing.s5))
                        TtSectionLabel(stringResource(R.string.drawing_practice))
                        Spacer(Modifier.height(TtSpacing.s2))
                        CameraPracticeCard(
                            title = stringResource(R.string.tracing_title),
                            description = stringResource(R.string.tracing_meta),
                            leading = { ObjectArt("bintang", Modifier.size(TtSize.minTouch)) },
                            onClick = { navigate(Routes.TRACING) },
                        )
                    }
                }
            }
        }
    }

    infoCategory?.let { (code, name) ->
        AlertDialog(
            onDismissRequest = { infoCategory = null },
            title = { Text(name, style = TtTypeA.panelTitle, modifier = Modifier.semantics { heading() }) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                    Text(categoryGuide(code).asString(), style = MaterialTheme.typography.bodyMedium)
                    Text(categoryParentNote(code).asString(), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
                }
            },
            confirmButton = { TtTextButton(stringResource(R.string.action_understood), onClick = { infoCategory = null }) },
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = TtElevation.level0,
        )
    }
}

@Composable
private fun LearnCategoryCard(
    code: String,
    name: String,
    count: Int?,
    failed: Boolean,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
    onInfo: () -> Unit,
) {
    val palette = categoryPalette(code)
    val countText = if (failed && count == null) stringResource(R.string.not_loaded_yet) else categoryCountText(code, count).asString()
    val a11y = stringResource(R.string.comma_join, name, countText)
    Surface(
        onClick = onOpen,
        shape = MaterialTheme.shapes.large,
        color = palette.container.copy(alpha = HomeArtSize.TILE_TINT),
        border = BorderStroke(TtBorderWidth.hairline, palette.container),
        modifier = modifier,
    ) {
        Column(Modifier.padding(TtSpacing.s3)) {
            Box(Modifier.fillMaxWidth()) {
                CategoryArt(code, Modifier.fillMaxWidth().height(HomeArtSize.tileArtHeight).clearAndSetSemantics { })
                IconButton(
                    onClick = onInfo,
                    modifier = Modifier.align(Alignment.TopEnd).size(TtSize.minTouch),
                ) {
                    Icon(
                        Icons.Outlined.Info,
                        contentDescription = stringResource(R.string.about_x, name),
                        tint = palette.onContainer,
                    )
                }
            }
            Spacer(Modifier.height(TtSpacing.s2))
            Row(
                Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = a11y },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(start = TtSpacing.s1)) {
                    Text(name, style = TtTypeA.tileTitle, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(countText, style = MaterialTheme.typography.bodySmall, color = palette.onContainer, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                ArrowCircle()
            }
        }
    }
}

@Composable
private fun CameraPracticeCard(
    title: String,
    description: String,
    leading: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(TtBorderWidth.hairline, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(TtSpacing.s4),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3),
        ) {
            Box(
                Modifier.size(TtSize.minTouch + TtSpacing.s3).background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.medium),
                contentAlignment = Alignment.Center,
            ) { leading() }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                Text(title, style = TtTypeA.rowTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(description, style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = TtTheme.colors.mutedText)
        }
    }
}

@Composable
private fun HubHeader(childName: String?, padded: Boolean = true) {
    // TT-045: a small bird mascot beside the title (decorative), as in reference design 1.
    Row(
        Modifier.fillMaxWidth().padding(horizontal = if (padded) TtSpacing.learningScreen else TtSpacing.s0).padding(top = TtSpacing.s5, bottom = TtSpacing.s1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.learn_title), style = TtTypeA.screenTitle, modifier = Modifier.semantics { heading() })
            Text(
                stringResource(R.string.learn_subtitle, childLabel(childName).asString()),
                style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText,
            )
        }
        Spacer(Modifier.width(TtSpacing.s2))
        MascotBird(Modifier.size(KidArtSize.hubMascot))
    }
}

/** "Benda Sehari-hari" is long for a row: rows use the short in-app label, the category screen the server name. */
private fun shortCategoryName(code: String, serverName: String): UiText =
    categoryLabel(code).takeIf { it != UiText.raw(code) } ?: UiText.raw(serverName)

/**
 * Compact category row (TT-030): mark, name, item count and a chevron open the category's learning list; a
 * separate 48dp info button expands the description inline (closed by default).
 */
@Composable
private fun CategoryListRow(code: String, name: String, count: Int?, failed: Boolean, onOpen: () -> Unit) {
    var info by rememberSaveable(code) { mutableStateOf(false) }
    val countText = if (failed && count == null) stringResource(R.string.not_loaded_yet) else categoryCountText(code, count).asString()
    val rowA11y = stringResource(R.string.comma_join, name, countText)
    val infoState = stringResource(if (info) R.string.state_expanded else R.string.state_collapsed)
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier
                    .weight(1f)
                    .heightIn(min = TtSize.listItemMin)
                    .clickable(role = Role.Button, onClickLabel = stringResource(R.string.open_activity_list), onClick = onOpen)
                    .padding(start = TtSpacing.s4, top = TtSpacing.s2, bottom = TtSpacing.s2)
                    .clearAndSetSemantics { contentDescription = rowA11y },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CategoryMark(code, Modifier.size(LearnSize.rowMark))
                Spacer(Modifier.width(TtSpacing.s3))
                Column(Modifier.weight(1f)) {
                    Text(name, style = TtTypeA.rowTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(countText, style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = TtTheme.colors.mutedText)
            }
            IconButton(
                onClick = { info = !info },
                modifier = Modifier.size(TtSize.minTouch).semantics { stateDescription = infoState },
            ) {
                Icon(Icons.Outlined.Info, contentDescription = stringResource(R.string.about_x, name), tint = MaterialTheme.colorScheme.primary)
            }
        }
        if (info) {
            Column(
                Modifier.fillMaxWidth().padding(start = TtSpacing.s4, end = TtSpacing.s4, bottom = TtSpacing.s3),
                verticalArrangement = Arrangement.spacedBy(TtSpacing.s1),
            ) {
                Text(categoryGuide(code).asString(), style = MaterialTheme.typography.bodyMedium)
                Text(categoryParentNote(code).asString(), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
            }
        }
    }
}

/** "11 kegiatan · 0–10", "26 kegiatan · A–Z" (pure). */
fun categoryCountText(code: String, count: Int?): UiText {
    val base = count?.let { activityCount(it) } ?: categoryHint(code)
    return when (code) {
        "NUMBER" -> if (count != null && count > 0) UiText.res(R.string.count_range, base, "0–10") else base
        "LETTER" -> if (count != null && count > 0) UiText.res(R.string.count_range, base, "A–Z") else base
        else -> base
    }
}

// ================================================================ category learning list (TT-030)

/** One category's learning path (opened from the Belajar list): items, progress and "Mulai / Lanjutkan". */
@Composable
fun LearningCategoryScreen(container: AppContainer, code: String, onBack: () -> Unit, navigate: (String) -> Unit) {
    val vm = viewModel(key = "learn-category-$code") { LearningCategoryViewModel(container, code) }
    val s by vm.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshProgress() }

    Column(Modifier.fillMaxSize()) {
        TtTopBar(s.name ?: categoryLabel(code).asString(), onBack = onBack)
        when (val st = s.contents) {
            UiState.Loading -> SkeletonList(count = 5)
            is UiState.Error -> ErrorView(st.message.asString(), st.offline, vm::load)
            is UiState.Success -> {
                if (st.offline) OfflineBanner()
                val contents = st.data
                if (contents.isEmpty()) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        EmptyView(stringResource(R.string.category_empty), description = stringResource(R.string.category_empty_body), actionLabel = stringResource(R.string.action_back), onAction = onBack)
                    }
                    return@Column
                }
                val keys = contents.map { it.key.ifBlank { it.id } }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    ContentWidth {
                        CategoryHero(
                            code = code,
                            meta = stringResource(R.string.category_meta, categoryCountText(code, contents.size).asString(), childLabel(s.childName).asString()),
                            done = keys.count { s.statuses[it] == ProgressStatus.DONE },
                            total = keys.size,
                        )
                        LearningGrid(code, contents, s.statuses) { key -> navigate(Routes.learning(code, key)) }
                        if (code == "OBJECT") {
                            Text(
                                stringResource(R.string.detection_cartoon_note),
                                style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText,
                                modifier = Modifier.padding(horizontal = TtSpacing.learningScreen, vertical = TtSpacing.s2),
                            )
                        }
                    }
                }
                Column(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)
                        .padding(horizontal = TtSpacing.learningScreen, vertical = TtSpacing.s2),
                    verticalArrangement = Arrangement.spacedBy(TtSpacing.s1),
                ) {
                    val started = s.statuses.isNotEmpty()
                    TtPrimaryButton(
                        stringResource(if (started) R.string.continue_category else R.string.start_category, categoryLabel(code).asString()),
                        onClick = { navigate(Routes.learning(code, nextItemKey(keys, s.statuses))) },
                        modifier = Modifier.fillMaxWidth(), leadingIcon = Icons.Filled.PlayArrow,
                    )
                    if (code == "OBJECT") {
                        TtTextButton(stringResource(R.string.camera_practice), onClick = { navigate(Routes.OBJECT_CAMERA) }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}


/** Colour family of a tile, cycling through the four category palettes so the list reads playful (theme colours only). */
private val TILE_PALETTE_CODES = listOf("NUMBER", "LETTER", "VOCABULARY", "OBJECT")

/** Header card of a category list: the category drawing, "11 kegiatan · dampingi Nara" and the local progress. */
@Composable
private fun CategoryHero(code: String, meta: String, done: Int, total: Int) {
    val palette = categoryPalette(code)
    Surface(
        color = palette.container,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().padding(horizontal = TtSpacing.learningScreen, vertical = TtSpacing.s2),
    ) {
        Row(Modifier.padding(horizontal = TtSpacing.s3, vertical = TtSpacing.s2), verticalAlignment = Alignment.CenterVertically) {
            CategoryArt(code, Modifier.size(LearnSize.heroArtWidth, LearnSize.heroArtHeight).clearAndSetSemantics { })
            Spacer(Modifier.width(TtSpacing.s3))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                Text(meta, style = MaterialTheme.typography.bodySmall, color = palette.onContainer)
                Text(
                    stringResource(R.string.done_of_total, done, total),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = palette.onContainer,
                )
                LinearProgressIndicator(
                    progress = { if (total == 0) 0f else done.toFloat() / total },
                    modifier = Modifier.fillMaxWidth().height(LearnSize.heroBar).clearAndSetSemantics { },
                    color = palette.ink,
                    trackColor = MaterialTheme.colorScheme.surface,
                    strokeCap = StrokeCap.Round,
                    drawStopIndicator = {},
                )
            }
        }
    }
}

/**
 * Two-column grid of colourful activity tiles. Each tile is one touch target: a round badge with the numeral,
 * letter or cartoon, a small counting preview for numbers, the word, its sentence and the local status.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LearningGrid(code: String, items: List<LearningContent>, statuses: Map<String, ProgressStatus>, onOpen: (String) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = TtSpacing.learningScreen, vertical = TtSpacing.s1)) {
    // Compact tiles: three per row on phones, more on wide screens and fewer at large font scales.
    val fontScale = LocalDensity.current.fontScale
    val columns = ((maxWidth.value / (if (fontScale > 1.3f) 150f else 104f)).toInt()).coerceIn(2, 6)
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(TtSpacing.s2),
    ) {
        items.withIndex().chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                row.forEach { (i, content) ->
                    LearningTile(code, i, content, statuses[content.key.ifBlank { content.id }], onOpen, Modifier.weight(1f).fillMaxHeight())
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LearningTile(
    code: String,
    index: Int,
    content: LearningContent,
    status: ProgressStatus?,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val key = content.key.ifBlank { content.id }
    val palette = categoryPalette(TILE_PALETTE_CODES[index % TILE_PALETTE_CODES.size])
    val text = pathRowText(code, content.display, content.wordId, content.wordEn, content.sentenceId, demoObject(content.key)?.group)
    val subtitle = text.subtitle.asString()
    val label = progressLabel(status)?.let { stringResource(it) }
    val a11y = listOfNotNull(text.title, subtitle.takeIf { it.isNotBlank() }, label ?: stringResource(R.string.not_started)).joinToString(", ")
    val artKey = learningArtKey(code, content.key, content.wordId, content.wordEn)
    Surface(
        color = palette.container,
        shape = MaterialTheme.shapes.large,
        border = if (status == ProgressStatus.DONE) BorderStroke(TtBorderWidth.strong, TtTheme.colors.success) else null,
        modifier = modifier
            .heightIn(min = TtSize.minTouch)
            .clip(MaterialTheme.shapes.large)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.open_activity)) { onOpen(key) }
            .clearAndSetSemantics { contentDescription = a11y },
    ) {
        Column(Modifier.padding(TtSpacing.s2), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Box(
                    Modifier.size(LearnSize.tileBadge).background(MaterialTheme.colorScheme.surface, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (artKey != null) ObjectArt(artKey, Modifier.size(LearnSize.tileBadgeArt))
                    else Text(text.glyph, style = TtTypeA.panelTitle, color = palette.ink, maxLines = 1)
                }
                Spacer(Modifier.weight(1f))
                TileStatus(status)
            }
            if (code == "NUMBER") {
                val qty = countingQuantity(content.display).coerceAtMost(LearnSize.TILE_MAX_COUNT)
                val countKey = countingArtKey(content.sentenceId)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s1 / 4), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1 / 4)) {
                    if (qty == 0) {
                        Box(Modifier.size(LearnSize.tileMini).border(TtBorderWidth.strong, palette.ink, CircleShape))
                    }
                    repeat(qty) {
                        if (countKey != null) ObjectArt(countKey, Modifier.size(LearnSize.tileMini))
                        else Box(Modifier.size(LearnSize.tileMini).background(palette.ink, CircleShape))
                    }
                }
            }
            Spacer(Modifier.weight(1f, fill = false))
            Column {
                Text(text.title, style = TtTypeA.rowTitle, color = palette.onContainer, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle.isNotBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.labelSmall, color = palette.onContainer, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Status corner of a tile: a check for Tuntas, a small "Sedang" pill, nothing when not started. */
@Composable
private fun TileStatus(status: ProgressStatus?) {
    val c = TtTheme.colors
    when (status) {
        ProgressStatus.DONE -> Box(
            Modifier.size(LearnSize.tileCheck).background(c.success, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Filled.Check, contentDescription = null, tint = c.onSuccess, modifier = Modifier.size(TtIconSize.sm)) }
        ProgressStatus.IN_PROGRESS -> Surface(color = MaterialTheme.colorScheme.surface, shape = CircleShape) {
            Text(
                stringResource(R.string.progress_in_progress),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = TtSpacing.s1, vertical = TtSpacing.s1 / 4),
            )
        }
        null -> Unit
    }
}

// ================================================================ Learning detail (A-03)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LearningScreen(
    container: AppContainer,
    category: String,
    onExit: () -> Unit,
    onFinished: (String) -> Unit,
    startItem: String? = null,
    onLocalFinished: ((LocalSessionResult) -> Unit)? = null,
    onOpenCamera: (() -> Unit)? = null,
) {
    val vm = viewModel(key = "learn-$category-${startItem.orEmpty()}") {
        LearningViewModel(
            category, container.learningRepository, container.preferences, startItem, container.localLearningProgress(),
            // TT-030: with demo mode off the session carries the selected (or first) child profile.
            sessionChild = if (container.demo.children.usesServer) ({ container.demo.children.sessionChildId() }) else null,
        )
    }
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val tts = remember { TtsController(context) }
    DisposableEffect(Unit) { onDispose { tts.shutdown() } }
    val availability by tts.availability.collectAsStateWithLifecycle()
    val childName by produceState<String?>(null) { value = container.demo.selectedChild()?.profile?.nickname }
    val child = childLabel(childName).asString()

    LaunchedEffect(s.language) { tts.setLanguage(s.language) }
    // Auto-play on card change (TT-033: no mute or speed toggle any more).
    LaunchedEffect(s.current?.id, s.language, availability) {
        s.current?.let { if (TtsDecision.autoPlay(availability)) tts.speak(it.speech) }
    }
    LaunchedEffect(s.finishedSessionId) {
        s.finishedSessionId?.let { if (it.isEmpty()) onExit() else onFinished(it) }
    }
    LaunchedEffect(s.finishedLocal) {
        s.finishedLocal?.let { r -> if (onLocalFinished != null) onLocalFinished(r) else onExit() }
    }

    Column(Modifier.fillMaxSize()) {
        DetailHeader(
            category = category, index = s.index, size = s.items.size, language = s.language,
            onBack = onExit, onLanguage = vm::setLanguage,
        )
        when (val st = s.contents) {
            UiState.Loading -> LoadingView()
            is UiState.Error -> ErrorView(st.message.asString(), st.offline, vm::load)
            is UiState.Success -> {
                if (st.offline) OfflineBanner()
                val item = s.current
                if (st.data.isEmpty() || item == null) {
                    // Scrollable: in landscape with a large font the empty state is taller than the screen.
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        EmptyView(stringResource(R.string.no_content_category), description = stringResource(R.string.category_empty_body), actionLabel = stringResource(R.string.action_back), onAction = onExit)
                    }
                } else {
                    val done = item.id in s.completed
                    val next = s.items.getOrNull(s.index + 1)
                    val prev = s.items.getOrNull(s.index - 1)
                    Column(
                        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                            .padding(horizontal = TtSpacing.learningScreen, vertical = TtSpacing.s2),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(TtSpacing.s3),
                    ) {
                        // TT-030 compact layout: the drawing first, audio right under it, then the question.
                        LearningCard(
                            item,
                            play = TtsDecision.playButton(availability),
                            onPlay = { if (tts.speak(item.speech)) vm.audioPlayed() },
                        )
                        if (category == "NUMBER") {
                            Text(stringResource(R.string.how_many), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(TtSpacing.s2),
                            ) {
                                vm.choicesFor(item).forEach { choice ->
                                    val answerA11y = stringResource(R.string.answer_a11y, choice)
                                    OutlinedButton(
                                        onClick = { vm.answer(choice) },
                                        modifier = Modifier.sizeIn(minWidth = TtSize.learningChoice, minHeight = TtSize.learningControl)
                                            .semantics { contentDescription = answerA11y },
                                        shape = MaterialTheme.shapes.large,
                                        border = BorderStroke(TtBorderWidth.strong, MaterialTheme.colorScheme.primary),
                                        contentPadding = PaddingValues(TtSpacing.s2),
                                    ) { Text(choice, style = TtLearningType.choice) }
                                }
                            }
                        }
                        FeedbackText(s.feedback, doneText = doneMessage(itemLabel(item), next?.let { itemLabel(it) }, UiText.raw(child)).asString())
                        Column(Modifier.widthIn(max = TtSize.contentMaxWidth), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                            TtsDecision.notice(availability)?.let { TtBanner(it.asString(), BadgeTone.WARNING, live = true) }
                            if (s.trackingUnavailable) TtBanner(stringResource(R.string.tracking_unavailable), BadgeTone.NEUTRAL, live = true)
                        }
                        GuidancePanel(category, item, child)
                        if (category == "OBJECT" && onOpenCamera != null) {
                            Column(Modifier.widthIn(max = TtSize.contentMaxWidth).fillMaxWidth()) {
                                TtTextButton(stringResource(R.string.camera_practice), onClick = onOpenCamera)
                            }
                        }
                        if (s.localMode) {
                            Row(Modifier.widthIn(max = TtSize.contentMaxWidth).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                TtSimulatedTag()
                                Spacer(Modifier.width(TtSpacing.s2))
                                Text(stringResource(R.string.demo_progress_local), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
                            }
                        }
                    }
                    DetailFooter(
                        prevLabel = prev?.let { shortItemLabel(it.glyph, it.word) },
                        nextLabel = next?.let { shortItemLabel(it.glyph, it.word) },
                        done = done, finishing = s.finishing,
                        onPrev = { vm.go(-1) }, onNext = { vm.go(1) }, onDone = vm::markCompleted, onFinish = vm::finish,
                    )
                }
            }
        }
    }
}

/** Label of an item in sentences ("H", "3", "Apel"). */
private fun itemLabel(item: LearningItem): String = shortItemLabel(item.glyph, item.word)

@Composable
private fun DetailHeader(category: String, index: Int, size: Int, language: String, onBack: () -> Unit, onLanguage: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)
            .padding(start = TtSpacing.s1, end = TtSpacing.s4, top = TtSpacing.s1, bottom = TtSpacing.s1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back)) }
        Column(Modifier.weight(1f).padding(end = TtSpacing.s3)) {
            Text(
                if (size > 0) "${categoryLabel(category).asString()} · ${progressText(index, size).asString()}" else categoryLabel(category).asString(),
                style = MaterialTheme.typography.labelLarge, color = TtTheme.colors.mutedText,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite },
            )
            Spacer(Modifier.height(TtSpacing.s1))
            TtProgressBar(progressFraction(index, size), height = TtSpacing.s1)
        }
        TtSegmented(
            listOf("ID", "EN"), if (language == "en") 1 else 0,
            onSelect = { onLanguage(if (it == 1) "en" else "id") },
            groupLabel = stringResource(R.string.language_a11y, languageName(language).asString()), fill = false,
        )
    }
}

@Composable
private fun DetailFooter(
    prevLabel: String?,
    nextLabel: String?,
    done: Boolean,
    finishing: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onDone: () -> Unit,
    onFinish: () -> Unit,
) {
    val divider = MaterialTheme.colorScheme.outlineVariant
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)
            .drawBehind { drawLine(divider, Offset.Zero, Offset(size.width, 0f), 1f) }
            .padding(start = TtSpacing.learningScreen, end = TtSpacing.learningScreen, top = TtSpacing.s2, bottom = TtSpacing.s1),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.widthIn(max = TtSize.contentMaxWidth).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
            NavButton(prevLabel, isNext = false, onClick = onPrev, modifier = Modifier.weight(1f))
            val doneState = stringResource(if (done) R.string.marked_done_state else R.string.not_done_state)
            TtButton(
                stringResource(if (done) R.string.progress_done else R.string.mark_done),
                onClick = onDone,
                variant = if (done) TtButtonVariant.SECONDARY else TtButtonVariant.PRIMARY,
                leadingIcon = if (done) Icons.Filled.Check else null,
                modifier = Modifier.weight(2f).heightIn(min = TtSize.learningControl)
                    .semantics { stateDescription = doneState },
            )
            NavButton(nextLabel, isNext = true, onClick = onNext, modifier = Modifier.weight(1f))
        }
        TtTextButton(stringResource(R.string.done_for_today), onClick = onFinish, loading = finishing)
    }
}

@Composable
private fun NavButton(label: String?, isNext: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val desc = when {
        label == null -> stringResource(if (isNext) R.string.next_none else R.string.prev_none)
        isNext -> stringResource(R.string.next_x, label)
        else -> stringResource(R.string.prev_x, label)
    }
    OutlinedButton(
        onClick = onClick,
        enabled = label != null,
        modifier = modifier.heightIn(min = TtSize.learningControl).semantics { contentDescription = desc },
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(TtBorderWidth.simulation, if (label != null) MaterialTheme.colorScheme.primary else TtTheme.colors.disabledText),
        contentPadding = PaddingValues(horizontal = TtSpacing.s1),
    ) {
        if (!isNext) Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null)
        Text(label.orEmpty(), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (isNext) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
    }
}

/** Sage panel "Cara memandu {child}": collapsed to one row by default (TT-030), the steps open on tap. */
@Composable
private fun GuidancePanel(category: String, item: LearningItem, child: String) {
    val cs = MaterialTheme.colorScheme
    var open by rememberSaveable(category) { mutableStateOf(false) }
    val openState = stringResource(if (open) R.string.state_expanded else R.string.state_collapsed)
    Column(
        Modifier.widthIn(max = TtSize.contentMaxWidth).fillMaxWidth()
            .background(cs.secondaryContainer, MaterialTheme.shapes.large),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = TtSize.minTouch)
                .clickable(role = Role.Button, onClickLabel = stringResource(if (open) R.string.steps_close else R.string.steps_open)) { open = !open }
                .padding(horizontal = TtSpacing.s4, vertical = TtSpacing.s2)
                .semantics(mergeDescendants = true) { stateDescription = openState },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.how_to_guide, child), style = TtTypeA.tileTitle, color = cs.onSecondaryContainer, modifier = Modifier.weight(1f).semantics { heading() })
            Icon(
                if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = null, tint = cs.onSecondaryContainer,
            )
        }
        if (open) {
            Column(Modifier.padding(start = TtSpacing.s4, end = TtSpacing.s4, bottom = TtSpacing.s3), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                parentSteps(category, item.glyph, item.word, UiText.raw(child)).forEachIndexed { i, step ->
                    Row(Modifier.semantics(mergeDescendants = true) {}) {
                        Text("${i + 1}.", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold), color = cs.onSecondaryContainer, modifier = Modifier.width(TtSpacing.s5))
                        Text(step.asString(), style = MaterialTheme.typography.bodyMedium, color = cs.onSecondaryContainer)
                    }
                }
            }
        }
    }
}

/**
 * Audio bar under the drawing (TT-030; TT-033 removed the mute and speed toggles): one prominent "Putar suara"
 * (>= 48dp, disabled while no voice is available).
 */
@Composable
private fun AudioBar(play: PlayButtonState, onPlay: () -> Unit) {
    val playA11y = stringResource(if (play == PlayButtonState.READY) R.string.play_sound else R.string.play_sound_unavailable)
    Button(
        onClick = onPlay, enabled = play == PlayButtonState.READY,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
            disabledContainerColor = TtTheme.colors.disabledContainer, disabledContentColor = TtTheme.colors.disabledText,
        ),
        shape = TtPillShape,
        contentPadding = PaddingValues(horizontal = TtSpacing.s5),
        modifier = Modifier.heightIn(min = TtSize.listItemMin)
            .semantics { contentDescription = playA11y },
    ) {
        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(TtIconSize.lg))
        Spacer(Modifier.width(TtSpacing.s1))
        Text(stringResource(R.string.play_sound), style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

/**
 * Learning card (TT-030 compact): the drawing is the focus (counting pictures for numbers, the cartoon for Benda
 * and the eight Kosakata words (TT-033),
 * otherwise the big glyph), then the word, the sentence only when it adds something, and the audio bar.
 * Benda never shows the API emoji.
 */
@Composable
private fun LearningCard(
    item: LearningItem,
    play: PlayButtonState,
    onPlay: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = cs.surface,
        border = BorderStroke(TtBorderWidth.hairline, cs.outlineVariant),
        modifier = Modifier.widthIn(max = TtSize.contentMaxWidth).fillMaxWidth(),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = TtSpacing.s4, vertical = TtSpacing.s3),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(TtSpacing.s2),
        ) {
            val sentence = cardSentence(item.word, item.sentence)
            Column(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
                    contentDescription = listOf(item.glyph, item.word, sentence.orEmpty()).filter { it.isNotBlank() }.joinToString(". ")
                },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val qty = if (showsPictures(item.categoryCode)) countingQuantity(item.glyph) else 0
                val artKey = learningArtKey(item.categoryCode, item.key, item.word)
                when {
                    artKey != null -> ObjectArt(artKey, Modifier.size(LearnSize.itemArt))
                    qty > 0 -> {
                        LearningGlyph(item.glyph, baseSize = LearnSize.NUMBER_GLYPH)
                        CountingPictures(qty, countingArtKey(item.sentence))
                    }
                    item.glyph.isNotEmpty() -> LearningGlyph(item.glyph)
                }
                Text(item.word, style = TtTypeA.learningWord, textAlign = TextAlign.Center)
                sentence?.let {
                    Text(it, style = MaterialTheme.typography.bodyLarge, color = TtTheme.colors.mutedText, textAlign = TextAlign.Center)
                }
            }
            AudioBar(play, onPlay)
        }
    }
}

/**
 * Counting pictures of a number card, drawn (cartoon of the counted object, or neutral dots): never the
 * API emoji. Decorative; the card text says the number and the object.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CountingPictures(quantity: Int, artKey: String?) {
    val cs = MaterialTheme.colorScheme
    FlowRow(
        Modifier.fillMaxWidth().padding(vertical = TtSpacing.s2).clearAndSetSemantics { },
        horizontalArrangement = Arrangement.spacedBy(TtSpacing.s1, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(TtSpacing.s1),
    ) {
        repeat(quantity) {
            if (artKey != null) ObjectArt(artKey, Modifier.size(LearnSize.countingArt))
            else Box(
                Modifier.padding(TtSpacing.s1).size(LearnSize.countingDot)
                    .background(cs.primaryContainer, CircleShape).border(TtBorderWidth.strong, cs.primary, CircleShape),
            )
        }
    }
}

/**
 * The big numeral / letter on one line: sized by [learningGlyphSizeDp] so it never wraps into two
 * "numbers" at large font scales or on narrow phones.
 */
@Composable
fun LearningGlyph(glyph: String, modifier: Modifier = Modifier, baseSize: Float = GLYPH_BASE_SIZE) {
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val density = LocalDensity.current
        val sizeDp = learningGlyphSizeDp(maxWidth.value, glyph, density.fontScale, baseSize)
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
private fun FeedbackText(f: Feedback, doneText: String) {
    // TT-045 (reference design 1): a mascot with a short cheer; the live region reads the title and the text.
    val correct = when (f) {
        Feedback.NONE -> return
        Feedback.CORRECT -> true
        Feedback.TRY_AGAIN -> false
    }
    MascotCheer(
        title = stringResource(if (correct) R.string.feedback_great else R.string.feedback_try_title),
        text = if (correct) doneText else stringResource(R.string.try_again_count),
        positive = correct,
        modifier = Modifier.widthIn(max = TtSize.contentMaxWidth)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    )
}

// ================================================================ summaries

/** One small stat tile of a summary: icon, value and label (TT-032). */
private data class SummaryStat(val icon: ImageVector, val value: String, val label: String)

/** Demo mode: summary of a learning visit kept on the device (no server session exists). */
@Composable
fun LocalSessionSummaryScreen(
    container: AppContainer,
    category: String,
    done: Int,
    seen: Int,
    onAgain: (category: String) -> Unit,
    onLearnHub: () -> Unit,
    onHome: () -> Unit,
    onHistory: () -> Unit,
) {
    val childName by produceState<String?>(null) { value = container.demo.selectedChild()?.profile?.nickname }
    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(R.string.learning_summary_title), onBack = onHome)
        SummaryBody(
            child = childLabel(childName).asString(),
            categoryCodes = listOf(category),
            stats = listOf(
                SummaryStat(Icons.Filled.Check, done.toString(), stringResource(R.string.summary_stat_done)),
                SummaryStat(ImageVector.vectorResource(R.drawable.ic_tt_visibility), seen.toString(), stringResource(R.string.summary_stat_opened)),
            ),
            // TT-029: "Belajar lagi" reopens this category; an unknown one gets a message and a way back to Belajar.
            again = repeatCategory(listOf(category)),
            onAgain = onAgain, onLearnHub = onLearnHub, onHome = onHome, onHistory = onHistory,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TtSimulatedTag()
                Spacer(Modifier.width(TtSpacing.s2))
                Text(stringResource(R.string.summary_demo_note), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
            }
        }
    }
}

@Composable
fun SessionSummaryScreen(
    container: AppContainer,
    sessionId: String,
    onAgain: (category: String) -> Unit,
    onLearnHub: () -> Unit,
    onHome: () -> Unit,
    onHistory: () -> Unit,
) {
    val vm = viewModel(key = "session-$sessionId") { LoaderViewModel { container.learningRepository.session(sessionId) } }
    val state by vm.state.collectAsStateWithLifecycle()
    var simInfo by rememberSaveable { mutableStateOf(false) }
    val childName by produceState<String?>(null) { value = container.demo.selectedChild()?.profile?.nickname }
    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(R.string.session_summary_title), onBack = onHome)
        StateContent(state, onRetry = { vm.reload() }) { ses ->
            SummaryBody(
                child = childLabel(childName).asString(),
                categoryCodes = ses.categoryCodes,
                stats = listOf(
                    SummaryStat(ImageVector.vectorResource(R.drawable.ic_tt_schedule), durationText(ses.durationSeconds), stringResource(R.string.summary_stat_duration)),
                    SummaryStat(Icons.Filled.Check, ses.activitiesCompleted.toString(), stringResource(R.string.summary_stat_done)),
                    SummaryStat(Icons.Filled.Refresh, ses.activitiesAttempted.toString(), stringResource(R.string.summary_stat_tried)),
                ),
                // TT-029: reopen the session's learning category; without one (camera simulation) open Belajar.
                again = repeatCategory(ses.categoryCodes),
                fallbackToHub = true,
                onAgain = onAgain, onLearnHub = onLearnHub, onHome = onHome, onHistory = onHistory,
            ) {
                if (ses.simulatedEvents > 0) {
                    Text(stringResource(R.string.summary_simulated, ses.simulatedEvents), style = MaterialTheme.typography.bodyMedium)
                    SimulationBadgeButton(onClick = { simInfo = true })
                }
            }
        }
    }
    if (simInfo) SimulationInfoSheet(onDismiss = { simInfo = false })
}

/**
 * Shared summary layout (TT-032): drawn celebration, headline, an encouraging line for the parent, the
 * categories with their marks, stat tiles, a short tip, then "Belajar lagi" (primary), "Kembali ke Beranda"
 * (secondary) and "Lihat riwayat belajar". [fallbackToHub]: without a learning category "Belajar lagi" opens the
 * Belajar list; otherwise a notice and "Kembali ke Belajar" are shown.
 */
@Composable
private fun SummaryBody(
    child: String,
    categoryCodes: List<String>,
    stats: List<SummaryStat>,
    again: String?,
    onAgain: (String) -> Unit,
    onLearnHub: () -> Unit,
    onHome: () -> Unit,
    onHistory: () -> Unit,
    fallbackToHub: Boolean = false,
    extra: @Composable ColumnScope.() -> Unit = {},
) {
    ContentWidth(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = TtSpacing.learningScreen, vertical = TtSpacing.s3),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(TtSpacing.s3),
        ) {
            CelebrationArt(Modifier.size(LearnSize.celebrationWidth, LearnSize.celebrationHeight).clearAndSetSemantics { })
            Text(
                stringResource(R.string.session_done), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(R.string.summary_thanks, child), style = MaterialTheme.typography.bodyLarge,
                color = TtTheme.colors.mutedText, textAlign = TextAlign.Center,
            )
            if (categoryCodes.isNotEmpty()) SummaryCategories(categoryCodes)
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                stats.forEach { SummaryStatTile(it, Modifier.weight(1f).fillMaxHeight()) }
            }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) { extra() }
            TtGuidanceStrip(stringResource(R.string.summary_parent_tip, child), Modifier.fillMaxWidth())
            Spacer(Modifier.height(TtSpacing.s1))
            when {
                again != null -> TtPrimaryButton(stringResource(R.string.learn_again), onClick = { onAgain(again) }, modifier = Modifier.fillMaxWidth(), leadingIcon = Icons.Filled.PlayArrow)
                fallbackToHub -> TtPrimaryButton(stringResource(R.string.learn_again), onClick = onLearnHub, modifier = Modifier.fillMaxWidth(), leadingIcon = Icons.Filled.PlayArrow)
                else -> {
                    TtBanner(stringResource(R.string.learning_not_found), BadgeTone.WARNING)
                    TtPrimaryButton(stringResource(R.string.back_to_learn), onClick = onLearnHub, modifier = Modifier.fillMaxWidth())
                }
            }
            TtSecondaryButton(stringResource(R.string.back_to_home), onClick = onHome, modifier = Modifier.fillMaxWidth(), leadingIcon = Icons.Filled.Home)
            TtTextButton(stringResource(R.string.view_learning_history), onClick = onHistory, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** The session's categories, each with its mark ("Kategori: Benda" for TalkBack). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SummaryCategories(codes: List<String>) {
    val names = codes.map { homeCategoryLabel(it).asString() }
    val a11y = stringResource(R.string.summary_categories, names.joinToString())
    FlowRow(
        Modifier.clearAndSetSemantics { contentDescription = a11y },
        horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(TtSpacing.s1),
    ) {
        codes.zip(names).forEach { (code, name) ->
            val palette = categoryPalette(code)
            Row(
                Modifier.background(palette.container, TtPillShape).padding(start = TtSpacing.s1, end = TtSpacing.s3, top = TtSpacing.s1, bottom = TtSpacing.s1),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CategoryMark(code, Modifier.size(LearnSize.summaryMark))
                Spacer(Modifier.width(TtSpacing.s2))
                Text(name, style = TtTypeA.rowTitle, color = palette.onContainer)
            }
        }
    }
}

@Composable
private fun SummaryStatTile(stat: SummaryStat, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val a11y = stringResource(R.string.summary_stat_a11y, stat.label, stat.value)
    Surface(shape = MaterialTheme.shapes.large, color = cs.secondaryContainer, contentColor = cs.onSecondaryContainer, modifier = modifier) {
        Column(
            Modifier.clearAndSetSemantics { contentDescription = a11y }.padding(horizontal = TtSpacing.s2, vertical = TtSpacing.s3),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(TtSpacing.s1),
        ) {
            Box(Modifier.size(LearnSize.statIcon).background(cs.surface, CircleShape), contentAlignment = Alignment.Center) {
                Icon(stat.icon, contentDescription = null, tint = cs.primary, modifier = Modifier.size(TtIconSize.md))
            }
            Text(stat.value, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold), textAlign = TextAlign.Center)
            Text(stat.label, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        }
    }
}

/** "2 menit 5 detik" / "45 detik" (the duration of a server session). */
@Composable
private fun durationText(seconds: Long?): String {
    val s = seconds ?: return "-"
    val m = s / 60
    return if (m > 0) stringResource(R.string.duration_min_sec, m.toInt(), (s % 60).toInt()) else stringResource(R.string.duration_sec, s.toInt())
}

// ================================================================ history (A-04)

/** Short month name in the app language (AppLocale, TT-030 A2). */
private val monthFmt get() = DateTimeFormatter.ofPattern("MMM", id.temantumbuh.app.domain.AppLocale.locale)

/** Copy of the history screens, kept together (string resources, TT-030 A2). */
private object HistoryCopy {
    val TITLE = R.string.account_learning_history
    val TITLE_ALL = R.string.history_title_all
    val RECENT = R.string.history_recent
    val DATE = R.string.filter_date
    val CLEAR_DATE = R.string.history_clear_date
    val ALL_CATEGORIES = R.string.all_categories
    val ALL_CHILDREN = R.string.all_children
    val CATEGORY = R.string.filter_category
    val CHILD = R.string.filter_child
    val EMPTY = R.string.history_empty
    val EMPTY_BODY = R.string.history_empty_body
    val START = R.string.start_learning
    val NONE = R.string.history_none
    val NONE_BODY = R.string.history_none_body
    val CLEAR = R.string.filter_clear
    val SERVER_FAILED = R.string.history_server_failed
}

/** Main Riwayat Belajar (TT-030): compact filters, the newest [LearningHistoryLogic.RECENT_COUNT] rows and "Lihat Semua". */
@Composable
fun LearningHistoryScreen(container: AppContainer, onBack: () -> Unit, navigate: (String) -> Unit) {
    val vm = viewModel(key = "history-recent") { LearningHistoryViewModel(container) }
    HistoryContent(vm, full = false, onBack = onBack, navigate = navigate)
}

/** Full history (TT-030): every row with category, child, date-range filters and sort. */
@Composable
fun LearningHistoryAllScreen(container: AppContainer, onBack: () -> Unit, navigate: (String) -> Unit) {
    val vm = viewModel(key = "history-all") { LearningHistoryViewModel(container) }
    HistoryContent(vm, full = true, onBack = onBack, navigate = navigate)
}

@Composable
private fun HistoryContent(vm: LearningHistoryViewModel, full: Boolean, onBack: () -> Unit, navigate: (String) -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    val today = remember { LocalDate.now(JAKARTA) }
    val f = s.filters
    val matching = remember(s.entries, f) { LearningHistoryLogic.filter(s.entries, f) }
    val rows = if (full) matching else remember(s.entries, f) { LearningHistoryLogic.recent(s.entries, f) }
    var first by remember { mutableStateOf(true) }
    // Back from a session summary or a new learning visit: reload quietly.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (first) first = false else vm.load() }

    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(if (full) HistoryCopy.TITLE_ALL else HistoryCopy.TITLE), onBack = onBack)
        when {
            s.loading -> SkeletonList()
            s.error != null -> ErrorView(s.error!!.asString(), s.offline, vm::load)
            s.entries.isEmpty() -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                EmptyView(stringResource(HistoryCopy.EMPTY), description = stringResource(HistoryCopy.EMPTY_BODY), actionLabel = stringResource(HistoryCopy.START), onAction = { navigate(Routes.LEARN) })
            }
            else -> LazyColumn(
                contentPadding = PaddingValues(start = TtSpacing.screen, end = TtSpacing.screen, bottom = TtSpacing.s8),
                verticalArrangement = Arrangement.spacedBy(TtSpacing.s2),
            ) {
                item(key = "filters") {
                    Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                        if (s.serverFailed) TtBanner(stringResource(HistoryCopy.SERVER_FAILED), BadgeTone.WARNING, actionLabel = stringResource(R.string.action_retry), onAction = vm::load, live = true)
                        HistoryFilterBar(
                            f = f, children = s.children, today = today, showSort = full,
                            onCategory = vm::setCategory, onChild = vm::setChild,
                            onRange = vm::setRange, onClearRange = vm::clearRange, onSort = vm::setSort,
                        )
                        Text(
                            pluralStringResource(R.plurals.history_count_range, matching.size, matching.size, dateRangeText(f.range).asString()),
                            style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
                if (rows.isEmpty()) {
                    item(key = "none") {
                        EmptyView(stringResource(HistoryCopy.NONE), description = stringResource(HistoryCopy.NONE_BODY), actionLabel = stringResource(HistoryCopy.CLEAR), onAction = vm::clearFilters)
                    }
                } else {
                    if (!full) item(key = "recent-label") { TtSectionLabel(stringResource(HistoryCopy.RECENT)) }
                    item(key = "list") {
                        TtRowGroup {
                            rows.forEachIndexed { i, e ->
                                if (i > 0) TtListDivider()
                                HistoryRow(e, s.itemNames, s.children) {
                                    if (e.isSimulated) navigate(Routes.learning(e.categoryCodes.firstOrNull() ?: "NUMBER", e.contentKey))
                                    else navigate(Routes.summary(e.id))
                                }
                            }
                        }
                    }
                    if (!full) {
                        item(key = "see-all") {
                            TtSecondaryButton(
                                stringResource(R.string.see_all_count, matching.size),
                                onClick = { navigate(Routes.HISTORY_ALL) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * One compact, horizontally scrolling row of filters (TT-030): date range (Material3 DateRangePicker, with a
 * clear button), category, child (only when profiles exist) and, on the full screen, the sort.
 */
@Composable
private fun HistoryFilterBar(
    f: HistoryFilters,
    children: List<id.temantumbuh.app.data.demo.ChildProfileView>,
    today: LocalDate,
    showSort: Boolean,
    onCategory: (String?) -> Unit,
    onChild: (String?) -> Unit,
    onRange: (LocalDate?, LocalDate?) -> Unit,
    onClearRange: () -> Unit,
    onSort: (DateSort) -> Unit,
) {
    var picker by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TtFilterChip(
            if (f.hasRange) dateRangeText(f.range).asString() else stringResource(HistoryCopy.DATE),
            selected = f.hasRange, onClick = { picker = true }, leadingIcon = true,
        )
        if (f.hasRange) TtIconButton(Icons.Filled.Clear, stringResource(HistoryCopy.CLEAR_DATE), onClick = onClearRange)
        TtSortMenu(
            listOf(TtOption<String?>(null, stringResource(HistoryCopy.ALL_CATEGORIES))) + LEARNING_CODES.map { TtOption<String?>(it, categoryLabel(it).asString()) },
            selected = f.category, onSelect = onCategory, label = stringResource(HistoryCopy.CATEGORY),
        )
        if (children.isNotEmpty()) {
            TtSortMenu(
                listOf(TtOption<String?>(null, stringResource(HistoryCopy.ALL_CHILDREN))) + children.map { TtOption<String?>(it.profile.id, it.profile.nickname) },
                selected = f.childId, onSelect = onChild, label = stringResource(HistoryCopy.CHILD),
            )
        }
        if (showSort) {
            TtSortMenu(
                listOf(TtOption(DateSort.NEWEST_FIRST, stringResource(R.string.sort_newest)), TtOption(DateSort.OLDEST_FIRST, stringResource(R.string.sort_oldest))),
                selected = f.sort, onSelect = onSort,
            )
        }
    }
    if (picker) {
        TtDateRangePickerDialog(
            initial = f.range, today = today,
            onConfirm = { from, to -> picker = false; onRange(from, to) },
            onDismiss = { picker = false },
        )
    }
}

@Composable
private fun HistoryRow(
    e: LearningHistoryEntry,
    names: Map<String, String>,
    children: List<id.temantumbuh.app.data.demo.ChildProfileView>,
    onClick: () -> Unit,
) {
    val childName = e.childProfileId?.let { id -> children.firstOrNull { it.profile.id == id }?.profile?.nickname }
    val at = parseInstant(e.at)?.atZone(JAKARTA)
    val code = e.categoryCodes.firstOrNull()
    val title = e.categoryCodes.map { homeCategoryLabel(it).asString() }.joinToString().ifBlank { stringResource(R.string.learning_session) }
    val detail = if (e.isSimulated) {
        val name = code?.let { names["$it/${e.contentKey}"] } ?: e.contentKey.orEmpty()
        stringResource(R.string.history_local_progress, name)
    } else listOfNotNull(
        childName,
        pluralStringResource(R.plurals.activities_completed, e.activitiesCompleted, e.activitiesCompleted),
        e.durationSeconds?.let { durationText(it) },
    ).joinToString(" · ")
    val (state, stateColor) = when {
        e.isSimulated -> stringResource(progressLabel(e.status) ?: R.string.progress_in_progress) to (if (e.status == ProgressStatus.DONE) TtTheme.colors.success else MaterialTheme.colorScheme.tertiary)
        e.durationSeconds == null -> stringResource(R.string.not_finished) to MaterialTheme.colorScheme.tertiary
        else -> stringResource(R.string.status_completed) to TtTheme.colors.success
    }
    val simulatedA11y = stringResource(R.string.demo_simulated_tag_a11y)
    val ratio = "${e.activitiesCompleted}/${e.activitiesAttempted}"
    val fraction = if (e.activitiesAttempted <= 0) 0f else e.activitiesCompleted.toFloat() / e.activitiesAttempted
    val dateText = at?.let { "${it.dayOfMonth} ${it.format(monthFmt)}" }.orEmpty()
    val ratioDone = stringResource(R.string.ratio_done, ratio)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = stringResource(if (e.isSimulated) R.string.open_activity else R.string.view_session_summary), onClick = onClick)
            .padding(horizontal = TtSpacing.s4, vertical = TtSpacing.s3)
            .clearAndSetSemantics {
                contentDescription = listOfNotNull(
                    dateText, title, if (e.isSimulated) simulatedA11y else null, detail, ratioDone, state,
                ).filter { it.isNotBlank() }.joinToString(", ")
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.width(LearnSize.dateBlock), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(at?.dayOfMonth?.toString() ?: "-", style = TtTypeA.dateNumber)
            Text(at?.format(monthFmt).orEmpty(), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
        }
        Spacer(Modifier.width(TtSpacing.s3))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (code != null && code in LEARNING_CODES) {
                    Box(Modifier.size(TtIconSize.md).background(categoryPalette(code).container, CircleShape))
                    Spacer(Modifier.width(TtSpacing.s1))
                }
                Text(title, style = TtTypeA.rowTitle, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (e.isSimulated) { Spacer(Modifier.width(TtSpacing.s2)); TtSimulatedTag() }
            }
            Text(detail, style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(TtSpacing.s2))
            TtProgressBar(fraction, height = TtSpacing.s1 + TtSpacing.s1 / 2)
        }
        Spacer(Modifier.width(TtSpacing.s3))
        Column(horizontalAlignment = Alignment.End) {
            Text(ratio, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold))
            Text(state, style = MaterialTheme.typography.labelMedium, color = stateColor)
        }
    }
}
