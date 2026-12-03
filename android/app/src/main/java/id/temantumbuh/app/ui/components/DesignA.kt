package id.temantumbuh.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import id.temantumbuh.app.R


import id.temantumbuh.app.data.demo.DateRange
import id.temantumbuh.app.ui.theme.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import id.temantumbuh.app.domain.AppLocale
import java.util.Locale
import androidx.compose.ui.res.stringResource
import id.temantumbuh.app.ui.common.UiText
import id.temantumbuh.app.ui.common.asString

// Shared Design A "Warm Nature Minimalist" components (TT-027 phase 2). Hairline 1dp outlines, radius 12–16,
// uppercase section labels, Nunito, 48dp+ touch targets, theme tokens only. S3–S5 reuse these.

/** Uppercase small section label ("KEGIATAN BELAJAR"); a heading. TalkBack reads the normal-case text. */
@Composable
fun TtSectionLabel(text: String, modifier: Modifier = Modifier, color: Color = TtTheme.colors.mutedText) {
    Text(
        text.uppercase(AppLocale.locale),
        style = TtTypeA.sectionLabel,
        color = color,
        modifier = modifier.clearAndSetSemantics { contentDescription = text; heading() },
    )
}

/** One surface (radius lg, hairline outline) holding compact rows separated by [TtListDivider]. */
@Composable
fun TtRowGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(TtBorderWidth.hairline, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth(),
    ) { Column(content = content) }
}

/**
 * Compact list row (>= 56dp): optional leading element, title, optional meta line, optional trailing
 * element and a chevron when clickable. The whole row is one touch target.
 */
@Composable
fun TtCompactRow(
    title: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    meta: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    clickLabel: String? = null,
    showChevron: Boolean = onClick != null,
    titleMaxLines: Int = 2,
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = TtSize.listItemMin)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = clickLabel, onClick = onClick) else Modifier)
            .padding(horizontal = TtSpacing.s4, vertical = TtSpacing.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) { leading(); Spacer(Modifier.width(TtSpacing.s3)) }
        Column(Modifier.weight(1f).padding(end = TtSpacing.s2)) {
            Text(title, style = TtTypeA.rowTitle, maxLines = titleMaxLines, overflow = TextOverflow.Ellipsis)
            if (meta != null) Text(meta, style = MaterialTheme.typography.bodySmall.copy(fontSize = MaterialTheme.typography.bodyMedium.fontSize), color = TtTheme.colors.mutedText)
        }
        if (trailing != null) Box(Modifier.padding(end = if (showChevron) TtSpacing.s1 else TtSpacing.s0)) { trailing() }
        if (showChevron) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = TtTheme.colors.mutedText)
    }
}

/**
 * Filter chip (Design A): 40dp pill inside a 48dp touch target; selected = Forest Green fill + white text,
 * otherwise surface with a strong hairline outline. TalkBack reads the selected state.
 */
@Composable
fun TtFilterChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, leadingIcon: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    val state = stringResource(if (selected) R.string.a11y_selected else R.string.a11y_not_selected)
    Surface(
        selected = selected,
        onClick = onClick,
        shape = TtPillShape,
        color = if (selected) cs.primary else cs.surface,
        contentColor = if (selected) cs.onPrimary else cs.onSurface,
        border = if (selected) null else BorderStroke(TtBorderWidth.hairline, TtTheme.colors.borderStrong),
        modifier = modifier.semantics { stateDescription = state },
    ) {
        Row(
            Modifier.heightIn(min = TtSize.chipHeight).padding(horizontal = TtSpacing.s4),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingIcon) {
                Icon(Icons.Filled.DateRange, contentDescription = null, modifier = Modifier.size(TtIconSize.sm))
                Spacer(Modifier.width(TtSpacing.s1))
            }
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

/**
 * Segmented control: neutral track, the selected segment filled Forest Green. [selectedIndex] -1 = none
 * (e.g. a custom date range is active). Each segment is >= 48dp tall including the track.
 */
@Composable
fun TtSegmented(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    groupLabel: String? = null,
    fill: Boolean = true,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier
            .then(if (fill) Modifier.fillMaxWidth() else Modifier)
            .background(TtTheme.colors.neutralContainer, MaterialTheme.shapes.medium)
            .padding(TtSpacing.s1)
            .selectableGroup()
            .semantics { if (groupLabel != null) contentDescription = groupLabel },
        horizontalArrangement = Arrangement.spacedBy(TtSpacing.s1),
    ) {
        options.forEachIndexed { i, label ->
            val on = i == selectedIndex
            Surface(
                selected = on,
                onClick = { onSelect(i) },
                shape = MaterialTheme.shapes.small,
                color = if (on) cs.primary else Color.Transparent,
                contentColor = if (on) cs.onPrimary else cs.onSurfaceVariant,
                modifier = (if (fill) Modifier.weight(1f) else Modifier).semantics { role = Role.RadioButton },
            ) {
                Box(Modifier.heightIn(min = TtSize.chipHeight).padding(horizontal = TtSpacing.s3), contentAlignment = Alignment.Center) {
                    Text(label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 1)
                }
            }
        }
    }
}

