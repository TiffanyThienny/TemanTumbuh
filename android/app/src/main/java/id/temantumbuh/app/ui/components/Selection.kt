package id.temantumbuh.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import id.temantumbuh.app.ui.theme.TtBorderWidth
import id.temantumbuh.app.ui.theme.TtIconSize
import id.temantumbuh.app.ui.theme.TtSize
import id.temantumbuh.app.ui.theme.TtSpacing
import id.temantumbuh.app.ui.theme.TtTheme
import androidx.compose.ui.res.stringResource
import id.temantumbuh.app.R

// Checkbox / radio / switch rows: the whole row is one >= 48dp target (label included); the inner
// control has no own click handler so TalkBack reads one element with its state.

@Composable
private fun ControlRow(
    modifier: Modifier,
    label: String,
    description: String?,
    error: String?,
    leading: Boolean,
    control: @Composable () -> Unit,
) {
    Column(modifier.semantics { if (error != null) error(error) }) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = TtSize.minTouch).padding(vertical = TtSpacing.s1),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leading) { control(); Spacer(Modifier.width(TtSpacing.s2)) }
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodyLarge)
                description?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText) }
            }
            if (!leading) { Spacer(Modifier.width(TtSpacing.s3)); control() }
        }
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = TtSpacing.s12))
        }
    }
}

@Composable
fun TtCheckboxRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    error: String? = null,
    enabled: Boolean = true,
) = ControlRow(
    modifier.toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange),
    label, description, error, leading = true,
) {
    Checkbox(
        checked = checked, onCheckedChange = null, enabled = enabled,
        colors = CheckboxDefaults.colors(
            uncheckedColor = if (error != null) MaterialTheme.colorScheme.error else TtTheme.colors.borderStrong,
            checkedColor = MaterialTheme.colorScheme.primary,
        ),
    )
}

@Composable
fun TtRadioRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    enabled: Boolean = true,
) = ControlRow(
    modifier.selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick),
    label, description, null, leading = true,
) {
    RadioButton(
        selected = selected, onClick = null, enabled = enabled,
        colors = RadioButtonDefaults.colors(unselectedColor = TtTheme.colors.borderStrong),
    )
}

@Composable
fun TtSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    enabled: Boolean = true,
) = ControlRow(
    modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange),
    label, description, null, leading = false,
) {
    Switch(
        checked = checked, onCheckedChange = null, enabled = enabled,
        colors = SwitchDefaults.colors(
            uncheckedBorderColor = TtTheme.colors.borderStrong,
            uncheckedThumbColor = TtTheme.colors.borderStrong,
        ),
    )
}

/**
 * Tabs on the cream background: primary indicator + label colour, labels never truncated to icons.
 * Each tab is >= 48dp; the selected tab is announced by TalkBack ("dipilih").
 */
@Composable
fun TtTabRow(tabs: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    TabRow(
        selectedTabIndex = selected,
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.primary,
        divider = { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) },
    ) {
        tabs.forEachIndexed { i, label ->
            Tab(
                selected = selected == i,
                onClick = { onSelect(i) },
                modifier = Modifier.heightIn(min = TtSize.minTouch),
                selectedContentColor = MaterialTheme.colorScheme.primary,
                unselectedContentColor = TtTheme.colors.mutedText,
                text = { Text(label, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center) },
            )
        }
    }
}

/** Large selectable chip for learning/simulation answers and filter values (>= 48dp, check icon when selected). */
@Composable
fun TtChoiceChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, large: Boolean = false) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = if (large) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge, modifier = Modifier.padding(vertical = TtSpacing.s1)) },
        leadingIcon = if (selected) ({ Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(TtIconSize.md)) }) else null,
        modifier = modifier.heightIn(min = if (large) TtSize.learningControl else TtSize.minTouch),
        shape = MaterialTheme.shapes.medium,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surface,
            labelColor = MaterialTheme.colorScheme.onSurface,
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true, selected = selected,
            borderColor = TtTheme.colors.borderStrong,
            selectedBorderColor = MaterialTheme.colorScheme.primary,
            borderWidth = TtBorderWidth.hairline,
            selectedBorderWidth = TtBorderWidth.strong,
        ),
    )
}

/** Removable active-filter chip: label + close icon; TalkBack hears "Hapus filter {label}". */
@Composable
fun TtRemovableChip(label: String, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    val a11y = stringResource(R.string.filter_remove_a11y, label)
    InputChip(
        selected = true,
        onClick = onRemove,
        label = { Text(label, style = MaterialTheme.typography.labelLarge) },
        trailingIcon = { Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(TtIconSize.md)) },
        modifier = modifier.heightIn(min = TtSize.minTouch).semantics { contentDescription = a11y },
        shape = MaterialTheme.shapes.medium,
        colors = InputChipDefaults.inputChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
            selectedTrailingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
        border = InputChipDefaults.inputChipBorder(enabled = true, selected = true, selectedBorderColor = MaterialTheme.colorScheme.secondary, selectedBorderWidth = TtBorderWidth.hairline),
    )
}
