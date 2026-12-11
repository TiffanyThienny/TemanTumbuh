package id.temantumbuh.app.ui.tracing

import android.os.SystemClock
import id.temantumbuh.app.ui.access.LocalActiveChildId
import id.temantumbuh.app.ui.access.ChildGate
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
            "line_diagonal_up" -> R.string.fig_line_diagonal_up
            "line_steps" -> R.string.fig_line_steps
            "line_hills" -> R.string.fig_line_hills
            "line_lightning" -> R.string.fig_line_lightning
            "shape_rectangle" -> R.string.fig_shape_rectangle
            "shape_oval" -> R.string.fig_shape_oval
            "shape_diamond" -> R.string.fig_shape_diamond
            "shape_semicircle" -> R.string.fig_shape_semicircle
            "shape_pentagon" -> R.string.fig_shape_pentagon
            "pic_tree" -> R.string.fig_pic_tree
            "pic_balloon" -> R.string.fig_pic_balloon
            "pic_icecream" -> R.string.fig_pic_icecream
            "pic_kite" -> R.string.fig_pic_kite
            else -> R.string.fig_pic_boat
        },
    )
}

// ================================================================ level map

/** How far a level is: drawings tried at least once, stars, and whether every drawing has been done. */
private class LevelStatus(val tried: Int, val total: Int, val stars: Int, val maxStars: Int) {
    val done: Boolean get() = tried >= total
}

private fun levelStatus(progress: TracingProgress, level: TraceLevel): LevelStatus {
    val figures = Figures.of(level.category)
    val best = figures.map { progress.bestStars(it.id) }
    return LevelStatus(best.count { it > 0 }, figures.size, best.sum(), figures.size * 3)
}

/** Tracing progress of the child the open screen belongs to ([ChildGate]); a new child starts from zero. */
@Composable
private fun rememberChildProgress(): TracingProgress {
    val context = LocalContext.current
    val childId = LocalActiveChildId.current ?: "no-child"
    return remember(context, childId) { TracingProgress.forChild(context, childId) }
}

@Composable
fun TracingHomeScreen(onBack: () -> Unit, onOpen: (TraceCategory) -> Unit) {
    val context = LocalContext.current
    val progress = rememberChildProgress()
    val version by progress.version.collectAsStateWithLifecycle()
    val statuses = remember(version) { TraceLevel.ALL.associateWith { levelStatus(progress, it) } }
    val unlocked = remember(version) { TraceLevel.ALL.associateWith { progress.isUnlocked(it.number) } }
    // The level to continue: the first open level that is not done yet.
    val current = TraceLevel.ALL.firstOrNull { unlocked[it] == true && statuses[it]?.done == false }
    val totalStars = statuses.values.sumOf { it.stars }
    val maxStars = statuses.values.sumOf { it.maxStars }
    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(R.string.tracing_title), onBack = onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            ContentWidth {
                Column(Modifier.fillMaxWidth().padding(TtSpacing.learningScreen), verticalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                            Text(stringResource(R.string.tracing_map_hello), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                            Text(stringResource(R.string.tracing_map_sub), style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText)
                        }
                        StarCount(totalStars, maxStars)
                    }
                    if (current != null) {
                        ContinueCard(current, statuses.getValue(current)) { onOpen(current.category) }
                    }
                    Text(stringResource(R.string.tracing_all_levels), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = TtSpacing.s2).semantics { heading() })
                    TraceLevel.ALL.forEach { level ->
                        val prev = if (level.number > 1) statuses.getValue(TraceLevel.of(level.number - 1)) else null
                        LevelRow(level, unlocked[level] == true, statuses.getValue(level), prev, isCurrent = level == current) { onOpen(level.category) }
                    }
                    Spacer(Modifier.height(TtSpacing.s2))
                    TtBanner(stringResource(R.string.tracing_parent_note), BadgeTone.INFO)
                }
            }
        }
    }
}

@Composable
private fun StarCount(stars: Int, max: Int) {
    val cd = stringResource(R.string.tracing_stars_progress, stars, max)
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.tertiaryContainer, modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = cd }) {
        Row(Modifier.padding(horizontal = TtSpacing.s3, vertical = TtSpacing.s2), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
            Icon(Icons.Filled.Star, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(20.dp))
            Text("$stars", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onTertiaryContainer)
        }
    }
}