/** Sort menu: an outlined 40dp button with the current choice; the menu lists [options] with a check. */
@Composable
fun <T> TtSortMenu(
    options: List<TtOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    label: String = stringResource(R.string.sort_label),
) {
    var open by remember { mutableStateOf(false) }
    val current = options.firstOrNull { it.value == selected }?.label.orEmpty()
    val a11y = stringResource(R.string.sort_a11y, label, current)
    Box(modifier) {
        Surface(
            onClick = { open = true },
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(TtBorderWidth.hairline, TtTheme.colors.borderStrong),
            modifier = Modifier.semantics { contentDescription = a11y },
        ) {
            Row(Modifier.heightIn(min = TtSize.chipHeight).padding(start = TtSpacing.s3, end = TtSpacing.s2), verticalAlignment = Alignment.CenterVertically) {
                Text(current, style = MaterialTheme.typography.labelLarge)
                Icon(Icons.Filled.ArrowDropDown, contentDescription = null, modifier = Modifier.size(TtIconSize.md))
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = MaterialTheme.colorScheme.surface) {
            options.forEach { o ->
                DropdownMenuItem(
                    text = { Text(o.label, style = MaterialTheme.typography.bodyLarge) },
                    onClick = { open = false; onSelect(o.value) },
                    leadingIcon = { if (o.value == selected) Icon(Icons.Filled.Check, contentDescription = null) else Spacer(Modifier.size(TtIconSize.lg)) },
                    modifier = Modifier.heightIn(min = TtSize.minTouch),
                )
            }
        }
    }
}

/** Dashed mustard outline used by the simulation tag and the demo banner. */
private fun Modifier.dashedOutline(color: Color, radius: Dp? = null): Modifier = drawBehind {
    val stroke = TtBorderWidth.simulation.toPx()
    drawRoundRect(
        color = color,
        topLeft = Offset(stroke / 2, stroke / 2),
        size = Size(size.width - stroke, size.height - stroke),
        cornerRadius = CornerRadius(radius?.toPx() ?: (size.height / 2)),
        style = Stroke(width = stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(TtSpacing.s1.toPx(), TtBorderWidth.strong.toPx()))),
    )
}


/**
 * "Simulasi" tag for every local simulated record (orders, bookings, learning progress, ADR 0017).
 * Same mustard + dashed style as the AI simulation badge, so simulated data never looks verified.
 */
@Composable
fun TtSimulatedTag(modifier: Modifier = Modifier, text: String = stringResource(R.string.demo_simulated_tag)) {
    val c = TtTheme.colors
    val a11y = if (text == stringResource(R.string.demo_simulated_tag)) stringResource(R.string.demo_simulated_tag_a11y) else text
    Box(
        modifier
            .clearAndSetSemantics { contentDescription = a11y }
            .background(c.simulationContainer, TtPillShape)
            .dashedOutline(c.simulationBorder)
            .heightIn(min = TtSize.badgeHeight)
            .padding(horizontal = TtSpacing.s2),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = c.onSimulation, maxLines = 1)
    }
}

/** Status tag (Design A): text + tone colour, never colour alone. Thin wrapper over [TtBadge]. */
@Composable
fun TtStatusTag(text: String, tone: BadgeTone, modifier: Modifier = Modifier) = TtBadge(text, tone, modifier)

