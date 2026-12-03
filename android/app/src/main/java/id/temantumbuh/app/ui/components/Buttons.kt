package id.temantumbuh.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import id.temantumbuh.app.ui.theme.TtBorderWidth
import id.temantumbuh.app.ui.theme.TtIconSize
import id.temantumbuh.app.ui.theme.TtSize
import id.temantumbuh.app.ui.theme.TtSpacing
import id.temantumbuh.app.ui.theme.TtTheme
import androidx.compose.ui.res.stringResource
import id.temantumbuh.app.R

// Buttons (design-system section 4): min height 48dp (grows with font scale), radius md, labelLarge,
// horizontal padding 20, optional 20dp leading icon. While [loading] the label is replaced by a
// spinner, the width stays, TalkBack hears "Memproses" and taps are ignored (no double submit).

enum class TtButtonVariant { PRIMARY, SECONDARY, TEXT, DESTRUCTIVE, TONAL }

/** Pure guard used by every button: a tap only runs when enabled and not loading. */
fun buttonAcceptsClick(enabled: Boolean, loading: Boolean): Boolean = enabled && !loading

@Composable
fun TtButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: TtButtonVariant = TtButtonVariant.PRIMARY,
    enabled: Boolean = true,
    loading: Boolean = false,
    leadingIcon: ImageVector? = null,
) {
    val c = TtTheme.colors
    val scheme = MaterialTheme.colorScheme
    val guarded = { if (buttonAcceptsClick(enabled, loading)) onClick() }
    // Loading keeps the "enabled" look so the button doesn't flash grey; the click guard blocks repeats.
    val isEnabled = enabled || loading
    val processing = stringResource(R.string.a11y_processing)
    val a11y = Modifier
        .heightIn(min = TtSize.buttonHeight)
        .semantics { if (loading) stateDescription = processing }
    val padding = PaddingValues(horizontal = TtSpacing.s5, vertical = TtSpacing.s2)
    val shape = MaterialTheme.shapes.medium
    val content: @Composable RowScope.() -> Unit = {
        ButtonContent(text, loading, leadingIcon, spinnerColor = LocalContentColor.current)
    }
    when (variant) {
        TtButtonVariant.PRIMARY -> Button(
            onClick = guarded, modifier = modifier.then(a11y), enabled = isEnabled, shape = shape, contentPadding = padding,
            colors = ButtonDefaults.buttonColors(
                containerColor = scheme.primary, contentColor = scheme.onPrimary,
                disabledContainerColor = c.disabledContainer, disabledContentColor = c.disabledText,
            ),
            content = content,
        )
        TtButtonVariant.DESTRUCTIVE -> Button(
            onClick = guarded, modifier = modifier.then(a11y), enabled = isEnabled, shape = shape, contentPadding = padding,
            colors = ButtonDefaults.buttonColors(
                containerColor = scheme.error, contentColor = scheme.onError,
                disabledContainerColor = c.disabledContainer, disabledContentColor = c.disabledText,
            ),
            content = content,
        )
        TtButtonVariant.TONAL -> Button(
            onClick = guarded, modifier = modifier.then(a11y), enabled = isEnabled, shape = shape, contentPadding = padding,
            colors = ButtonDefaults.buttonColors(
                containerColor = scheme.primaryContainer, contentColor = scheme.onPrimaryContainer,
                disabledContainerColor = c.disabledContainer, disabledContentColor = c.disabledText,
            ),
            content = content,
        )
        TtButtonVariant.SECONDARY -> OutlinedButton(
            onClick = guarded, modifier = modifier.then(a11y), enabled = isEnabled, shape = shape, contentPadding = padding,
            border = BorderStroke(TtBorderWidth.hairline, if (isEnabled) c.borderStrong else c.disabledText),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = scheme.surface, contentColor = scheme.primary, disabledContentColor = c.disabledText,
            ),
            content = content,
        )
        TtButtonVariant.TEXT -> TextButton(
            onClick = guarded, modifier = modifier.then(a11y), enabled = isEnabled, shape = shape,
            contentPadding = PaddingValues(horizontal = TtSpacing.s3, vertical = TtSpacing.s2),
            colors = ButtonDefaults.textButtonColors(contentColor = scheme.primary, disabledContentColor = c.disabledText),
            content = content,
        )
    }
}

@Composable
private fun RowScope.ButtonContent(text: String, loading: Boolean, leadingIcon: ImageVector?, spinnerColor: Color) {
    Box(contentAlignment = Alignment.Center) {
        // The label stays laid out (invisible while loading) so the button keeps its width.
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.alpha(if (loading) 0f else 1f)) {
            if (leadingIcon != null) {
                Icon(leadingIcon, contentDescription = null, modifier = Modifier.size(TtIconSize.md))
                Spacer(Modifier.width(TtSpacing.s2))
            }
            Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
        if (loading) {
            CircularProgressIndicator(Modifier.size(TtIconSize.md), strokeWidth = TtBorderWidth.strong, color = spinnerColor)
        }
    }
}


@Composable
fun TtPrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, loading: Boolean = false, leadingIcon: ImageVector? = null) =
    TtButton(text, onClick, modifier, TtButtonVariant.PRIMARY, enabled, loading, leadingIcon)

@Composable
fun TtSecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, loading: Boolean = false, leadingIcon: ImageVector? = null) =
    TtButton(text, onClick, modifier, TtButtonVariant.SECONDARY, enabled, loading, leadingIcon)

@Composable
fun TtTextButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, loading: Boolean = false, leadingIcon: ImageVector? = null) =
    TtButton(text, onClick, modifier, TtButtonVariant.TEXT, enabled, loading, leadingIcon)

@Composable
fun TtDestructiveButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, loading: Boolean = false, leadingIcon: ImageVector? = null) =
    TtButton(text, onClick, modifier, TtButtonVariant.DESTRUCTIVE, enabled, loading, leadingIcon)

/** Icon-only button: 48dp target and a required Indonesian [contentDescription]. */
@Composable
fun TtIconButton(icon: ImageVector, contentDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    IconButton(onClick = onClick, enabled = enabled, modifier = modifier.sizeIn(minWidth = TtSize.minTouch, minHeight = TtSize.minTouch)) {
        Icon(icon, contentDescription = contentDescription, modifier = Modifier.size(TtIconSize.lg))
    }
}
