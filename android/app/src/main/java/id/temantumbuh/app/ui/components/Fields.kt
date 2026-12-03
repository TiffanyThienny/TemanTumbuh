package id.temantumbuh.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.selection.selectable
import id.temantumbuh.app.R
import id.temantumbuh.app.ui.theme.TtIconSize
import id.temantumbuh.app.ui.theme.TtSize
import id.temantumbuh.app.ui.theme.TtSpacing
import id.temantumbuh.app.ui.theme.TtTheme
import androidx.compose.ui.res.stringResource

// Inputs (design-system section 4): label always visible (never placeholder-only), required marker
// "*" read as "(wajib)", error = isError + icon + message + semantics error, helper in mutedText.
// Heights use heightIn(min = 56dp) so text grows with font scaling.

@Composable
fun ttFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surface,
    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
    errorContainerColor = MaterialTheme.colorScheme.surface,
    disabledContainerColor = TtTheme.colors.disabledContainer,
    unfocusedBorderColor = TtTheme.colors.borderStrong,
    focusedBorderColor = TtTheme.colors.focusRing,
    focusedLabelColor = TtTheme.colors.focusRing,
    unfocusedLabelColor = TtTheme.colors.mutedText,
    disabledTextColor = TtTheme.colors.disabledText,
    disabledLabelColor = TtTheme.colors.disabledText,
    disabledBorderColor = TtTheme.colors.disabledText,
    unfocusedSupportingTextColor = TtTheme.colors.mutedText,
    focusedSupportingTextColor = TtTheme.colors.mutedText,
)

@Composable
private fun FieldLabel(label: String, required: Boolean) {
    if (required) {
        val a11y = stringResource(R.string.field_required_a11y, label)
        Text("$label *", modifier = Modifier.semantics { contentDescription = a11y })
    } else {
        Text(label)
    }
}

@Composable
private fun SupportingText(error: String?, helper: String?) {
    when {
        error != null -> Row(verticalAlignment = Alignment.Top) {
            Icon(Icons.Filled.Warning, contentDescription = null, modifier = Modifier.size(TtIconSize.sm).padding(top = TtSpacing.s0))
            Spacer(Modifier.width(TtSpacing.s1))
            Text(error)
        }
        helper != null -> Text(helper)
    }
}

/**
 * Outlined text field. [onFocusLost] fires when the field loses focus after having had it
 * (used for "validate on blur").
 */
@Composable
fun TtTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    helper: String? = null,
    required: Boolean = false,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    focusRequester: FocusRequester? = null,
    onFocusLost: (() -> Unit)? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    autoCorrect: Boolean = keyboardType == KeyboardType.Text,
    minLines: Int = 1,
) {
    var hadFocus by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { FieldLabel(label, required) },
        isError = error != null,
        enabled = enabled,
        singleLine = singleLine,
        minLines = minLines,
        supportingText = if (error != null || helper != null) ({ SupportingText(error, helper) }) else null,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction, autoCorrectEnabled = autoCorrect),
        keyboardActions = keyboardActions,
        visualTransformation = visualTransformation,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        shape = MaterialTheme.shapes.medium,
        colors = ttFieldColors(),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = TtSize.inputHeight)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { f ->
                if (f.isFocused) hadFocus = true
                else if (hadFocus) { hadFocus = false; onFocusLost?.invoke() }
            }
            .semantics { if (error != null) error(error) },
    )
}

/** Password field: hidden by default, toggle with an Indonesian content description. */
@Composable
fun TtPasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    helper: String? = null,
    required: Boolean = false,
    imeAction: ImeAction = ImeAction.Done,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    focusRequester: FocusRequester? = null,
    onFocusLost: (() -> Unit)? = null,
) {
    var visible by rememberSaveable { mutableStateOf(false) }
    TtTextField(
        value = value, onValueChange = onValueChange, label = label, modifier = modifier,
        error = error, helper = helper, required = required,
        keyboardType = KeyboardType.Password, imeAction = imeAction, keyboardActions = keyboardActions,
        focusRequester = focusRequester, onFocusLost = onFocusLost, autoCorrect = false,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    painterResource(if (visible) R.drawable.ic_tt_visibility_off else R.drawable.ic_tt_visibility),
                    contentDescription = stringResource(if (visible) R.string.password_hide else R.string.password_show),
                )
            }
        },
    )
}

/** Search field with a leading search icon and a clear button; label stays visible. */
@Composable
fun TtSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    onSearch: (() -> Unit)? = null,
) {
    TtTextField(
        value = value, onValueChange = onValueChange, label = label, modifier = modifier,
        imeAction = ImeAction.Search,
        keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke() }),
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = if (value.isNotEmpty()) ({
            IconButton(onClick = { onValueChange("") }) { Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.search_clear)) }
        }) else null,
    )
}

/** One option of a select/picker. */
data class TtOption<T>(val value: T, val label: String)

/** Filters picker options by a case-insensitive substring of the label (pure, unit-tested). */
fun <T> filterOptions(options: List<TtOption<T>>, query: String): List<TtOption<T>> {
    val q = query.trim()
    return if (q.isEmpty()) options else options.filter { it.label.contains(q, ignoreCase = true) }
}