/** "Mode Demo · tanpa pembayaran sungguhan" banner for purchase and booking screens in demo mode. */
@Composable
fun TtDemoBanner(modifier: Modifier = Modifier, text: String = stringResource(R.string.demo_payment_banner)) {
    val c = TtTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .background(c.simulationContainer, MaterialTheme.shapes.medium)
            .dashedOutline(c.simulationBorder, TtRadius.md)
            .heightIn(min = TtSize.minTouch)
            .padding(horizontal = TtSpacing.s3, vertical = TtSpacing.s2)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_tt_science), contentDescription = null, tint = c.onSimulation, modifier = Modifier.size(TtIconSize.md))
        Spacer(Modifier.width(TtSpacing.s2))
        Text(text, style = MaterialTheme.typography.labelLarge, color = c.onSimulation)
    }
}

/** Thin rounded progress bar (Design A): primary on the neutral track, no stop indicator. Decorative. */
@Composable
fun TtProgressBar(fraction: Float, modifier: Modifier = Modifier, height: Dp = TtSpacing.s2) {
    LinearProgressIndicator(
        progress = { fraction.coerceIn(0f, 1f) },
        modifier = modifier.fillMaxWidth().height(height).clip(TtPillShape).clearAndSetSemantics { },
        color = MaterialTheme.colorScheme.primary,
        trackColor = TtTheme.colors.neutralContainer,
        gapSize = TtSpacing.s0,
        drawStopIndicator = {},
    )
}

/**
 * Sage panel row "Belajar bersama · Nara · ±5 tahun ›" that opens the child switcher (>= 48dp).
 * [label] is the small lead text, [value] the child.
 */
@Composable
fun TtChildSwitcher(label: String, value: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(cs.secondaryContainer)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.child_switch_click_label), onClick = onClick)
            .heightIn(min = TtSize.minTouch)
            .padding(horizontal = TtSpacing.s4, vertical = TtSpacing.s2)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = cs.onSecondaryContainer)
        Spacer(Modifier.width(TtSpacing.s2))
        Text(value, style = TtTypeA.rowTitle, color = cs.onSecondaryContainer, modifier = Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = cs.onSecondaryContainer)
    }
}

/** Parent guidance strip (sage) under a selected learning panel. */
@Composable
fun TtGuidanceStrip(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(horizontal = TtSpacing.s4, vertical = TtSpacing.s3),
    )
}

// ---------------------------------------------------------------- date range

/** Date-range presets of list filters. */
enum class DatePreset { LAST_7, LAST_30, ALL, CUSTOM }

/** Filter selection: a preset, or a custom inclusive from–to (pure; resolved against "today"). */
data class DateRangeSelection(val preset: DatePreset = DatePreset.ALL, val from: LocalDate? = null, val to: LocalDate? = null) {
    fun resolve(today: LocalDate): DateRange = when (preset) {
        DatePreset.LAST_7 -> DateRange.lastDays(7, today)
        DatePreset.LAST_30 -> DateRange.lastDays(30, today)
        DatePreset.ALL -> DateRange.ALL
        DatePreset.CUSTOM -> DateRange(from, to)
    }

    companion object {
        /** Custom range; the bounds are swapped when [a] is after [b]. */
        fun custom(a: LocalDate?, b: LocalDate?): DateRangeSelection =
            if (a != null && b != null && a.isAfter(b)) DateRangeSelection(DatePreset.CUSTOM, b, a) else DateRangeSelection(DatePreset.CUSTOM, a, b)
    }
}

// Month names follow the app language (AppLocale, TT-030 A2).
private val dayFmt get() = DateTimeFormatter.ofPattern("d", AppLocale.locale)
private val dayMonthFmt get() = DateTimeFormatter.ofPattern("d MMM", AppLocale.locale)
private val fullFmt get() = DateTimeFormatter.ofPattern("d MMM yyyy", AppLocale.locale)

/** "22–29 Nov 2026", "28 Okt – 3 Nov 2026", "sejak 1 Nov 2026", "semua tanggal" (pure, unit-tested). */
fun dateRangeText(range: DateRange): UiText {
    val from = range.from
    val to = range.to
    return when {
        from == null && to == null -> UiText.res(R.string.date_range_all)
        from == null -> UiText.res(R.string.date_range_until, to!!.format(fullFmt))
        to == null -> UiText.res(R.string.date_range_since, from.format(fullFmt))
        from == to -> UiText.raw(from.format(fullFmt))
        from.year == to.year && from.month == to.month -> UiText.raw("${from.format(dayFmt)}–${to.format(fullFmt)}")
        from.year == to.year -> UiText.raw("${from.format(dayMonthFmt)} – ${to.format(fullFmt)}")
        else -> UiText.raw("${from.format(fullFmt)} – ${to.format(fullFmt)}")
    }
}

