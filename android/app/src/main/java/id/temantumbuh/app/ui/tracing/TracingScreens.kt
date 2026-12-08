package id.temantumbuh.app.ui.tracing

import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.temantumbuh.app.R
import id.temantumbuh.app.domain.AppLocale
import id.temantumbuh.app.domain.tracing.Figure
import id.temantumbuh.app.domain.tracing.Figures
import id.temantumbuh.app.domain.tracing.GuideStyle
import id.temantumbuh.app.domain.tracing.LevelAdvice
import id.temantumbuh.app.domain.tracing.P
import id.temantumbuh.app.domain.tracing.TraceAspect
import id.temantumbuh.app.domain.tracing.TraceCategory
import id.temantumbuh.app.domain.tracing.TraceLevel
import id.temantumbuh.app.domain.tracing.TraceScore
import id.temantumbuh.app.domain.tracing.coveredSamples
import id.temantumbuh.app.domain.tracing.levelAdvice
import id.temantumbuh.app.domain.tracing.magnetize
import id.temantumbuh.app.domain.tracing.scoreTrace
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
import id.temantumbuh.app.ui.theme.TtIllustration
import id.temantumbuh.app.ui.theme.TtSpacing
import id.temantumbuh.app.ui.theme.TtTheme
import kotlinx.coroutines.launch
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// "Menggambar Ajaib" (TT-037, TT-039, ADR 0023): 5 levels, each with its own drawings (lines, shapes, numbers,
// letters, pictures) and difficulty. The parent opens and supervises; the child traces with a finger.
// Scoring is geometry (domain/tracing), not an AI model. Progress stays on the device.

@StringRes
internal fun categoryName(c: TraceCategory): Int = when (c) {
    TraceCategory.LINES -> R.string.tracing_cat_lines
    TraceCategory.SHAPES -> R.string.tracing_cat_shapes
    TraceCategory.NUMBERS -> R.string.tracing_cat_numbers
    TraceCategory.LETTERS -> R.string.tracing_cat_letters
    TraceCategory.PICTURES -> R.string.tracing_cat_pictures
}

@StringRes
private fun categoryMeta(c: TraceCategory): Int = when (c) {
    TraceCategory.LINES -> R.string.tracing_cat_lines_meta
    TraceCategory.SHAPES -> R.string.tracing_cat_shapes_meta
    TraceCategory.NUMBERS -> R.string.tracing_cat_numbers_meta
    TraceCategory.LETTERS -> R.string.tracing_cat_letters_meta
    TraceCategory.PICTURES -> R.string.tracing_cat_pictures_meta
}

@StringRes
private fun levelDesc(n: Int): Int = when (n) {
    1 -> R.string.tracing_level_desc_1
    2 -> R.string.tracing_level_desc_2
    3 -> R.string.tracing_level_desc_3
    4 -> R.string.tracing_level_desc_4
    else -> R.string.tracing_level_desc_5
}

/** Each level has its own Warm Nature container colour (theme tokens only). */
private class LevelLook(val container: Color, val onContainer: Color)

@Composable
private fun levelLook(n: Int): LevelLook {
    val cs = MaterialTheme.colorScheme
    val c = TtTheme.colors
    return when (n) {
        1 -> LevelLook(cs.primaryContainer, cs.onPrimaryContainer)
        2 -> LevelLook(cs.tertiaryContainer, cs.onTertiaryContainer)
        3 -> LevelLook(cs.secondaryContainer, cs.onSecondaryContainer)
        4 -> LevelLook(c.accentContainer, c.onAccentContainer)
        else -> LevelLook(c.infoContainer, c.onInfoContainer)
    }
}

