package id.temantumbuh.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import id.temantumbuh.app.R

import id.temantumbuh.app.domain.model.SIMULATION_DISCLAIMER
import id.temantumbuh.app.ui.common.UiState
import id.temantumbuh.app.ui.theme.TtBorderWidth
import id.temantumbuh.app.ui.theme.TtElevation
import id.temantumbuh.app.ui.theme.TtIconSize
import id.temantumbuh.app.ui.theme.TtPillShape
import id.temantumbuh.app.ui.theme.TtSize
import id.temantumbuh.app.ui.theme.TtSpacing
import id.temantumbuh.app.ui.theme.TtTheme

import androidx.compose.ui.res.stringResource
import id.temantumbuh.app.ui.common.UiText
import id.temantumbuh.app.ui.common.asString


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TtTopBar(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    TopAppBar(
        // The app bar has a fixed 64dp height: a second line is cut off at large font scales, so one line
        // with an ellipsis (TalkBack still reads the full title).
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() }) },
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back)) }
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
            actionIconContentColor = MaterialTheme.colorScheme.onSurface,
        ),
    )
}

@Composable
fun LoadingView(modifier: Modifier = Modifier) {
    val loading = stringResource(R.string.a11y_loading)
    Box(modifier.fillMaxSize().semantics { contentDescription = loading }, contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

/** Full-area error with a plain cause and "Coba Lagi" (design-system section 4, empty/loading/error states). */
@Composable
fun ErrorView(message: String, offline: Boolean, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(TtSpacing.s6),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(TtIconSize.xl))
        Spacer(Modifier.height(TtSpacing.s3))
        Text(
            stringResource(if (offline) R.string.error_offline else R.string.error_load_title),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(TtSpacing.s1))
        Text(
            if (offline) stringResource(R.string.error_offline_hint) else message,
            style = MaterialTheme.typography.bodyLarge,
            color = TtTheme.colors.mutedText,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        Spacer(Modifier.height(TtSpacing.s4))
        TtPrimaryButton(stringResource(R.string.action_retry), onClick = onRetry, leadingIcon = Icons.Filled.Refresh)
    }
}

/**
 * Empty state: icon, headline, optional one-line explanation and one optional action.
 * Existing callers pass only [message]; it is used as the headline.
 */
@Composable
fun EmptyView(
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    description: String? = null,
    icon: ImageVector = Icons.Filled.Info,
    /** Optional drawn illustration shown instead of [icon] (Design A empty states). */
    illustration: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = TtSpacing.s6, vertical = TtSpacing.s10),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (illustration != null) illustration()
        else Icon(icon, contentDescription = null, tint = TtTheme.colors.mutedText, modifier = Modifier.size(TtIconSize.xl))
        Spacer(Modifier.height(TtSpacing.s3))
        Text(
            message, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
            textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() },
        )
        if (description != null) {
            Spacer(Modifier.height(TtSpacing.s1))
            Text(description, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = TtTheme.colors.mutedText)
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(TtSpacing.s4))
            TtSecondaryButton(actionLabel, onClick = onAction)
        }
    }
}

@Composable
fun OfflineBanner() {
    Surface(color = TtTheme.colors.infoContainer, contentColor = TtTheme.colors.onInfoContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = TtSpacing.s4, vertical = TtSpacing.s2), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Info, contentDescription = null, modifier = Modifier.size(TtIconSize.md))
            Spacer(Modifier.width(TtSpacing.s2))
            Text(
                stringResource(R.string.offline_banner),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

/** Renders loading / error+retry / content, with an offline banner when content is cached. */
@Composable
fun <T> StateContent(
    state: UiState<T>,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    when (state) {
        UiState.Loading -> LoadingView(modifier)
        is UiState.Error -> ErrorView(state.message.asString(), state.offline, onRetry, modifier)
        is UiState.Success -> Column(modifier) {
            if (state.offline) OfflineBanner()
            content(state.data)
        }
    }
}

/**
 * "Simulasi AI · Mode Demo" label: required on every simulated preview and result.
 * Mustard fill, dashed tertiary outline, flask icon; TalkBack reads the full disclaimer.
 */
@Composable
fun SimulationBadge(modifier: Modifier = Modifier, large: Boolean = false) {
    val c = TtTheme.colors
    val a11y = stringResource(R.string.sim_badge_a11y)
    Row(
        modifier
            .clearAndSetSemantics { contentDescription = a11y }
            .background(c.simulationContainer, TtPillShape)
            .drawBehind {
                val stroke = TtBorderWidth.simulation.toPx()
                drawRoundRect(
                    color = c.simulationBorder,
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size = Size(size.width - stroke, size.height - stroke),
                    cornerRadius = CornerRadius(size.height / 2),
                    style = Stroke(width = stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(TtSpacing.s1.toPx(), TtBorderWidth.strong.toPx()))),
                )
            }
            .heightIn(min = TtSize.badgeHeight)
            .padding(horizontal = TtSpacing.s3, vertical = TtSpacing.s1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_tt_science), contentDescription = null, tint = c.onSimulation, modifier = Modifier.size(TtIconSize.sm))
        Spacer(Modifier.width(TtSpacing.s1))
        Text(
            stringResource(R.string.sim_badge),
            color = c.onSimulation,
            style = if (large) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium,
        )
    }
}