/** Preset labels in display order ([DatePreset.CUSTOM] has its own chip). */
val DATE_PRESET_LABELS = listOf(DatePreset.LAST_7 to R.string.date_preset_7, DatePreset.LAST_30 to R.string.date_preset_30, DatePreset.ALL to R.string.date_preset_all)

/** Label of the compact date filter button (pure): "Semua tanggal" for no range, otherwise the range text. */
fun dateFilterLabel(selection: DateRangeSelection, today: LocalDate): UiText {
    val r = selection.resolve(today)
    return if (r.from == null && r.to == null) UiText.res(R.string.date_filter_all) else dateRangeText(r)
}

/**
 * Compact date filter (TT-033, replaces the 7 hari / 30 hari / Semua bar on Riwayat transaksi): one pill button
 * with a calendar icon showing "Semua tanggal" or the chosen range; tapping opens [TtDateRangePickerDialog],
 * whose "Semua tanggal" clears the range ([DatePreset.ALL]). >= 48dp touch target, name and value announced.
 */
@Composable
fun TtDateFilterButton(
    selection: DateRangeSelection,
    onChange: (DateRangeSelection) -> Unit,
    today: LocalDate,
    modifier: Modifier = Modifier,
) {
    var picker by remember { mutableStateOf(false) }
    val active = selection.resolve(today).let { it.from != null || it.to != null }
    val label = dateFilterLabel(selection, today).asString()
    val a11y = stringResource(R.string.date_filter_a11y, label)
    val cs = MaterialTheme.colorScheme
    Surface(
        onClick = { picker = true },
        shape = MaterialTheme.shapes.small,
        color = if (active) cs.secondaryContainer else cs.surface,
        contentColor = if (active) cs.onSecondaryContainer else cs.onSurface,
        border = BorderStroke(TtBorderWidth.hairline, TtTheme.colors.borderStrong),
        modifier = modifier.heightIn(min = TtSize.chipHeight).semantics { contentDescription = a11y },
    ) {
        Row(Modifier.heightIn(min = TtSize.chipHeight).padding(start = TtSpacing.s2, end = TtSpacing.s3), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.DateRange, contentDescription = null, modifier = Modifier.size(TtIconSize.sm))
            Spacer(Modifier.width(TtSpacing.s1))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
    if (picker) {
        TtDateRangePickerDialog(
            initial = selection.resolve(today),
            today = today,
            onConfirm = { from, to -> picker = false; onChange(DateRangeSelection.custom(from, to)) },
            onDismiss = { picker = false },
            onClear = { picker = false; onChange(DateRangeSelection(DatePreset.ALL)) },
        )
    }
}

private fun LocalDate.utcMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
private fun Long.utcDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

/** Custom from–to picker (Material DateRangePicker in a dialog); dates after [today] are not selectable. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TtDateRangePickerDialog(
    initial: DateRange,
    today: LocalDate,
    onConfirm: (LocalDate?, LocalDate?) -> Unit,
    onDismiss: () -> Unit,
    /** Optional "Semua tanggal" action that clears the range (TT-033). */
    onClear: (() -> Unit)? = null,
) {
    val last = today.utcMillis()
    val state = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initial.from?.utcMillis(),
        initialSelectedEndDateMillis = initial.to?.utcMillis(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= last
            override fun isSelectableYear(year: Int) = year <= today.year
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TtTextButton(
                stringResource(R.string.action_apply),
                onClick = {
                    val from = state.selectedStartDateMillis?.utcDate()
                    onConfirm(from, state.selectedEndDateMillis?.utcDate() ?: from)
                },
                enabled = state.selectedStartDateMillis != null,
            )
        },
        dismissButton = {
            Row {
                if (onClear != null) TtTextButton(stringResource(R.string.date_filter_all), onClick = onClear)
                TtTextButton(stringResource(R.string.action_cancel), onClick = onDismiss)
            }
        },
        colors = DatePickerDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        DateRangePicker(
            state = state,
            modifier = Modifier.weight(1f),
            title = { Text(stringResource(R.string.date_range_picker_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = TtSpacing.s6, top = TtSpacing.s4)) },
            showModeToggle = true,
        )
    }
}