/** Display name: "Lingkaran", "Angka 3", "Huruf A", "Rumah". */
@Composable
internal fun figureName(f: Figure): String = when (f.category) {
    TraceCategory.NUMBERS -> stringResource(R.string.tracing_number_name, f.id.removePrefix("num_"))
    TraceCategory.LETTERS -> stringResource(R.string.tracing_letter_name, f.id)
    else -> stringResource(
        when (f.id) {
            "line_horizontal" -> R.string.fig_line_horizontal
            "line_vertical" -> R.string.fig_line_vertical
            "line_diagonal" -> R.string.fig_line_diagonal
            "line_zigzag" -> R.string.fig_line_zigzag
            "line_wave" -> R.string.fig_line_wave
            "line_rainbow" -> R.string.fig_line_rainbow
            "shape_circle" -> R.string.fig_shape_circle
            "shape_square" -> R.string.fig_shape_square
            "shape_triangle" -> R.string.fig_shape_triangle
            "shape_star" -> R.string.fig_shape_star
            "shape_heart" -> R.string.fig_shape_heart
            "pic_house" -> R.string.fig_pic_house
            "pic_sun" -> R.string.fig_pic_sun
            "pic_fish" -> R.string.fig_pic_fish
            "pic_apple" -> R.string.fig_pic_apple
            "pic_flower" -> R.string.fig_pic_flower
            else -> R.string.fig_pic_boat
        },
    )
}

// ================================================================ level map

@Composable
fun TracingHomeScreen(onBack: () -> Unit, onOpen: (TraceCategory) -> Unit) {
    val context = LocalContext.current
    val progress = remember(context) { TracingProgress.get(context) }
    val version by progress.version.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(R.string.tracing_title), onBack = onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            ContentWidth {
                Column(Modifier.fillMaxWidth().padding(TtSpacing.learningScreen), verticalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
                    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(TtSpacing.s4), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TtSpacing.s4)) {
                            Box(Modifier.size(72.dp).background(MaterialTheme.colorScheme.surface, CircleShape), contentAlignment = Alignment.Center) {
                                FigurePreview(Figures.byId("shape_star")!!, Modifier.size(52.dp), TtIllustration.ochre)
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                                Text(stringResource(R.string.tracing_map_hello), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                Text(stringResource(R.string.tracing_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            }
                        }
                    }
                    TraceLevel.ALL.forEach { level ->
                        val unlocked = remember(version) { progress.isUnlocked(level.number) }
                        val stars = remember(version) { progress.starsInLevel(level.number) }
                        val prevStars = remember(version) { if (level.number > 1) progress.starsInLevel(level.number - 1) else 0 }
                        LevelCard(level, unlocked, stars, prevStars) { onOpen(level.category) }
                    }
                    TtBanner(stringResource(R.string.tracing_parent_note), BadgeTone.INFO)
                    val all = remember(version) { progress.allUnlocked() }
                    TtSwitchRow(stringResource(R.string.tracing_unlock_all), all, { progress.setAllUnlocked(it) }, description = stringResource(R.string.tracing_unlock_all_desc))
                }
            }
        }
    }
}

@Composable
private fun LevelCard(level: TraceLevel, unlocked: Boolean, stars: Int, prevStars: Int, onClick: () -> Unit) {
    val look = levelLook(level.number)
    val figures = Figures.of(level.category)
    val maxStars = figures.size * 3
    val title = stringResource(categoryName(level.category))
    val levelLabel = stringResource(R.string.tracing_level_n, level.number)
    Surface(
        onClick = onClick,
        enabled = unlocked,
        shape = MaterialTheme.shapes.extraLarge,
        color = if (unlocked) look.container else MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(TtSpacing.s4), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
            Box(Modifier.size(56.dp).background(MaterialTheme.colorScheme.surface, CircleShape), contentAlignment = Alignment.Center) {
                if (unlocked) Text("${level.number}", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                else Icon(Icons.Filled.Lock, contentDescription = null, tint = TtTheme.colors.mutedText)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                val fg = if (unlocked) look.onContainer else TtTheme.colors.mutedText
                Text(levelLabel.uppercase(AppLocale.locale), style = MaterialTheme.typography.labelMedium, color = fg)
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = fg)
                if (unlocked) {
                    Text(stringResource(categoryMeta(level.category)), style = MaterialTheme.typography.bodySmall, color = fg, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                        Icon(Icons.Filled.Star, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(18.dp))
                        Text(stringResource(R.string.tracing_stars_progress, stars, maxStars), style = MaterialTheme.typography.labelLarge, color = fg)
                    }
                    LinearProgressIndicator(
                        progress = { stars.toFloat() / maxStars },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).clearAndSetSemantics { },
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surface,
                    )
                } else {
                    Text(
                        stringResource(R.string.tracing_locked, TraceLevel.STARS_TO_UNLOCK - prevStars.coerceAtMost(TraceLevel.STARS_TO_UNLOCK), level.number - 1),
                        style = MaterialTheme.typography.bodySmall, color = fg,
                    )
                }
            }
            if (unlocked) FigurePreview(figures[figures.size / 2], Modifier.size(52.dp), look.onContainer)
        }
    }
}