/** Visual tone of a [StatusBadge]; text always carries the meaning. */
enum class BadgeTone { SUCCESS, WARNING, ERROR, INFO, NEUTRAL }

fun statusTone(status: String): BadgeTone = when (status) {
    "PAID", "ACTIVE", "CONFIRMED", "APPROVED" -> BadgeTone.SUCCESS
    "PENDING", "PENDING_PAYMENT", "WAITING_CONFIRMATION", "REQUESTED" -> BadgeTone.WARNING
    "FAILED", "REJECTED", "NO_SHOW" -> BadgeTone.ERROR
    "REFUNDED", "COMPLETED" -> BadgeTone.INFO
    else -> BadgeTone.NEUTRAL
}

private fun toneIcon(tone: BadgeTone): ImageVector = when (tone) {
    BadgeTone.SUCCESS -> Icons.Filled.CheckCircle
    BadgeTone.WARNING -> Icons.Filled.DateRange
    BadgeTone.ERROR -> Icons.Filled.Warning
    BadgeTone.INFO -> Icons.Filled.Check
    BadgeTone.NEUTRAL -> Icons.Filled.Edit
}

/** Status badge for an API status enum: Indonesian text + icon + colour (never colour alone). */
@Composable
fun StatusBadge(status: String) = TtBadge(statusLabel(status), statusTone(status), icon = toneIcon(statusTone(status)))

/** Generic pill badge / status chip. [outlined] adds a borderStrong outline (e.g. UNPUBLISHED). */
@Composable
fun TtBadge(text: String, tone: BadgeTone = BadgeTone.NEUTRAL, modifier: Modifier = Modifier, icon: ImageVector? = null, outlined: Boolean = false) {
    val c = TtTheme.colors
    val (bg, fg) = when (tone) {
        BadgeTone.SUCCESS -> c.successContainer to c.onSuccessContainer
        BadgeTone.WARNING -> c.warningContainer to c.onWarningContainer
        BadgeTone.ERROR -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        BadgeTone.INFO -> c.infoContainer to c.onInfoContainer
        BadgeTone.NEUTRAL -> c.neutralContainer to MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier
            .background(bg, TtPillShape)
            .then(if (outlined) Modifier.border(TtBorderWidth.hairline, c.borderStrong, TtPillShape) else Modifier)
            .heightIn(min = TtSize.badgeHeight)
            .padding(horizontal = TtSpacing.s3, vertical = TtSpacing.s1 / 2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(TtIconSize.xs))
            Spacer(Modifier.width(TtSpacing.s1))
        }
        Text(text, color = fg, style = MaterialTheme.typography.labelMedium)
    }
}

/** Label of a server status (order, payment, booking, subscription); an unknown status is shown as is. */
fun statusText(status: String): UiText = when (status) {
    "PENDING" -> UiText.res(R.string.status_pending)
    "PAID" -> UiText.res(R.string.status_paid)
    "FAILED" -> UiText.res(R.string.status_failed)
    "EXPIRED" -> UiText.res(R.string.status_expired)
    "CANCELLED" -> UiText.res(R.string.status_cancelled)
    "REFUNDED" -> UiText.res(R.string.status_refunded)
    "ACTIVE" -> UiText.res(R.string.status_active)
    "PENDING_PAYMENT" -> UiText.res(R.string.status_pending_payment)
    "WAITING_CONFIRMATION" -> UiText.res(R.string.status_waiting_confirmation)
    "CONFIRMED" -> UiText.res(R.string.status_confirmed)
    "REJECTED" -> UiText.res(R.string.status_rejected)
    "COMPLETED" -> UiText.res(R.string.status_completed)
    "NO_SHOW" -> UiText.res(R.string.status_no_show)
    else -> UiText.raw(status)
}

@Composable
fun statusLabel(status: String): String = statusText(status).asString()

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleLarge, modifier = modifier.padding(vertical = TtSpacing.s2).semantics { heading() })
}