/** The one level to continue, big and in the level colour. */
@Composable
private fun ContinueCard(level: TraceLevel, st: LevelStatus, onClick: () -> Unit) {
    val look = levelLook(level.number)
    val figures = Figures.of(level.category)
    Surface(shape = MaterialTheme.shapes.extraLarge, color = look.container, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(TtSpacing.s4), verticalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
                Box(Modifier.size(72.dp).background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.large), contentAlignment = Alignment.Center) {
                    FigurePreview(figures[st.tried.coerceAtMost(figures.lastIndex)], Modifier.size(48.dp), look.onContainer)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(R.string.tracing_continue_label), style = MaterialTheme.typography.labelLarge, color = look.onContainer)
                    Text(
                        stringResource(R.string.tracing_level_title_n, level.number, stringResource(categoryName(level.category))),
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = look.onContainer,
                    )
                    Text(stringResource(R.string.tracing_tried_progress, st.tried, st.total), style = MaterialTheme.typography.bodyMedium, color = look.onContainer)
                }
            }
            ThinProgress(st.tried.toFloat() / st.total, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.surface)
            TtPrimaryButton(stringResource(R.string.tracing_continue), onClick, Modifier.fillMaxWidth(), leadingIcon = Icons.Filled.PlayArrow)
        }
    }
}

/** One calm row per level: a coloured picture tile, the name, progress, and a done tick or a lock. */
@Composable
private fun LevelRow(level: TraceLevel, unlocked: Boolean, st: LevelStatus, prev: LevelStatus?, isCurrent: Boolean, onClick: () -> Unit) {
    val look = levelLook(level.number)
    val figures = Figures.of(level.category)
    val cs = MaterialTheme.colorScheme
    val muted = TtTheme.colors.mutedText
    Surface(
        onClick = onClick,
        enabled = unlocked,
        shape = MaterialTheme.shapes.large,
        color = cs.surface,
        border = BorderStroke(if (isCurrent) 2.dp else 1.dp, if (isCurrent) cs.primary else cs.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(TtSpacing.s3), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
            Box(
                Modifier.size(60.dp).background(if (unlocked) look.container else cs.surfaceVariant, MaterialTheme.shapes.medium),
                contentAlignment = Alignment.Center,
            ) {
                if (unlocked) FigurePreview(figures[figures.size / 2], Modifier.size(38.dp), look.onContainer)
                else Icon(Icons.Filled.Lock, contentDescription = null, tint = muted)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.tracing_level_n, level.number).uppercase(AppLocale.locale), style = MaterialTheme.typography.labelSmall, color = muted)
                Text(stringResource(categoryName(level.category)), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = if (unlocked) cs.onSurface else muted)
                if (unlocked) {
                    Text(stringResource(R.string.tracing_tried_progress, st.tried, st.total), style = MaterialTheme.typography.bodySmall, color = muted)
                    ThinProgress(st.tried.toFloat() / st.total, if (st.done) TtTheme.colors.success else cs.primary, cs.surfaceVariant)
                } else {
                    Text(
                        stringResource(R.string.tracing_locked, level.number - 1, prev?.tried ?: 0, prev?.total ?: 0),
                        style = MaterialTheme.typography.bodySmall, color = muted,
                    )
                }
            }
            if (unlocked && st.done) DoneBadge()
        }
    }
}

@Composable
private fun DoneBadge() {
    Surface(shape = CircleShape, color = TtTheme.colors.successContainer) {
        Row(Modifier.padding(horizontal = TtSpacing.s2, vertical = TtSpacing.s1), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = TtTheme.colors.onSuccessContainer, modifier = Modifier.size(16.dp))
            Text(stringResource(R.string.tracing_done_badge), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = TtTheme.colors.onSuccessContainer)
        }
    }
}

@Composable
private fun ThinProgress(value: Float, color: Color, track: Color) {
    LinearProgressIndicator(
        progress = { value.coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).clearAndSetSemantics { },
        color = color, trackColor = track, drawStopIndicator = {},
    )
}

// ================================================================ level: drawings

