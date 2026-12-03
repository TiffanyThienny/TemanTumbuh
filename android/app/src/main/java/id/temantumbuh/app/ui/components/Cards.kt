package id.temantumbuh.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import id.temantumbuh.app.R
import id.temantumbuh.app.ui.theme.TtBorderWidth
import id.temantumbuh.app.ui.theme.TtElevation
import id.temantumbuh.app.ui.theme.TtIconSize
import id.temantumbuh.app.ui.theme.TtRadius
import id.temantumbuh.app.ui.theme.TtSize
import id.temantumbuh.app.ui.theme.TtSpacing
import id.temantumbuh.app.ui.theme.TtTheme
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import id.temantumbuh.app.ui.common.UiText
import id.temantumbuh.app.ui.common.asString

/** Ownership state shown on a product card; only values the API returns (`access`). */
enum class OwnershipState { NONE, OWNED, VIA_SUBSCRIPTION }

/** Index into the placeholder palette for a stable key (e.g. category id), pure and unit-tested. */
fun placeholderIndex(key: String?, paletteSize: Int): Int =
    if (key.isNullOrEmpty() || paletteSize <= 0) 0 else Math.floorMod(key.hashCode(), paletteSize)

/** Placeholder palette (container + matching on-container text colour), all AA pairs from the theme. */
@Composable
fun placeholderColors(index: Int): Pair<Color, Color> {
    val c = TtTheme.colors
    val s = MaterialTheme.colorScheme
    val palette = listOf(
        s.secondaryContainer to s.onSecondaryContainer,
        s.tertiaryContainer to s.onTertiaryContainer,
        c.accentContainer to c.onAccentContainer,
        c.infoContainer to c.onInfoContainer,
    )
    return palette[Math.floorMod(index, palette.size)]
}

const val PLACEHOLDER_PALETTE_SIZE = 4

/**
 * Cover placeholder (16:9): category colour + the title's initial. The app has no image library
 * (TT-020 decision), so this is always drawn; it doubles as the error fallback.
 */
@Composable
fun CoverPlaceholder(title: String, colorKey: String?, modifier: Modifier = Modifier, shape: Shape = MaterialTheme.shapes.large) {
    val (bg, fg) = placeholderColors(placeholderIndex(colorKey, PLACEHOLDER_PALETTE_SIZE))
    Box(
        modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(shape).background(bg).clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Text(title.trim().take(1).uppercase(), style = MaterialTheme.typography.displaySmall, color = fg)
    }
}

/**
 * Material / product card. The cover area has a fixed 16:9 ratio and always shows a placeholder
 * (category colour + initial). [cover] is an optional slot drawn on top of the placeholder: the app
 * has no image-loading library yet, so callers leave it null (placeholder doubles as error fallback).
 */
@Composable
fun TtProductCard(
    title: String,
    priceText: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    meta: String? = null,
    ownership: OwnershipState = OwnershipState.NONE,
    placeholderKey: String? = null,
    cover: (@Composable BoxScope.() -> Unit)? = null,
) {
    val ownershipLabel = when (ownership) {
        OwnershipState.OWNED -> stringResource(R.string.ownership_owned)
        OwnershipState.VIA_SUBSCRIPTION -> stringResource(R.string.ownership_subscription)
        OwnershipState.NONE -> null
    }
    val a11y = listOfNotNull(title, subtitle, priceText, ownershipLabel, meta).joinToString(", ")
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = a11y },
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = TtElevation.level0),
        border = BorderStroke(TtBorderWidth.hairline, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box {
            CoverPlaceholder(title, placeholderKey, shape = RoundedCornerShape(topStart = TtRadius.lg, topEnd = TtRadius.lg))
            if (cover != null) Box(Modifier.matchParentSize()) { cover() }
            if (ownershipLabel != null) {
                TtBadge(
                    ownershipLabel,
                    if (ownership == OwnershipState.OWNED) BadgeTone.SUCCESS else BadgeTone.INFO,
                    modifier = Modifier.align(Alignment.TopEnd).padding(TtSpacing.s2),
                )
            }
        }
        Column(Modifier.padding(TtSpacing.cardPadding), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Text(priceText, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            meta?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText) }
        }
    }
}