/**
 * Card (Design A "Warm Nature Minimalist", TT-027): surface, radius lg (16), 1dp hairline outline, no
 * shadow, padding 16. Clickable cards are one touch target.
 */
@Composable
fun TtCard(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.surface, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = MaterialTheme.shapes.large
    val colors = CardDefaults.cardColors(containerColor = color)
    val elevation = CardDefaults.cardElevation(defaultElevation = TtElevation.level0, pressedElevation = TtElevation.level0)
    val border = BorderStroke(TtBorderWidth.hairline, MaterialTheme.colorScheme.outlineVariant)
    if (onClick != null) {
        Card(onClick = onClick, modifier = modifier.fillMaxWidth(), shape = shape, colors = colors, elevation = elevation, border = border) {
            Column(Modifier.padding(TtSpacing.cardPadding), content = content)
        }
    } else {
        Card(modifier = modifier.fillMaxWidth(), shape = shape, colors = colors, elevation = elevation, border = border) {
            Column(Modifier.padding(TtSpacing.cardPadding), content = content)
        }
    }
}

/** [ErrorBanner] for a message produced outside the UI (ViewModel, error mapping). */
@Composable
fun ErrorBanner(message: UiText, onDismiss: (() -> Unit)? = null) = ErrorBanner(message.asString(), onDismiss)

/** Form-level or inline error message (assertive live region, icon + text). */
@Composable
fun ErrorBanner(message: String, onDismiss: (() -> Unit)? = null) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = TtSpacing.s3, top = TtSpacing.s3, bottom = TtSpacing.s3, end = if (onDismiss == null) TtSpacing.s3 else TtSpacing.s0), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Warning, contentDescription = null, modifier = Modifier.size(TtIconSize.md))
            Spacer(Modifier.width(TtSpacing.s2))
            Text(message, modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Assertive })
            if (onDismiss != null) {
                IconButton(onClick = onDismiss) { Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.a11y_close_message)) }
            }
        }
    }
}

/**
 * Info / success / warning banner (container + onContainer + icon), optionally with one text action.
 *
 * [live] makes the text a polite live region. Keep it off (default) for static information that is part
 * of the screen, so TalkBack does not announce it on every entry or recomposition; turn it on only for
 * status that appears in response to an action or an asynchronous result (success, failure, offline).
 */
