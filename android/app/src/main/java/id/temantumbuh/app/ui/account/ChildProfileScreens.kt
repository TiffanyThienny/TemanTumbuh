package id.temantumbuh.app.ui.account

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Lock
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.temantumbuh.app.AppContainer
import id.temantumbuh.app.data.demo.ChildProfileRules
import id.temantumbuh.app.data.demo.ChildProfileView
import id.temantumbuh.app.domain.navigation.Routes
import id.temantumbuh.app.ui.components.*
import id.temantumbuh.app.ui.theme.*

import androidx.compose.ui.res.stringResource
import id.temantumbuh.app.R
import id.temantumbuh.app.ui.common.asString

// Texts: string resources (TT-030 A2). R.string.child_data_note is the privacy line (ADR 0007 data rules),
// R.string.child_profiles_unavailable the "not available in this build" note, R.string.child_server_note
// where server profiles live (TT-030).

// ---------------------------------------------------------------- Akun: children section (A-05)

/**
 * "Profil belajar anak" on Akun: profile tiles (tap = select for learning), "+" to add, and the selected
 * profile's details with an "Ubah" link. Demo mode off: an honest "belum tersedia" note, no editing.
 */
@Composable
internal fun ChildrenSection(s: AccountChildrenUi, navigate: (String) -> Unit, onSelect: (String) -> Unit, onRetry: () -> Unit = {}) {
    Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = TtSpacing.s4),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TtSectionLabel(stringResource(R.string.child_section_title), Modifier.weight(1f))
            if (s.serverMode && s.premium == true) PremiumChip(stringResource(R.string.child_premium_active))
            if (s.available && !s.loading && s.error == null && s.children.isNotEmpty()) {
                // TT-043: without Premium the button says so (lock + "Premium") and opens the offer, not the form.
                val addLabel = stringResource(if (s.addNeedsPremium) R.string.child_add_premium_cd else R.string.child_add_profile)
                TextButton(
                    onClick = { navigate(Routes.CHILD_NEW) },
                    modifier = Modifier.heightIn(min = 48.dp).semantics(mergeDescendants = true) { contentDescription = addLabel },
                ) {
                    if (s.addNeedsPremium) {
                        Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(TtSpacing.s1))
                    }
                    Text(stringResource(R.string.child_add_short), fontWeight = FontWeight.Bold)
                    if (s.addNeedsPremium) {
                        Spacer(Modifier.width(TtSpacing.s1))
                        PremiumChip(stringResource(R.string.child_premium))
                    }
                }
            }
        }
        if (s.addNeedsPremium) {
            Text(stringResource(R.string.child_add_premium_note), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
        }
        when {
            !s.available -> TtRowGroup {
                Column(Modifier.padding(TtSpacing.s4)) {
                    Text(stringResource(R.string.child_unavailable_title), style = TtTypeA.tileTitle, modifier = Modifier.semantics { heading() })
                    Spacer(Modifier.height(TtSpacing.s1))
                    Text(stringResource(R.string.child_profiles_unavailable), style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText)
                }
            }
            s.loading -> SkeletonBlock(height = TtSize.listItemLarge)
            s.error != null -> TtBanner(
                if (s.offline) stringResource(R.string.child_load_offline) else stringResource(R.string.child_load_error, s.error.asString()),
                BadgeTone.WARNING, actionLabel = stringResource(R.string.action_retry), onAction = onRetry, live = true,
            )
            s.children.isEmpty() -> TtRowGroup {
                Column(Modifier.padding(TtSpacing.s4)) {
                    Text(stringResource(R.string.child_empty_title), style = TtTypeA.tileTitle, modifier = Modifier.semantics { heading() })
                    Spacer(Modifier.height(TtSpacing.s1))
                    Text(
                        stringResource(R.string.child_empty_body),
                        style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText,
                    )
                    Spacer(Modifier.height(TtSpacing.s3))
                    TtSecondaryButton(stringResource(R.string.child_add_profile), onClick = { navigate(Routes.CHILD_NEW) }, modifier = Modifier.fillMaxWidth())
                }
            }
            else -> {
                if (s.children.size > 1) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2),
                    ) {
                        // TT-033 (ADR 0018 amended): profiles are never locked; every tile selects.
                        s.children.forEach { c ->
                            ChildTile(c, selected = c.profile.id == s.selectedId, onClick = { onSelect(c.profile.id) })
                        }
                    }
                }
                val sel = s.selected
                if (sel != null) SelectedChildCard(sel) { navigate(Routes.childEdit(sel.profile.id)) }
                else Text(stringResource(R.string.child_pick_hint), style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText)
            }
        }
        if (s.demoEnabled) TtBanner(stringResource(R.string.child_demo_note_short), BadgeTone.INFO)
        else if (s.serverMode && s.children.isNotEmpty()) Text(stringResource(R.string.child_server_note), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
    }
}