@Composable
fun TracingCategoryScreen(category: TraceCategory, onBack: () -> Unit, onOpenLevel: (TraceCategory) -> Unit = {}, onTrace: (String) -> Unit) {
    val context = LocalContext.current
    val progress = rememberChildProgress()
    val version by progress.version.collectAsStateWithLifecycle()
    val level = TraceLevel.forCategory(category)
    val look = levelLook(level.number)
    val figures = Figures.of(category)
    val best = remember(version) { figures.associate { it.id to progress.bestStars(it.id) } }
    val st = remember(version) { levelStatus(progress, level) }
    // Next drawing: the first one not tried yet. When every drawing is tried the level is done (no restart).
    val next = figures.firstOrNull { (best[it.id] ?: 0) == 0 }
    val nextLevel = if (level.number < TraceLevel.MAX) TraceLevel.of(level.number + 1) else null
    val nextOpen = remember(version) { nextLevel != null && progress.isUnlocked(nextLevel.number) }
    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(R.string.tracing_level_title_n, level.number, stringResource(categoryName(category))), onBack = onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            ContentWidth {
                Column(Modifier.fillMaxWidth().padding(TtSpacing.learningScreen), verticalArrangement = Arrangement.spacedBy(TtSpacing.s4)) {
                    Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.tracing_tried_progress, st.tried, st.total), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            StarCount(st.stars, st.maxStars)
                        }
                        ThinProgress(st.tried.toFloat() / st.total, if (st.done) TtTheme.colors.success else MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.surfaceVariant)
                    }
                    if (next != null) {
                        NextCard(next, look) { onTrace(next.id) }
                    } else {
                        LevelDoneCard(level, st, nextLevel?.takeIf { nextOpen }, onBack, onOpenLevel)
                    }
                    Text(stringResource(R.string.tracing_pick), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val columns = (maxWidth / 104.dp).toInt().coerceIn(3, 6)
                        Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                            figures.chunked(columns).forEach { row ->
                                Row(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                                    row.forEach { f ->
                                        FigureTile(f, best[f.id] ?: 0, look, suggested = f == next, modifier = Modifier.weight(1f)) { onTrace(f.id) }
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

/** The next drawing to try: one picture, its name and one start button. */
@Composable
private fun NextCard(next: Figure, look: LevelLook, onStart: () -> Unit) {
    val name = figureName(next)
    Surface(shape = MaterialTheme.shapes.extraLarge, color = look.container, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(TtSpacing.s4), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TtSpacing.s4)) {
            Box(Modifier.size(88.dp).background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.large), contentAlignment = Alignment.Center) {
                FigurePreview(next, Modifier.size(60.dp), look.onContainer)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                Text(stringResource(R.string.tracing_next_label), style = MaterialTheme.typography.labelLarge, color = look.onContainer)
                Text(name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = look.onContainer, maxLines = 1, overflow = TextOverflow.Ellipsis)
                TtPrimaryButton(stringResource(R.string.tracing_start), onStart, Modifier.fillMaxWidth(), leadingIcon = Icons.Filled.PlayArrow)
            }
        }
    }
}

/** Every drawing of the level was traced: say so, and point to the next level instead of starting over. */
@Composable
private fun LevelDoneCard(level: TraceLevel, st: LevelStatus, nextLevel: TraceLevel?, onBack: () -> Unit, onOpenLevel: (TraceCategory) -> Unit) {
    val c = TtTheme.colors
    Surface(shape = MaterialTheme.shapes.extraLarge, color = c.successContainer, modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }) {
        Column(Modifier.padding(TtSpacing.s4), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
            Box(Modifier.size(56.dp).background(c.success, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = c.onSuccess, modifier = Modifier.size(34.dp))
            }
            Text(stringResource(R.string.tracing_level_done_title, level.number), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = c.onSuccessContainer, textAlign = TextAlign.Center)
            Text(
                stringResource(if (st.stars >= st.maxStars) R.string.tracing_level_done_full else R.string.tracing_level_done_body, st.total),
                style = MaterialTheme.typography.bodyMedium, color = c.onSuccessContainer, textAlign = TextAlign.Center,
            )
            if (nextLevel != null) {
                TtPrimaryButton(
                    stringResource(R.string.tracing_go_level, nextLevel.number), { onOpenLevel(nextLevel.category) },
                    Modifier.fillMaxWidth(), leadingIcon = Icons.Filled.PlayArrow,
                )
            } else {
                TtPrimaryButton(stringResource(R.string.tracing_back_to_levels), onBack, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun FigureTile(f: Figure, stars: Int, look: LevelLook, suggested: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val name = figureName(f)
    val label = stringResource(if (suggested) R.string.tracing_tile_next_cd else R.string.tracing_tile_cd, name, stars)
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = cs.surface,
        border = BorderStroke(if (suggested) 2.dp else 1.dp, if (suggested) cs.primary else cs.outlineVariant),
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = label },
    ) {
        Column(Modifier.padding(TtSpacing.s2), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
            Box(
                Modifier.fillMaxWidth().aspectRatio(1f).background(if (stars > 0) look.container else cs.surfaceVariant.copy(alpha = 0.5f), MaterialTheme.shapes.medium),
                contentAlignment = Alignment.Center,
            ) {
                FigurePreview(f, Modifier.fillMaxSize().padding(TtSpacing.s4), if (stars > 0) look.onContainer else TtTheme.colors.mutedText)
            }
            Text(name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            Row { repeat(3) { i -> Icon(Icons.Filled.Star, null, Modifier.size(14.dp), tint = if (i < stars) cs.tertiary else cs.outlineVariant) } }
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
    val progress = rememberChildProgress()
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
                        // TT-043: the last drawing ends the level ("Selesai") instead of starting over at the first one.
                        val next = list.getOrNull(list.indexOf(figure) + 1)
                        if (next != null) TtPrimaryButton(stringResource(R.string.tracing_next_named, figureName(next)), { onNext(next.id) }, Modifier.fillMaxWidth())
                        else TtPrimaryButton(stringResource(R.string.tracing_finish_level), onBack, Modifier.fillMaxWidth(), leadingIcon = Icons.Filled.Check)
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