@Composable
fun TtBanner(
    message: String,
    tone: BadgeTone,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    actionLoading: Boolean = false,
    live: Boolean = false,
) {
    val c = TtTheme.colors
    val (bg, fg) = when (tone) {
        BadgeTone.SUCCESS -> c.successContainer to c.onSuccessContainer
        BadgeTone.WARNING -> c.warningContainer to c.onWarningContainer
        BadgeTone.ERROR -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        BadgeTone.INFO -> c.infoContainer to c.onInfoContainer
        BadgeTone.NEUTRAL -> c.neutralContainer to MaterialTheme.colorScheme.onSurface
    }
    val processing = stringResource(R.string.a11y_processing)
    Surface(color = bg, contentColor = fg, shape = MaterialTheme.shapes.medium, modifier = modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(start = TtSpacing.s3, top = TtSpacing.s3, bottom = TtSpacing.s3, end = if (actionLabel != null) TtSpacing.s1 else TtSpacing.s3),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(toneIcon(tone).takeIf { tone != BadgeTone.NEUTRAL } ?: Icons.Filled.Info, contentDescription = null, modifier = Modifier.size(TtIconSize.md))
            Spacer(Modifier.width(TtSpacing.s2))
            Text(message, modifier = Modifier.weight(1f).then(if (live) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier))
            if (actionLabel != null && onAction != null) {
                TextButton(
                    onClick = { if (!actionLoading) onAction() },
                    modifier = Modifier.heightIn(min = TtSize.minTouch).semantics { if (actionLoading) stateDescription = processing },
                    colors = ButtonDefaults.textButtonColors(contentColor = fg),
                ) {
                    if (actionLoading) CircularProgressIndicator(Modifier.size(TtIconSize.md), strokeWidth = TtBorderWidth.strong, color = fg)
                    else Text(actionLabel, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

/**
 * The "Simulasi AI · Mode Demo" badge as a button: tapping opens [SimulationInfoSheet].
 * One 48dp target; TalkBack hears the full disclaimer plus the hint.
 */
@Composable
fun SimulationBadgeButton(onClick: () -> Unit, modifier: Modifier = Modifier, large: Boolean = false) {
    val a11y = stringResource(R.string.sim_badge_button_a11y)
    Row(
        modifier
            .heightIn(min = TtSize.minTouch)
            .clip(TtPillShape)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.sim_badge_click_label), onClick = onClick)
            // clickable (above) keeps its click action and role; only the badge's inner semantics are replaced.
            .clearAndSetSemantics { contentDescription = a11y }
            .padding(vertical = TtSpacing.s1),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SimulationBadge(large = large)
        Spacer(Modifier.width(TtSpacing.s1))
        Icon(Icons.Filled.Info, contentDescription = null, tint = TtTheme.colors.onSimulation, modifier = Modifier.size(TtIconSize.md))
    }
}

/** Bottom sheet explaining the simulation (product rule: honest labelling, ADR 0008). */
@Composable
fun SimulationInfoSheet(onDismiss: () -> Unit, disclaimer: String = SIMULATION_DISCLAIMER) {
    TtBottomSheet(
        title = stringResource(R.string.sim_info_title),
        onDismiss = onDismiss,
        footer = { TtPrimaryButton(stringResource(R.string.action_understood), onClick = onDismiss, modifier = Modifier.fillMaxWidth()) },
    ) {
        SimulationBadge(large = true)
        Spacer(Modifier.height(TtSpacing.s3))
        Text(simulationDisclaimerText(disclaimer).asString(), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(TtSpacing.s3))
        SimulationInfoPoint(stringResource(R.string.sim_info_point_no_ai))
        SimulationInfoPoint(stringResource(R.string.sim_info_point_camera))
        SimulationInfoPoint(stringResource(R.string.sim_info_point_parent))
        Spacer(Modifier.height(TtSpacing.s2))
    }
}

/**
 * The required disclaimer is always shown, even when the server sends an empty text (pure, unit-tested).
 * The standard (Indonesian) server text is shown in the app language; any other server text as is.
 */
fun simulationDisclaimerText(serverText: String?): UiText {
    val text = serverText?.trim()
    return if (text.isNullOrEmpty() || text == SIMULATION_DISCLAIMER) UiText.res(R.string.sim_disclaimer) else UiText.raw(text)
}

@Composable
private fun SimulationInfoPoint(text: String) {
    Row(Modifier.padding(vertical = TtSpacing.s1), verticalAlignment = Alignment.Top) {
        Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(TtIconSize.md))
        Spacer(Modifier.width(TtSpacing.s2))
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Menu row (icon, label, optional description, chevron): one >= 56dp touch target. */
@Composable
fun TtListRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    iconRes: Int? = null,
    description: String? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = TtSize.listItemMin)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = TtSpacing.s4, vertical = TtSpacing.s2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            icon != null -> Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(TtIconSize.lg))
            iconRes != null -> Icon(painterResource(iconRes), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(TtIconSize.lg))
        }
        if (icon != null || iconRes != null) Spacer(Modifier.width(TtSpacing.s4))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            description?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText) }
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = TtTheme.colors.mutedText)
    }
}

/** Group of [TtListRow]s on one card with hairline dividers, under an optional section title. */
@Composable
fun TtListGroup(title: String?, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth()) {
        if (title != null) TtSectionLabel(title, Modifier.padding(start = TtSpacing.s1, bottom = TtSpacing.s2))
        Card(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = TtElevation.level0),
            border = BorderStroke(TtBorderWidth.hairline, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) { Column(content = content) }
    }
}

@Composable
fun TtListDivider() = HorizontalDivider(Modifier.padding(start = TtSpacing.s4), color = MaterialTheme.colorScheme.outlineVariant)

/**
 * Title + trailing element (status badge, "Semua" link, …) on one line when both fit, otherwise the
 * trailing element wraps below the title. A weighted title next to a wide badge used to shrink to a
 * few dp (or to nothing) at large font scales on 320–360dp phones.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TtTitleRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(TtSpacing.s1),
    ) { content() }
}

/** [TtTitleRow] with a text title (gap to the trailing element kept by end padding). */
@Composable
fun TtTitleRow(
    title: String,
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.titleMedium,
    isHeading: Boolean = false,
    trailing: @Composable () -> Unit,
) {
    TtTitleRow(modifier) {
        Text(
            title, style = style,
            modifier = Modifier.align(Alignment.CenterVertically).padding(end = TtSpacing.s2)
                .then(if (isHeading) Modifier.semantics { heading() } else Modifier),
        )
        Box(Modifier.align(Alignment.CenterVertically)) { trailing() }
    }
}

/** Centered block with a max readable width (tablets / landscape); fills the width on phones. */
@Composable
fun ContentWidth(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = TtSize.contentMaxWidth).fillMaxWidth(), content = content)
    }
}

