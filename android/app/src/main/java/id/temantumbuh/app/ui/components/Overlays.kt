package id.temantumbuh.app.ui.components

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.DialogProperties
import id.temantumbuh.app.ui.theme.TtElevation
import id.temantumbuh.app.ui.theme.TtIconSize
import id.temantumbuh.app.ui.theme.TtMotion
import id.temantumbuh.app.ui.theme.TtSize
import id.temantumbuh.app.ui.theme.TtSpacing
import id.temantumbuh.app.ui.theme.TtTheme
import id.temantumbuh.app.ui.theme.rememberReducedMotion
import androidx.compose.ui.res.stringResource
import id.temantumbuh.app.R

/**
 * Modal bottom sheet: scrim token (cocoa 40%), radius xl, drag handle, close button, dismiss by
 * swipe, back or tapping the scrim. Content scrolls and respects the IME.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TtBottomSheet(
    title: String,
    onDismiss: () -> Unit,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = MaterialTheme.shapes.extraLarge.copy(bottomStart = androidx.compose.foundation.shape.CornerSize(TtSpacing.s0), bottomEnd = androidx.compose.foundation.shape.CornerSize(TtSpacing.s0)),
        containerColor = MaterialTheme.colorScheme.surface,
        scrimColor = TtTheme.colors.scrim,
        tonalElevation = TtElevation.level0,
    ) {
        Column(Modifier.fillMaxWidth().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(start = TtSpacing.s4, end = TtSpacing.s1), verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).semantics { heading() })
                IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close)) }
            }
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = TtSpacing.s4),
                content = content,
            )
            if (footer != null) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(Modifier.fillMaxWidth().padding(TtSpacing.s4), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2), content = footer)
            }
        }
    }
}

/**
 * Confirmation dialog: title = the action, body = consequence, confirm = action verb.
 * [destructive] uses the destructive button style. [confirmLoading] blocks repeat taps.
 */
@Composable
fun TtConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissLabel: String = stringResource(R.string.action_cancel),
    destructive: Boolean = false,
    confirmLoading: Boolean = false,
    icon: ImageVector? = null,
    confirmEnabled: Boolean = true,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = { if (!confirmLoading) onDismiss() },
        icon = icon?.let { { Icon(it, contentDescription = null) } },
        title = { Text(title, modifier = Modifier.semantics { heading() }) },
        text = {
            // Extra content (e.g. a reason field or a rating) scrolls with the body on small screens.
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
                Text(body)
                content?.invoke(this)
            }
        },
        confirmButton = {
            TtButton(
                confirmLabel, onClick = onConfirm,
                variant = if (destructive) TtButtonVariant.DESTRUCTIVE else TtButtonVariant.PRIMARY,
                loading = confirmLoading,
                enabled = confirmEnabled,
            )
        },
        dismissButton = { TtTextButton(dismissLabel, onClick = onDismiss, enabled = !confirmLoading) },
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = TtElevation.level0,
        properties = DialogProperties(dismissOnClickOutside = !confirmLoading, dismissOnBackPress = !confirmLoading),
    )
}

/** Snackbar host with the neutral (inverse surface) style; TalkBack announces snackbars itself. */
@Composable
fun TtSnackbarHost(hostState: SnackbarHostState, modifier: Modifier = Modifier) {
    SnackbarHost(hostState, modifier.widthIn(max = TtSize.dialogMaxWidth)) { data ->
        Snackbar(
            snackbarData = data,
            shape = MaterialTheme.shapes.medium,
            containerColor = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            actionColor = MaterialTheme.colorScheme.inversePrimary,
            dismissActionContentColor = MaterialTheme.colorScheme.inverseOnSurface,
        )
    }
}

/** Skeleton block (surfaceVariant). Shimmers at 1.2s; static when the user removed animations. */
@Composable
fun SkeletonBlock(modifier: Modifier = Modifier, height: Dp = TtSpacing.s4) {
    val reduced = rememberReducedMotion()
    val alpha = if (reduced) 1f else {
        val t = rememberInfiniteTransition(label = "skeleton")
        t.animateFloat(
            initialValue = 1f, targetValue = 0.5f,
            animationSpec = infiniteRepeatable(tween(TtMotion.shimmer / 2, easing = LinearEasing), RepeatMode.Reverse),
            label = "skeletonAlpha",
        ).value
    }
    Box(modifier.fillMaxWidth().height(height).alpha(alpha).background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.small))
}

/** Loading skeleton for card lists; announced once as "Memuat". */
@Composable
fun SkeletonList(modifier: Modifier = Modifier, count: Int = 3) {
    val loading = stringResource(R.string.a11y_loading)
    Column(
        modifier.fillMaxWidth().padding(TtSpacing.screen).semantics(mergeDescendants = true) { contentDescription = loading },
        verticalArrangement = Arrangement.spacedBy(TtSpacing.cardGap),
    ) {
        repeat(count) {
            TtCard {
                SkeletonBlock(Modifier.fillMaxWidth(0.7f), height = TtSpacing.s5)
                Spacer(Modifier.height(TtSpacing.s2))
                SkeletonBlock(Modifier.fillMaxWidth(0.4f))
                Spacer(Modifier.height(TtSpacing.s2))
                SkeletonBlock(Modifier.fillMaxWidth(0.55f))
            }
        }
    }
}

/** Bottom navigation item with token colours (active pill primaryContainer, text always shown). */
@Composable
fun RowScope.TtNavItem(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit, badgeCount: Int = 0) {
    NavigationBarItem(
        selected = selected,
        onClick = onClick,
        icon = {
            if (badgeCount > 0) {
                BadgedBox(badge = { Badge { Text(if (badgeCount > 99) "99+" else badgeCount.toString()) } }) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(TtIconSize.lg))
                }
            } else {
                Icon(icon, contentDescription = null, modifier = Modifier.size(TtIconSize.lg))
            }
        },
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium) },
        alwaysShowLabel = true,
        colors = NavigationBarItemDefaults.colors(
            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedTextColor = MaterialTheme.colorScheme.onSurface,
            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
            unselectedIconColor = TtTheme.colors.mutedText,
            unselectedTextColor = TtTheme.colors.mutedText,
        ),
    )
}