/** Skeleton with the same shape as [TtProductCard]. */
@Composable
fun ProductCardSkeleton(modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = TtElevation.level0),
        border = BorderStroke(TtBorderWidth.hairline, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(MaterialTheme.colorScheme.surfaceVariant))
        Column(Modifier.padding(TtSpacing.cardPadding), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
            SkeletonBlock(Modifier.fillMaxWidth(0.8f), height = TtSpacing.s5)
            SkeletonBlock(Modifier.fillMaxWidth(0.5f))
            SkeletonBlock(Modifier.fillMaxWidth(0.35f), height = TtSpacing.s5)
        }
    }
}

/** Statistic card for real numbers only (value comes from the API). */
@Composable
fun TtStatCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Filled.Star,
    supporting: String? = null,
    onClick: (() -> Unit)? = null,
) {
    TtCard(modifier = modifier.semantics(mergeDescendants = true) {}, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer) {
                Icon(icon, contentDescription = null, modifier = Modifier.padding(TtSpacing.s2).size(TtIconSize.xl))
            }
            Spacer(Modifier.width(TtSpacing.s3))
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText)
                Text(value, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
                supporting?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText) }
            }
        }
    }
}

/** Read-only star row for a server rating (1..5); one element for TalkBack ("Rating 4 dari 5"). */
@Composable
fun RatingStars(rating: Int, modifier: Modifier = Modifier, size: Dp = TtIconSize.sm) {
    val r = rating.coerceIn(0, 5)
    val a11y = ratingDescription(r).asString()
    Row(modifier.clearAndSetSemantics { contentDescription = a11y }, verticalAlignment = Alignment.CenterVertically) {
        (1..5).forEach { n ->
            Icon(
                if (n <= r) Icons.Filled.Star else starOutline(),
                contentDescription = null,
                tint = if (n <= r) MaterialTheme.colorScheme.tertiary else TtTheme.colors.borderStrong,
                modifier = Modifier.size(size),
            )
        }
    }
}

/** TalkBack text for a rating (pure, unit-tested). */
fun ratingDescription(rating: Int): UiText = UiText.res(R.string.rating_a11y, rating.coerceIn(0, 5))

@Composable
private fun starOutline(): ImageVector = ImageVector.vectorResource(R.drawable.ic_tt_star_outline)

/**
 * Interactive 1..5 star input: each star is its own 48dp radio target ("3 bintang", selected state),
 * wraps on narrow dialogs, and the chosen value is repeated as text.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TtStarRatingInput(rating: Int, onRatingChange: (Int) -> Unit, modifier: Modifier = Modifier, label: String = stringResource(R.string.rating_input_label)) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
        FlowRow(Modifier.selectableGroup()) {
            (1..5).forEach { n ->
                val filled = n <= rating
                val starLabel = pluralStringResource(R.plurals.rating_star_a11y, n, n)
                Box(
                    Modifier
                        .sizeIn(minWidth = TtSize.minTouch, minHeight = TtSize.minTouch)
                        .clip(MaterialTheme.shapes.small)
                        .selectable(selected = rating == n, role = Role.RadioButton, onClick = { onRatingChange(n) })
                        .semantics { contentDescription = starLabel },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (filled) Icons.Filled.Star else starOutline(),
                        contentDescription = null,
                        tint = if (filled) MaterialTheme.colorScheme.tertiary else TtTheme.colors.borderStrong,
                        modifier = Modifier.size(TtIconSize.xl),
                    )
                }
            }
        }
        Text(if (rating in 1..5) stringResource(R.string.rating_value, rating) else stringResource(R.string.rating_none), style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText)
    }
}