// ================================================================ level: drawings

@Composable
fun TracingCategoryScreen(category: TraceCategory, onBack: () -> Unit, onTrace: (String) -> Unit) {
    val context = LocalContext.current
    val progress = remember(context) { TracingProgress.get(context) }
    val version by progress.version.collectAsStateWithLifecycle()
    val level = TraceLevel.forCategory(category)
    val look = levelLook(level.number)
    val figures = Figures.of(category)
    val best = remember(version) { figures.associate { it.id to progress.bestStars(it.id) } }
    val stars = best.values.sum()
    val mastered = best.values.count { it >= 3 }
    // The suggested drawing: the first one without 3 stars yet (or the first one when all are mastered).
    val next = figures.firstOrNull { (best[it.id] ?: 0) < 3 }
    val tileLooks = (1..5).map { levelLook(it) }
    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(R.string.tracing_level_title_n, level.number, stringResource(categoryName(category))), onBack = onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            ContentWidth {
                Column(Modifier.fillMaxWidth().padding(TtSpacing.learningScreen), verticalArrangement = Arrangement.spacedBy(TtSpacing.s4)) {
                    LevelHero(level, look, next ?: figures.first(), allDone = next == null, stars = stars, maxStars = figures.size * 3, mastered = mastered, total = figures.size) {
                        onTrace((next ?: figures.first()).id)
                    }
                    Text(stringResource(R.string.tracing_pick), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val columns = (maxWidth / 112.dp).toInt().coerceIn(2, 6)
                        Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
                            figures.withIndex().chunked(columns).forEach { row ->
                                Row(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
                                    row.forEach { (i, f) ->
                                        FigureTile(f, best[f.id] ?: 0, tileLooks[i % tileLooks.size], suggested = f == next, modifier = Modifier.weight(1f)) { onTrace(f.id) }
                                    }
                                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Level header: the suggested drawing big, how far the child is, and one big start button. */
@Composable
private fun LevelHero(level: TraceLevel, look: LevelLook, next: Figure, allDone: Boolean, stars: Int, maxStars: Int, mastered: Int, total: Int, onStart: () -> Unit) {
    val nextName = figureName(next)
    Surface(shape = MaterialTheme.shapes.extraLarge, color = look.container, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(TtSpacing.s4), verticalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TtSpacing.s4)) {
                Box(Modifier.size(104.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(96.dp).background(MaterialTheme.colorScheme.surface, CircleShape), contentAlignment = Alignment.Center) {
                        FigurePreview(next, Modifier.size(64.dp), look.onContainer)
                    }
                    Canvas(Modifier.matchParentSize().clearAndSetSemantics { }) {
                        drawSparkle(Offset(size.width * 0.9f, size.height * 0.14f), size.width * 0.09f, TtIllustration.ochre)
                        drawSparkle(Offset(size.width * 0.1f, size.height * 0.84f), size.width * 0.06f, TtIllustration.terracotta)
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                    Pill(stringResource(R.string.tracing_level_n, level.number), MaterialTheme.colorScheme.surface, look.onContainer)
                    Text(
                        stringResource(if (allDone) R.string.tracing_all_done_title else R.string.tracing_next_up, nextName),
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = look.onContainer,
                    )
                    Text(stringResource(levelDesc(level.number)), style = MaterialTheme.typography.bodyMedium, color = look.onContainer)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                Icon(Icons.Filled.Star, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(22.dp))
                LinearProgressIndicator(
                    progress = { stars.toFloat() / maxStars },
                    modifier = Modifier.weight(1f).height(10.dp).clip(CircleShape).clearAndSetSemantics { },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surface,
                )
                Text(stringResource(R.string.tracing_stars_progress, stars, maxStars), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = look.onContainer)
            }
            Text(stringResource(R.string.tracing_mastered, mastered, total), style = MaterialTheme.typography.bodySmall, color = look.onContainer)
            TtPrimaryButton(
                stringResource(if (allDone) R.string.tracing_play_again else R.string.tracing_start_named, nextName),
                onStart, Modifier.fillMaxWidth(), leadingIcon = Icons.Filled.PlayArrow,
            )
        }
    }
}

@Composable
private fun FigureTile(f: Figure, stars: Int, look: LevelLook, suggested: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val name = figureName(f)
    val label = stringResource(if (suggested) R.string.tracing_tile_next_cd else R.string.tracing_tile_cd, name, stars)
    val done = stars >= 3
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (suggested) 3.dp else 1.dp, if (suggested) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = if (suggested) 4.dp else 1.dp,
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = label },
    ) {
        Column(Modifier.padding(TtSpacing.s2), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
            Box(Modifier.fillMaxWidth().aspectRatio(1f).background(look.container, MaterialTheme.shapes.medium), contentAlignment = Alignment.Center) {
                FigurePreview(f, Modifier.fillMaxSize().padding(TtSpacing.s3), look.onContainer)
                if (done) {
                    Box(
                        Modifier.align(Alignment.TopEnd).padding(TtSpacing.s1).size(26.dp).background(TtTheme.colors.success, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Filled.Check, contentDescription = null, tint = TtTheme.colors.onSuccess, modifier = Modifier.size(18.dp)) }
                } else if (suggested) {
                    Text(
                        stringResource(R.string.tracing_try_this),
                        style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.align(Alignment.TopStart).padding(TtSpacing.s1)
                            .background(MaterialTheme.colorScheme.primary, CircleShape).padding(horizontal = TtSpacing.s2, vertical = 2.dp),
                    )
                }
            }
            Text(name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            Row { repeat(3) { i -> Icon(Icons.Filled.Star, null, Modifier.size(18.dp), tint = if (i < stars) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outlineVariant) } }
        }
    }
}

/** Small static drawing of a figure (decorative; tiles carry a text label). */
@Composable
private fun FigurePreview(f: Figure, modifier: Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    Canvas(modifier.clearAndSetSemantics { }) {
        val s = min(size.width, size.height)
        val o = Offset((size.width - s) / 2, (size.height - s) / 2)
        f.strokes.forEach { st -> drawPath(pathOf(st, s, o), color, style = Stroke(width = s * 0.07f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
    }
}

private fun pathOf(points: List<P>, side: Float, origin: Offset, upTo: Int = points.size): Path = Path().apply {
    points.take(upTo).forEachIndexed { i, p ->
        val x = origin.x + p.x * side; val y = origin.y + p.y * side
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
}

// ================================================================ play

@Composable
fun TracingPlayScreen(figureId: String, onBack: () -> Unit, onNext: (String) -> Unit) {
    val figure = Figures.byId(figureId) ?: Figures.LINES.first()
    val context = LocalContext.current
    val progress = remember(context) { TracingProgress.get(context) }
    val baseLevel = TraceLevel.forCategory(figure.category)
    val level = baseLevel
    val look = levelLook(baseLevel.number)
    val tts = remember(context) { TtsController(context) }
    val language = AppLocale.language
    DisposableEffect(tts) { onDispose { tts.shutdown() } }
    LaunchedEffect(tts, language) { tts.setLanguage(language) }

    val raw = remember(figure) { mutableListOf<MutableList<P>>() }
    val shown = remember(figure) { mutableListOf<MutableList<P>>() }
    var tick by remember { mutableIntStateOf(0) }
    var covered by remember(figure) { mutableStateOf(figure.samples.map { BooleanArray(it.size) }) }
    var coverageNow by remember(figure) { mutableFloatStateOf(0f) }
    var startedAt by remember(figure) { mutableLongStateOf(0L) }
    var score by remember(figure) { mutableStateOf<TraceScore?>(null) }
    var seconds by remember(figure) { mutableIntStateOf(0) }
    var advice by remember(figure) { mutableStateOf(LevelAdvice.STAY) }
    var newlyUnlocked by remember(figure) { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }

    val name = figureName(figure)
    val magicLine = stringResource(
        if (figure.category == TraceCategory.LETTERS || figure.category == TraceCategory.NUMBERS) R.string.tracing_magic_write else R.string.tracing_magic_draw,
        name,
    )
    val startLine = stringResource(R.string.tracing_say_start, name)
    LaunchedEffect(figure, attempt) { tts.speak(startLine) }

    val list = Figures.of(figure.category)
    val nextLevel = if (baseLevel.number < TraceLevel.MAX) TraceLevel.of(baseLevel.number + 1) else null

    fun finish() {
        if (score != null || raw.isEmpty()) return
        val s = scoreTrace(figure, raw, level)
        seconds = ((SystemClock.elapsedRealtime() - startedAt) / 1000).toInt()
        val wasOpen = nextLevel != null && progress.isUnlocked(nextLevel.number)
        val recent = progress.record(baseLevel.number, figure.id, s.total, s.stars)
        newlyUnlocked = nextLevel != null && !wasOpen && progress.isUnlocked(nextLevel.number)
        advice = levelAdvice(baseLevel.number, recent)
        score = s
        tts.speak(magicLine)
    }

    fun reset() {
        raw.clear(); shown.clear(); tick++
        covered = figure.samples.map { BooleanArray(it.size) }
        coverageNow = 0f; score = null; advice = LevelAdvice.STAY; newlyUnlocked = false; attempt++
    }

    Column(Modifier.fillMaxSize()) {
        TtTopBar(name, onBack = onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState(), enabled = score != null)) {
            ContentWidth {
                Column(Modifier.fillMaxWidth().padding(TtSpacing.learningScreen), verticalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                        Pill(stringResource(R.string.tracing_level_n, baseLevel.number), look.container, look.onContainer)
                        Text(stringResource(R.string.tracing_hint), style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText, modifier = Modifier.weight(1f))
                    }
                    val maxSide = (LocalConfiguration.current.screenHeightDp * 0.56f).dp
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        TraceCanvas(
                            figure, level, look, shown, covered, tick, done = score != null,
                            modifier = Modifier.widthIn(max = maxSide).fillMaxWidth().aspectRatio(1f),
                            onStart = { p ->
                                if (raw.isEmpty()) startedAt = SystemClock.elapsedRealtime()
                                raw += mutableListOf(p); shown += mutableListOf(magnetize(figure, p, level)); tick++
                            },
                            onMove = { p -> raw.last() += p; shown.last() += magnetize(figure, p, level); tick++ },
                            onEnd = {
                                covered = coveredSamples(figure, raw, level.tolerance)
                                val total = covered.sumOf { it.size }
                                coverageNow = if (total == 0) 0f else covered.sumOf { a -> a.count { it } }.toFloat() / total
                                if (coverageNow >= 0.97f) finish()
                            },
                        )
                    }
                    val s = score
                    if (s == null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
                            LinearProgressIndicator(
                                progress = { coverageNow },
                                modifier = Modifier.weight(1f).height(12.dp).clip(CircleShape).clearAndSetSemantics { },
                                color = TtTheme.colors.success,
                                trackColor = look.container,
                            )
                            Text(
                                stringResource(R.string.tracing_percent, (coverageNow * 100).roundToInt()),
                                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                            TtSecondaryButton(stringResource(R.string.tracing_clear), ::reset, Modifier.weight(1f), enabled = tick > 0 && raw.isNotEmpty(), leadingIcon = Icons.Filled.Refresh)
                            TtPrimaryButton(stringResource(R.string.tracing_done), ::finish, Modifier.weight(1f), enabled = coverageNow >= 0.5f, leadingIcon = Icons.Filled.Check)
                        }
                    } else {
                        TraceResult(s, seconds, look)
                        if (newlyUnlocked && nextLevel != null) {
                            TtBanner(
                                stringResource(R.string.tracing_unlocked_now, nextLevel.number), BadgeTone.SUCCESS, live = true,
                                actionLabel = stringResource(R.string.tracing_go_level, nextLevel.number),
                                onAction = { onNext(Figures.of(nextLevel.category).first().id) },
                            )
                        } else if (advice == LevelAdvice.SUGGEST_NEXT && nextLevel != null && progress.isUnlocked(nextLevel.number)) {
                            TtBanner(
                                stringResource(R.string.tracing_suggest_next, nextLevel.number), BadgeTone.SUCCESS,
                                actionLabel = stringResource(R.string.tracing_go_level, nextLevel.number),
                                onAction = { onNext(Figures.of(nextLevel.category).first().id) },
                            )
                        }
                        val prevLevel = if (baseLevel.number > 1) TraceLevel.of(baseLevel.number - 1) else null
                        if (advice == LevelAdvice.SUGGEST_PREVIOUS && prevLevel != null && !newlyUnlocked) {
                            TtBanner(
                                stringResource(R.string.tracing_suggest_previous, prevLevel.number), BadgeTone.INFO,
                                actionLabel = stringResource(R.string.tracing_go_level, prevLevel.number),
                                onAction = { onNext(Figures.of(prevLevel.category).first().id) },
                            )
                        }
                        TraceReport(s, seconds)
                        val next = list[(list.indexOf(figure) + 1) % list.size]
                        TtPrimaryButton(stringResource(R.string.tracing_next_named, figureName(next)), { onNext(next.id) }, Modifier.fillMaxWidth())
                        TtTextButton(stringResource(R.string.tracing_again), onClick = ::reset, modifier = Modifier.fillMaxWidth(), leadingIcon = Icons.Filled.Refresh)
                    }
                }
            }
        }
    }
}

@Composable
private fun Pill(text: String, bg: Color, fg: Color) {
    Text(
        text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = fg,
        modifier = Modifier.background(bg, CircleShape).padding(horizontal = TtSpacing.s3, vertical = TtSpacing.s1),
    )
}

@Composable
private fun TraceCanvas(
    figure: Figure,
    level: TraceLevel,
    look: LevelLook,
    ink: List<List<P>>,
    covered: List<BooleanArray>,
    tick: Int,
    done: Boolean,
    modifier: Modifier,
    onStart: (P) -> Unit,
    onMove: (P) -> Unit,
    onEnd: () -> Unit,
) {
    val guide = TtTheme.colors.mutedText
    val inkColor = MaterialTheme.colorScheme.primary
    val ok = TtTheme.colors.success
    val start = TtTheme.colors.success
    val paper = MaterialTheme.colorScheme.surface
    val dots = MaterialTheme.colorScheme.outlineVariant
    val labelColor = TtTheme.colors.onSuccess
    val canvasLabel = stringResource(R.string.tracing_canvas_cd, figureName(figure))
    val magic = remember(figure) { Animatable(0f) }
    val sparkle = remember(figure) { Animatable(0f) }
    val bounce = remember(figure) { Animatable(1f) }
    LaunchedEffect(done) {
        if (done) {
            magic.snapTo(0f); sparkle.snapTo(0f)
            magic.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
            bounce.snapTo(0.9f)
            launch { bounce.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessLow)) }
            sparkle.animateTo(1f, tween(1_300, easing = LinearEasing))
        } else { magic.snapTo(0f); sparkle.snapTo(0f); bounce.snapTo(1f) }
    }
    val palette = listOf(TtIllustration.forest, TtIllustration.terracotta, TtIllustration.ochre, TtIllustration.mint, TtIllustration.blush)
    val showCheckpoints = level.magnet || level.number <= 3

    Canvas(
        modifier
            .graphicsLayer { scaleX = bounce.value; scaleY = bounce.value }
            .clip(MaterialTheme.shapes.extraLarge)
            .background(paper)
            .border(4.dp, look.container, MaterialTheme.shapes.extraLarge)
            .semantics { contentDescription = canvasLabel }
            .pointerInput(figure, done) {
                if (done) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val side = min(size.width, size.height).toFloat()
                    val ox = (size.width - side) / 2; val oy = (size.height - side) / 2
                    fun unit(o: Offset) = P((o.x - ox) / side, (o.y - oy) / side)
                    onStart(unit(down.position)); down.consume()
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                        onMove(unit(ch.position)); ch.consume()
                    }
                    onEnd()
                }
            },
    ) {
        if (tick < 0) return@Canvas // reading tick redraws on every ink change
        val side = min(size.width, size.height)
        val origin = Offset((size.width - side) / 2, (size.height - side) / 2)
        fun at(p: P) = Offset(origin.x + p.x * side, origin.y + p.y * side)

        // Dotted paper.
        for (gx in 1..9) for (gy in 1..9) drawCircle(dots.copy(alpha = 0.6f), side * 0.004f, Offset(origin.x + gx * side / 10, origin.y + gy * side / 10))

        if (!done || magic.value < 1f) {
            drawGuide(figure, level, side, origin, guide.copy(alpha = if (done) 1f - magic.value else 1f))
            if (!done && showCheckpoints) {
                figure.samples.forEachIndexed { s, samples ->
                    samples.indices.filter { it % 8 == 4 }.forEach { i ->
                        val hit = covered.getOrNull(s)?.getOrNull(i) == true
                        if (hit) drawCircle(ok, radius = side * 0.014f, center = at(samples[i]))
                        else drawCircle(dots, radius = side * 0.011f, center = at(samples[i]), style = Stroke(width = side * 0.004f))
                    }
                }
            }
        }
        ink.forEach { st ->
            val c = inkColor.copy(alpha = 1f - magic.value)
            if (st.size == 1) drawCircle(c, side * 0.018f, at(st[0]))
            else drawPath(pathOf(st, side, origin), c, style = Stroke(width = side * 0.036f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        if (!done) {
            val pending = figure.samples.indices.filter { s -> (covered.getOrNull(s)?.let { a -> a.count { it }.toFloat() / a.size } ?: 0f) < 0.9f }
            // Strokes that start at the same point (E, F, 4, ...) show only the lowest pending number there, so the
            // child always sees "1" first; the next number appears once that stroke is done.
            val visible = pending.filterIndexed { i, s ->
                val p = figure.samples[s][0]
                pending.take(i).none { e -> val q = figure.samples[e][0]; kotlin.math.hypot(p.x - q.x, p.y - q.y) < 0.06f }
            }
            visible.asReversed().forEach { s ->
                val pts = figure.samples[s]
                val p0 = at(pts[0]); val p1 = at(pts[min(6, pts.lastIndex)])
                drawCircle(start, radius = side * 0.036f, center = p0)
                drawArrow(p0, p1, side, start)
                if (figure.samples.size > 1) drawNumber(this, (s + 1).toString(), p0, side * 0.045f, labelColor)
            }
        } else {
            // Magic: the drawing appears in colour, closed pictures fill in, then sparkles fly out.
            if (figure.closed) figure.strokes.forEach { st -> drawPath(pathOf(st, side, origin), TtIllustration.mustard.copy(alpha = 0.55f * magic.value)) }
            figure.strokes.forEachIndexed { s, st ->
                val upTo = (st.size * magic.value).roundToInt().coerceAtLeast(1)
                drawPath(pathOf(st, side, origin, upTo), palette[s % palette.size], style = Stroke(width = side * 0.05f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            if (sparkle.value > 0f && sparkle.value < 1f) {
                val center = Offset(origin.x + side / 2, origin.y + side / 2)
                repeat(16) { k ->
                    val a = Math.toRadians(k * 360.0 / 16 + 10)
                    val r = side * (0.16f + 0.32f * sparkle.value)
                    val c = Offset(center.x + (r * cos(a)).toFloat(), center.y + (r * sin(a)).toFloat())
                    drawSparkle(c, side * 0.032f * (1f - sparkle.value * 0.5f), palette[k % palette.size].copy(alpha = 1f - sparkle.value))
                }
            }
        }
    }
}

private fun DrawScope.drawGuide(f: Figure, level: TraceLevel, side: Float, origin: Offset, color: Color) {
    val (width, effect) = when (level.guide) {
        GuideStyle.THICK_DASHES -> 0.04f to PathEffect.dashPathEffect(floatArrayOf(side * 0.04f, side * 0.03f))
        GuideStyle.DASHES -> 0.026f to PathEffect.dashPathEffect(floatArrayOf(side * 0.03f, side * 0.025f))
        GuideStyle.SPARSE_DASHES -> 0.022f to PathEffect.dashPathEffect(floatArrayOf(side * 0.02f, side * 0.045f))
    }
    val c = color.copy(alpha = color.alpha * 0.7f)
    f.strokes.forEach { st ->
        drawPath(pathOf(st, side, origin), c, style = Stroke(width = side * width, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = effect))
    }
}

private fun DrawScope.drawArrow(from: Offset, to: Offset, side: Float, color: Color) {
    val angle = atan2((to.y - from.y).toDouble(), (to.x - from.x).toDouble())
    val tip = Offset(from.x + (side * 0.09f * cos(angle)).toFloat(), from.y + (side * 0.09f * sin(angle)).toFloat())
    drawLine(color, from, tip, strokeWidth = side * 0.014f, cap = StrokeCap.Round)
    listOf(0.6, -0.6).forEach { d ->
        val w = Offset(tip.x - (side * 0.03f * cos(angle + d)).toFloat(), tip.y - (side * 0.03f * sin(angle + d)).toFloat())
        drawLine(color, tip, w, strokeWidth = side * 0.014f, cap = StrokeCap.Round)
    }
}

private fun DrawScope.drawSparkle(c: Offset, r: Float, color: Color) {
    val path = Path().apply {
        moveTo(c.x, c.y - r); lineTo(c.x + r * 0.3f, c.y - r * 0.3f); lineTo(c.x + r, c.y); lineTo(c.x + r * 0.3f, c.y + r * 0.3f)
        lineTo(c.x, c.y + r); lineTo(c.x - r * 0.3f, c.y + r * 0.3f); lineTo(c.x - r, c.y); lineTo(c.x - r * 0.3f, c.y - r * 0.3f); close()
    }
    drawPath(path, color)
}

private fun drawNumber(scope: DrawScope, text: String, at: Offset, size: Float, color: Color) {
    scope.drawContext.canvas.nativeCanvas.drawText(
        text, at.x, at.y + size * 0.35f,
        android.graphics.Paint().apply {
            this.color = android.graphics.Color.argb((color.alpha * 255).toInt(), (color.red * 255).toInt(), (color.green * 255).toInt(), (color.blue * 255).toInt())
            textSize = size; textAlign = android.graphics.Paint.Align.CENTER; isFakeBoldText = true; isAntiAlias = true
        },
    )
}

// ================================================================ result

@Composable
private fun TraceResult(s: TraceScore, seconds: Int, look: LevelLook) {
    val starsLabel = stringResource(R.string.motion_stars_cd, s.stars)
    Surface(shape = MaterialTheme.shapes.extraLarge, color = look.container, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(TtSpacing.s4), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
            Row(Modifier.semantics(mergeDescendants = true) { contentDescription = starsLabel }) {
                repeat(3) { i -> PopStar(i < s.stars, 200L * i) }
            }
            Text(
                stringResource(when (s.stars) { 3 -> R.string.tracing_cheer_3; 2 -> R.string.tracing_cheer_2; else -> R.string.tracing_cheer_1 }),
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, color = look.onContainer,
            )
            Text(stringResource(R.string.tracing_score_big, s.total, seconds), style = MaterialTheme.typography.bodyLarge, color = look.onContainer)
        }
    }
}

@Composable
private fun TraceReport(s: TraceScore, seconds: Int) {
    TtCard {
        Text(stringResource(R.string.tracing_report_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
        ReportRow(stringResource(R.string.tracing_report_coverage), s.coverage)
        ReportRow(stringResource(R.string.tracing_report_accuracy), s.accuracy)
        s.direction?.let { ReportRow(stringResource(R.string.tracing_report_direction), it) }
        s.order?.let { ReportRow(stringResource(R.string.tracing_report_order), it) }
        Text(stringResource(R.string.tracing_report_time, seconds), style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText, modifier = Modifier.padding(top = TtSpacing.s2))
        if (s.total < 100) {
            Text(
                stringResource(
                    when (s.weakest) {
                        TraceAspect.COVERAGE -> R.string.tracing_tip_coverage
                        TraceAspect.ACCURACY -> R.string.tracing_tip_accuracy
                        TraceAspect.DIRECTION -> R.string.tracing_tip_direction
                        TraceAspect.ORDER -> R.string.tracing_tip_order
                    },
                ),
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = TtSpacing.s2),
            )
        }
    }
}

@Composable
private fun ReportRow(label: String, value: Int) {
    Column(Modifier.fillMaxWidth().padding(top = TtSpacing.s2), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(stringResource(R.string.tracing_percent, value), style = MaterialTheme.typography.titleSmall)
        }
        LinearProgressIndicator(progress = { value / 100f }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).clearAndSetSemantics { })
    }
}

@Composable
private fun PopStar(filled: Boolean, delayMs: Long) {
    val scale = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(delayMs)
        scale.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessLow))
    }
    Icon(
        Icons.Filled.Star, contentDescription = null,
        tint = if (filled) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.surface,
        modifier = Modifier.size(60.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value },
    )
}
