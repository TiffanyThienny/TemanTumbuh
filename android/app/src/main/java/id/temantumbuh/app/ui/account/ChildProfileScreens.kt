package id.temantumbuh.app.ui.account

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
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
                        horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3),
                    ) {
                        // TT-033 (ADR 0018 amended): profiles are never locked; every tile selects.
                        s.children.forEachIndexed { i, c ->
                            ChildTile(c, i, selected = c.profile.id == s.selectedId, onClick = { onSelect(c.profile.id) })
                        }
                    }
                }
                val sel = s.selected
                if (sel != null) {
                    val index = s.children.indexOfFirst { it.profile.id == sel.profile.id }.coerceAtLeast(0)
                    SelectedChildCard(sel, index) { navigate(Routes.childEdit(sel.profile.id)) }
                }
                else Text(stringResource(R.string.child_pick_hint), style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText)
            }
        }
        if (s.demoEnabled) TtBanner(stringResource(R.string.child_demo_note_short), BadgeTone.INFO)
    }
}

@Composable
private fun PremiumChip(text: String) {
    Surface(shape = TtPillShape, color = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer) {
        Text(text, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = TtSpacing.s2, vertical = 2.dp))
    }
}

/** Avatar colours of the child profiles, cycling through the theme containers (never hard-coded colours). */
@Composable
private fun kidColors(index: Int): Pair<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color> {
    val cs = MaterialTheme.colorScheme
    val c = TtTheme.colors
    return when (Math.floorMod(index, 4)) {
        0 -> cs.tertiaryContainer to cs.onTertiaryContainer
        1 -> c.accentContainer to c.onAccentContainer
        2 -> c.infoContainer to c.onInfoContainer
        else -> cs.primaryContainer to cs.onPrimaryContainer
    }
}

private fun initialOf(name: String): String = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"

/** Profile picker tile: a round initial avatar (ring when selected) with the nickname below. */
@Composable
private fun ChildTile(c: ChildProfileView, index: Int, selected: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = kidColors(index)
    val state = if (selected) stringResource(R.string.child_state_selected) else stringResource(R.string.a11y_not_selected)
    Surface(
        selected = selected,
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = if (selected) cs.surface else androidx.compose.ui.graphics.Color.Transparent,
        border = if (selected) BorderStroke(TtBorderWidth.strong, cs.primary) else null,
        modifier = Modifier.widthIn(min = ChildSize.tileMinWidth).semantics {
            role = Role.RadioButton
            stateDescription = state
        },
    ) {
        Column(
            Modifier.padding(horizontal = TtSpacing.s3, vertical = TtSpacing.s2),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(TtSpacing.s1),
        ) {
            Box(Modifier.size(ChildSize.tileAvatar).background(bg, CircleShape), contentAlignment = Alignment.Center) {
                Text(initialOf(c.profile.nickname), style = TtTypeA.panelTitle, color = fg)
            }
            Text(c.profile.nickname, style = TtTypeA.rowTitle, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(childAgeText(c.estimatedAge).asString(), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
        }
    }
}

private object ChildSize {
    val tileMinWidth = 88.dp
    val tileAvatar = 48.dp
    val cardAvatar = 60.dp
}

/** Selected profile: a tinted header (avatar, nickname, age and birth-year pills, edit button) and the learning needs. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SelectedChildCard(c: ChildProfileView, index: Int, onEdit: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val muted = TtTheme.colors.mutedText
    val (bg, fg) = kidColors(index)
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = cs.surface,
        border = BorderStroke(TtBorderWidth.hairline, cs.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().background(cs.secondaryContainer).padding(start = TtSpacing.s4, end = TtSpacing.s2, top = TtSpacing.s3, bottom = TtSpacing.s3),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(ChildSize.cardAvatar).background(bg, CircleShape).border(TtBorderWidth.strong, cs.surface, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Text(initialOf(c.profile.nickname), style = TtTypeA.pageTitle, color = fg) }
                Spacer(Modifier.width(TtSpacing.s3))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                    Text(c.profile.nickname, style = TtTypeA.panelTitle, color = cs.onSecondaryContainer, modifier = Modifier.semantics { heading() })
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s1), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                        InfoPill(childAgeText(c.estimatedAge).asString())
                        InfoPill(stringResource(R.string.child_born_year, c.profile.birthYear))
                    }
                }
                val editA11y = stringResource(R.string.child_edit_a11y, c.profile.nickname)
                IconButton(
                    onClick = onEdit,
                    colors = IconButtonDefaults.iconButtonColors(containerColor = cs.surface, contentColor = cs.primary),
                    modifier = Modifier.size(TtSize.minTouch),
                ) { Icon(Icons.Filled.Edit, contentDescription = editA11y, modifier = Modifier.size(TtIconSize.md)) }
            }
            // Simple card (2026-12-10): the learning needs are one short line, not a chip block.
            Column(Modifier.padding(horizontal = TtSpacing.s4, vertical = TtSpacing.s3), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                if (c.ageNotice) TtBanner(CHILD_AGE_NOTICE.asString(), BadgeTone.WARNING)
                val needs = c.profile.learningNeeds.map { learningNeedLabel(it).asString() }
                Text(
                    stringResource(R.string.child_needs_line, needs.joinToString(", ").ifEmpty { stringResource(R.string.value_not_filled) }),
                    style = MaterialTheme.typography.bodyMedium, color = muted,
                )
            }
        }
    }
}

@Composable
private fun InfoPill(text: String) {
    Surface(shape = TtPillShape, color = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface) {
        Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = TtSpacing.s2, vertical = TtSpacing.s1 / 2))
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