/** Exposed dropdown (short lists). Option rows are >= 48dp. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> TtDropdownField(
    label: String,
    options: List<TtOption<T>>,
    selected: T?,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
    required: Boolean = false,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = options.firstOrNull { it.value == selected }?.label.orEmpty()
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = modifier) {
        OutlinedTextField(
            value = selectedLabel, onValueChange = {}, readOnly = true,
            label = { FieldLabel(label, required) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            isError = error != null,
            supportingText = error?.let { { SupportingText(it, null) } },
            shape = MaterialTheme.shapes.medium,
            colors = ttFieldColors(),
            modifier = Modifier.fillMaxWidth().heightIn(min = TtSize.inputHeight)
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                .semantics { if (error != null) error(error) },
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { o ->
                DropdownMenuItem(
                    text = { Text(o.label) },
                    onClick = { onSelect(o.value); expanded = false },
                    trailingIcon = if (o.value == selected) ({ Icon(Icons.Filled.Check, contentDescription = stringResource(R.string.a11y_selected)) }) else null,
                    modifier = Modifier.heightIn(min = TtSize.minTouch),
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
    }
}

/**
 * Multi-select dropdown (TT-033): a read-only field showing [summary] (or [placeholder] when empty); the menu lists
 * one checkbox row per option (the menu stays open while toggling) and an optional extra row ([extraLabel], e.g.
 * "Lainnya…") that closes the menu and calls [onExtra]. Rows are >= 48dp and announce their checked state.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TtMultiSelectField(
    label: String,
    options: List<TtOption<String>>,
    isSelected: (String) -> Boolean,
    onToggle: (String) -> Unit,
    summary: String,
    modifier: Modifier = Modifier,
    /** Full spoken value (all selected items), when [summary] is shortened ("Angka, Huruf +2"). */
    summaryA11y: String? = null,
    placeholder: String = "",
    extraLabel: String? = null,
    extraEnabled: Boolean = true,
    onExtra: () -> Unit = {},
    error: String? = null,
    helper: String? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = modifier) {
        OutlinedTextField(
            value = summary, onValueChange = {}, readOnly = true, singleLine = true,
            label = { FieldLabel(label, required = false) },
            placeholder = if (placeholder.isNotEmpty()) ({ Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) }) else null,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            isError = error != null,
            supportingText = if (error != null || helper != null) ({ SupportingText(error, helper) }) else null,
            shape = MaterialTheme.shapes.medium,
            colors = ttFieldColors(),
            modifier = Modifier.fillMaxWidth().heightIn(min = TtSize.inputHeight)
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                .semantics {
                    if (summaryA11y != null) stateDescription = summaryA11y
                    if (error != null) error(error)
                },
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { o ->
                val checked = isSelected(o.value)
                DropdownMenuItem(
                    text = { Text(o.label) },
                    onClick = { onToggle(o.value) },
                    leadingIcon = { Checkbox(checked = checked, onCheckedChange = null) },
                    modifier = Modifier.heightIn(min = TtSize.minTouch).semantics {
                        role = Role.Checkbox
                        toggleableState = ToggleableState(checked)
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
            if (extraLabel != null) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                DropdownMenuItem(
                    text = { Text(extraLabel) },
                    onClick = { expanded = false; onExtra() },
                    enabled = extraEnabled,
                    leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    modifier = Modifier.heightIn(min = TtSize.minTouch),
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
    }
}

/** Read-only field that opens a searchable bottom-sheet picker (long lists). */
@Composable
fun <T> TtSearchablePickerField(
    label: String,
    options: List<TtOption<T>>,
    selected: T?,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    searchLabel: String = stringResource(R.string.search_label),
    error: String? = null,
    required: Boolean = false,
) {
    var open by remember { mutableStateOf(false) }
    val selectedLabel = options.firstOrNull { it.value == selected }?.label
    Surface(
        onClick = { open = true },
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(
            if (error != null) id.temantumbuh.app.ui.theme.TtBorderWidth.strong else id.temantumbuh.app.ui.theme.TtBorderWidth.hairline,
            if (error != null) MaterialTheme.colorScheme.error else TtTheme.colors.borderStrong,
        ),
        modifier = modifier.fillMaxWidth().heightIn(min = TtSize.inputHeight)
            .semantics(mergeDescendants = true) { if (error != null) error(error) },
    ) {
        Row(Modifier.padding(horizontal = TtSpacing.s4, vertical = TtSpacing.s2), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (required) "$label *" else label, style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
                Text(selectedLabel ?: stringResource(R.string.picker_choose), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
        }
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = TtSpacing.s4, top = TtSpacing.s1)) }
    if (open) {
        TtSearchablePickerSheet(label, options, selected, searchLabel, onDismiss = { open = false }) { onSelect(it); open = false }
    }
}

@Composable
fun <T> TtSearchablePickerSheet(
    title: String,
    options: List<TtOption<T>>,
    selected: T?,
    searchLabel: String,
    onDismiss: () -> Unit,
    onSelect: (T) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val shown = remember(options, query) { filterOptions(options, query) }
    TtBottomSheet(title = title, onDismiss = onDismiss) {
        TtSearchField(query, { query = it }, searchLabel)
        Spacer(Modifier.height(TtSpacing.s2))
        if (shown.isEmpty()) {
            Text(stringResource(R.string.picker_no_match), color = TtTheme.colors.mutedText, modifier = Modifier.padding(vertical = TtSpacing.s4))
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = TtSize.formMaxWidth)) {
            items(shown, key = { it.label }) { o ->
                val isSel = o.value == selected
                Row(
                    Modifier.fillMaxWidth().heightIn(min = TtSize.minTouch)
                        .selectable(selected = isSel, role = Role.RadioButton, onClick = { onSelect(o.value) })
                        .padding(horizontal = TtSpacing.s2),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(o.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    if (isSel) Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}