@Composable
private fun PremiumChip(text: String) {
    Surface(shape = TtPillShape, color = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer) {
        Text(text, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = TtSpacing.s2, vertical = 2.dp))
    }
}

@Composable
private fun ChildTile(c: ChildProfileView, selected: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val state = if (selected) stringResource(R.string.child_state_selected) else stringResource(R.string.a11y_not_selected)
    Surface(
        selected = selected,
        onClick = onClick,
        shape = TtPillShape,
        color = if (selected) cs.secondaryContainer else cs.surface,
        contentColor = if (selected) cs.onSecondaryContainer else cs.onSurface,
        border = BorderStroke(if (selected) TtBorderWidth.strong else TtBorderWidth.hairline, if (selected) cs.primary else cs.outlineVariant),
        modifier = Modifier.semantics {
            role = Role.RadioButton
            stateDescription = state
        },
    ) {
        Row(
            Modifier.padding(horizontal = TtSpacing.s4, vertical = TtSpacing.s2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(TtSpacing.s1),
        ) {
            Text(c.profile.nickname, style = TtTypeA.rowTitle)
            Text("·", color = TtTheme.colors.mutedText)
            Text(childAgeText(c.estimatedAge).asString(), style = MaterialTheme.typography.bodySmall, color = if (selected) cs.onSecondaryContainer else TtTheme.colors.mutedText)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SelectedChildCard(c: ChildProfileView, onEdit: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val muted = TtTheme.colors.mutedText
    val initial = c.profile.nickname.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    TtRowGroup {
        Column(Modifier.padding(TtSpacing.s4), verticalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
                Box(
                    Modifier.size(TtSize.listItemMin).background(cs.secondaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(initial, style = TtTypeA.panelTitle, color = cs.onSecondaryContainer)
                }
                Column(Modifier.weight(1f)) {
                    Text(c.profile.nickname, style = TtTypeA.panelTitle, modifier = Modifier.semantics { heading() })
                    Text(
                        "${childAgeText(c.estimatedAge).asString()} · Lahir ${c.profile.birthYear}",
                        style = MaterialTheme.typography.bodySmall,
                        color = muted,
                    )
                }
                val editA11y = stringResource(R.string.child_edit_a11y, c.profile.nickname)
                TtTextButton(stringResource(R.string.action_edit), onClick = onEdit, modifier = Modifier.semantics { contentDescription = editA11y })
            }
            if (c.ageNotice) TtBanner(CHILD_AGE_NOTICE.asString(), BadgeTone.WARNING)
            HorizontalDivider(color = cs.outlineVariant)
            Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                Text(stringResource(R.string.field_learning_needs), style = MaterialTheme.typography.labelLarge, color = muted)
                if (c.profile.learningNeeds.isEmpty()) {
                    Text(stringResource(R.string.value_not_filled), style = MaterialTheme.typography.bodyMedium, color = muted)
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s1), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                        c.profile.learningNeeds.forEach { NeedPill(learningNeedLabel(it).asString()) }
                    }
                }
            }
        }
    }
}

@Composable
private fun NeedPill(text: String) {
    Surface(shape = TtPillShape, color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer) {
        Text(text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = TtSpacing.s3, vertical = TtSpacing.s1))
    }
}

// ---------------------------------------------------------------- add / edit form

/**
 * Add ([id] null) or edit a child profile: local in demo mode, on the server otherwise (TT-030). Server mode,
 * new profile: opens the Premium offer instead when there is no ACTIVE subscription ([onOpenPremium], TT-033).
 * TT-033 form: nickname (counter), birth year, a learning-needs dropdown with "Lainnya…", "Pilih untuk belajar
 * sekarang", Simpan and one short privacy line.
 */
@Composable
fun ChildProfileFormScreen(
    container: AppContainer,
    id: String?,
    onBack: () -> Unit,
    onOpenPremium: () -> Unit = {},
) {
    val vm = viewModel(key = "child-form-${id ?: "new"}") { ChildFormViewModel(id, ContainerChildProfilePort(container)) }
    val s by vm.state.collectAsStateWithLifecycle()
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var customOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(s.finished) { if (s.finished) onBack() }
    // Back on the screen after a failed load: read again.
    var resumedOnce by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (resumedOnce) vm.refreshOnResume() else resumedOnce = true }
    // The offer replaces this screen (the form never shows in between); the flag is cleared after navigating.
    LaunchedEffect(s.needsPremium) { if (s.needsPremium) { onOpenPremium(); vm.premiumShown() } }

    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(if (s.isEdit) R.string.child_title_edit else R.string.child_add_profile), onBack = onBack)
        when {
            !s.available -> EmptyView(
                stringResource(R.string.child_unavailable_title), description = stringResource(R.string.child_profiles_unavailable),
                actionLabel = stringResource(R.string.action_back), onAction = onBack,
            )
            s.loading || s.needsPremium -> SkeletonList()
            s.loadError != null -> ErrorView(s.loadError!!.asString(), offline = false, onRetry = vm::load)
            s.notFound -> EmptyView(
                stringResource(R.string.child_not_found_title),
                description = stringResource(if (s.demoEnabled) R.string.child_not_found_demo else R.string.child_not_found),
                actionLabel = stringResource(R.string.action_back), onAction = onBack,
            )
            // Human request 2026-12-09: a plain, minimal form with dropdowns: nickname, birth year (dropdown),
            // learning needs (multi-select dropdown with "Lainnya…"), and the save button fixed at the bottom.
            else -> Column(Modifier.fillMaxSize().imePadding()) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(TtSpacing.screen)) {
                    ContentWidth {
                        Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.s4)) {
                            Text(stringResource(R.string.child_data_note), style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText)
                            TtTextField(
                                s.nickname, vm::setNickname, stringResource(R.string.field_nickname), required = true,
                                error = s.errors[CHILD_FIELD_NICKNAME]?.asString(),
                                helper = stringResource(R.string.child_counter, s.nickname.length, ChildProfileRules.NICKNAME_MAX),
                                imeAction = ImeAction.Done,
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                                val years = birthYearOptions(vm.currentYear, s.storedBirthYear)
                                val baby = stringResource(R.string.child_age_baby)
                                TtDropdownField(
                                    label = stringResource(R.string.field_birth_year),
                                    options = years.map { y ->
                                        val age = vm.currentYear - y
                                        TtOption(y, "$y  (${if (age <= 0) baby else stringResource(R.string.child_age_short, age)})")
                                    },
                                    selected = s.birthYear,
                                    onSelect = vm::setBirthYear,
                                    required = true,
                                    error = s.errors[CHILD_FIELD_BIRTH_YEAR]?.asString(),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                if (s.errors[CHILD_FIELD_BIRTH_YEAR] == null) {
                                    Text(stringResource(R.string.child_step_year_hint), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText, modifier = Modifier.padding(start = TtSpacing.s4))
                                }
                            }
                            if (s.ageNotice && s.birthYear == s.storedBirthYear) TtBanner(CHILD_AGE_NOTICE.asString(), BadgeTone.WARNING)
                            val needLabels = s.needs.map { learningNeedLabel(it).asString() }
                            TtMultiSelectField(
                                label = stringResource(R.string.field_learning_needs),
                                options = learningNeedChips(s.needs).map { TtOption(it, learningNeedLabel(it).asString()) },
                                isSelected = { key -> s.needs.any { it.equals(key, ignoreCase = true) } },
                                onToggle = vm::toggleNeed,
                                summary = needLabels.joinToString(", "),
                                summaryA11y = needLabels.joinToString(", ").ifEmpty { null },
                                placeholder = stringResource(R.string.child_needs_placeholder),
                                extraLabel = stringResource(R.string.child_need_other),
                                extraEnabled = s.needs.size < ChildProfileRules.NEEDS_MAX,
                                onExtra = { customOpen = true },
                                error = s.errors[CHILD_FIELD_NEEDS]?.asString(),
                                helper = stringResource(R.string.child_step_needs_hint),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (!s.isEdit) {
                                TtSwitchRow(stringResource(R.string.child_select_now), checked = s.selectAfterSave, onCheckedChange = vm::setSelectAfterSave)
                            }
                            if (s.demoEnabled) TtBanner(stringResource(R.string.child_demo_note_short), BadgeTone.INFO)
                            s.message?.let { ErrorBanner(it) }
                            if (s.isEdit) {
                                TtDestructiveButton(stringResource(R.string.child_delete_profile), onClick = { confirmDelete = true }, enabled = !s.saving, loading = s.deleting, modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
                Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp, modifier = Modifier.fillMaxWidth()) {
                    Box(Modifier.navigationBarsPadding().padding(horizontal = TtSpacing.screen, vertical = TtSpacing.s3)) {
                        ContentWidth {
                            TtPrimaryButton(stringResource(R.string.action_save), onClick = vm::save, loading = s.saving, enabled = !s.deleting, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
    }
    if (customOpen) {
        CustomNeedDialog(
            onAdd = { text ->
                val r = vm.addCustomNeed(text)
                // A duplicate keeps the dialog open with an inline message (review L-5); other results close it
                // (limit and length errors show on the needs field).
                if (r != CustomNeedResult.DUPLICATE && r != CustomNeedResult.EMPTY) customOpen = false
                r
            },
            onDismiss = { customOpen = false },
        )
    }
    if (confirmDelete) {
        val name = s.nickname.ifBlank { stringResource(R.string.child_fallback_name) }
        TtConfirmDialog(
            title = stringResource(R.string.child_delete_title, name),
            body = stringResource(if (s.demoEnabled) R.string.child_delete_body_demo else R.string.child_delete_body, name),
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            confirmLoading = s.deleting,
            onConfirm = { vm.delete() },
            onDismiss = { confirmDelete = false },
        )
    }
}

/**
 * "Lainnya…": one short custom learning need (max [ChildProfileRules.NEED_MAX_LENGTH] characters, cut by whole
 * code points so no emoji is split). A duplicate shows an inline message and keeps the dialog open.
 */
@Composable
private fun CustomNeedDialog(onAdd: (String) -> CustomNeedResult, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var duplicate by rememberSaveable { mutableStateOf(false) }
    val submit = { if (text.isNotBlank()) duplicate = onAdd(text) == CustomNeedResult.DUPLICATE }
    TtConfirmDialog(
        title = stringResource(R.string.child_custom_need_title),
        body = stringResource(R.string.child_custom_need_body, ChildProfileRules.NEED_MAX_LENGTH),
        confirmLabel = stringResource(R.string.action_add),
        confirmEnabled = text.isNotBlank(),
        onConfirm = submit,
        onDismiss = onDismiss,
    ) {
        TtTextField(
            text, { text = takeWholeCodePoints(it, ChildProfileRules.NEED_MAX_LENGTH); duplicate = false },
            stringResource(R.string.child_custom_need_label),
            error = if (duplicate) stringResource(R.string.child_custom_need_duplicate) else null,
            helper = stringResource(R.string.child_counter, text.length, ChildProfileRules.NEED_MAX_LENGTH),
            imeAction = ImeAction.Done,
            keyboardActions = KeyboardActions(onDone = { submit() }),
        )
    }
}
