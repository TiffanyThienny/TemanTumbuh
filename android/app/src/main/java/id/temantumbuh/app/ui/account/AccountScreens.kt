package id.temantumbuh.app.ui.account

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Edit
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.temantumbuh.app.domain.formatDate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import id.temantumbuh.app.AppContainer
import id.temantumbuh.app.BuildConfig
import id.temantumbuh.app.ui.common.userMessage
import id.temantumbuh.app.data.repository.NotificationRepository
import id.temantumbuh.app.domain.model.NotificationPreference
import id.temantumbuh.app.domain.navigation.Routes
import id.temantumbuh.app.ui.auth.AuthValidation
import id.temantumbuh.app.ui.auth.PasswordChecklist
import id.temantumbuh.app.ui.auth.PasswordPolicy
import id.temantumbuh.app.ui.auth.PhoneValidation
import id.temantumbuh.app.ui.auth.FormFeedback
import id.temantumbuh.app.ui.common.UiState
import id.temantumbuh.app.ui.common.toErrorState
import id.temantumbuh.app.ui.components.*
import id.temantumbuh.app.ui.theme.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext
import id.temantumbuh.app.ui.common.resolve
import androidx.compose.ui.res.stringResource
import id.temantumbuh.app.R
import id.temantumbuh.app.ui.common.UiText
import id.temantumbuh.app.ui.common.asString

// ---------------------------------------------------------------- account home

/** Demo-reset confirmation text: what is cleared and what stays (ADR 0017). */
val DEMO_RESET_BODY: UiText = UiText.res(R.string.demo_reset_body)

/** Account home (Design A, A-05): parent header, child profiles, activity links, settings, demo reset. */
@Composable
fun AccountScreen(container: AppContainer, navigate: (String) -> Unit, onLoggedOut: () -> Unit) {
    val user by container.authRepository.currentUser.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { container.authRepository.refreshMe() }
    val childVm = viewModel { AccountChildrenViewModel(ContainerChildProfilePort(container)) }
    val kids by childVm.state.collectAsStateWithLifecycle()
    // Review M-2: back on Akun (e.g. after a Premium renewal) the child profiles are read again (no spinner).
    var resumedOnce by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (resumedOnce) childVm.load() else resumedOnce = true }
    var confirmLogout by rememberSaveable { mutableStateOf(false) }
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    var loggingOut by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val language by container.appLanguage.current.collectAsStateWithLifecycle()
    val demo = container.demo.enabled
    // Close the reset dialog once the reset has finished (it stays open, loading, while it runs).
    var resetStarted by remember { mutableStateOf(false) }
    LaunchedEffect(kids.resetting) {
        if (kids.resetting) resetStarted = true
        else if (resetStarted) { resetStarted = false; confirmReset = false }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = TtSpacing.s5, end = TtSpacing.s5, top = TtSpacing.s4, bottom = TtSpacing.s1)) {
            Text(stringResource(R.string.account_title), style = TtTypeA.screenTitle, modifier = Modifier.semantics { heading() })
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(start = TtSpacing.s5, end = TtSpacing.s5, top = TtSpacing.s2, bottom = TtSpacing.s8),
            verticalArrangement = Arrangement.spacedBy(TtSpacing.s2),
        ) {
            ParentHeader(user?.name, user?.email, kids, onEdit = { navigate(Routes.PROFILE) }, onPlans = { navigate(Routes.SUBSCRIPTION) })
            kids.message?.let { m ->
                if (kids.messageIsError) ErrorBanner(m, onDismiss = childVm::dismissMessage)
                else TtBanner(m.asString(), BadgeTone.SUCCESS, live = true, actionLabel = stringResource(R.string.action_close), onAction = childVm::dismissMessage)
            }
            ChildrenSection(kids, navigate, onSelect = childVm::select, onRetry = childVm::load)

            // Simple Akun (human feedback 2026-12-10): one list. Plan and profile editing live in the header,
            // so their duplicate rows are gone; the language is two chips on one row.
            TtSectionLabel(stringResource(R.string.section_settings), Modifier.padding(top = TtSpacing.s4))
            TtRowGroup {
                TtCompactRow(stringResource(R.string.account_my_bookings), onClick = { navigate(Routes.BOOKINGS) }, leading = { RowBadge(Icons.Filled.DateRange) })
                TtListDivider()
                TtCompactRow(stringResource(R.string.account_my_materials), onClick = { navigate(Routes.LIBRARY) }, leading = { RowBadge(Icons.Filled.Favorite) })
                TtListDivider()
                TtCompactRow(stringResource(R.string.account_learning_history), onClick = { navigate(Routes.HISTORY) }, leading = { RowBadge(Icons.Filled.CheckCircle) })
                TtListDivider()
                TtCompactRow(stringResource(R.string.account_order_history), onClick = { navigate(Routes.ORDERS) }, leading = { RowBadge(Icons.Filled.ShoppingCart) })
                TtListDivider()
                TtCompactRow(stringResource(R.string.account_notif_prefs), onClick = { navigate(Routes.NOTIF_PREFS) }, leading = { RowBadge(Icons.Filled.Notifications) })
                TtListDivider()
                TtCompactRow(stringResource(R.string.account_change_password), onClick = { navigate(Routes.PASSWORD) }, leading = { RowBadge(Icons.Filled.Lock) })
                TtListDivider()
                TtCompactRow(stringResource(R.string.account_help), onClick = { navigate(Routes.HELP) }, leading = { RowBadge(Icons.Filled.Info) })
                TtListDivider()
                // TT-030 A2: one app language (UI, learning content, TTS); applies at once and is stored on the device.
                Row(
                    Modifier.fillMaxWidth().heightIn(min = TtSize.listItemMin).padding(horizontal = TtSpacing.s4, vertical = TtSpacing.s2)
                        .selectableGroup(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2),
                ) {
                    RowBadge(ImageVector.vectorResource(R.drawable.ic_language))
                    Spacer(Modifier.width(TtSpacing.s1))
                    Text(stringResource(R.string.language_row), style = TtTypeA.rowTitle, modifier = Modifier.weight(1f))
                    listOf("id" to R.string.language_short_id, "en" to R.string.language_short_en).forEach { (code, label) ->
                        TtFilterChip(stringResource(label), selected = language == code, onClick = {
                            if (language != code) {
                                // App scope: the activity is recreated with the new language meanwhile.
                                container.appScope.launch { container.appLanguage.set(code) }
                                // Best effort and logged in only. Demo mode: the write guard would refuse this PATCH;
                                // the choice stays on the device.
                                if (!demo && user != null) container.appScope.launch {
                                    container.accountRepository.update(null, null, code).onSuccess { container.authRepository.setUser(it) }
                                }
                            }
                        })
                    }
                }
            }
            if (demo) Text(DemoWriteNotes.LANGUAGE.asString(), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
            TtRowGroup { LogoutRow { confirmLogout = true } }

            if (demo) {
                TtSectionLabel(stringResource(R.string.section_demo_mode), Modifier.padding(top = TtSpacing.s4))
                TtDemoBanner(text = stringResource(R.string.demo_account_banner))
                TtRowGroup {
                    TtCompactRow(
                        stringResource(R.string.demo_reset_row),
                        meta = stringResource(R.string.demo_reset_meta),
                        onClick = { confirmReset = true },
                    )
                }
            }
        }
    }
    if (confirmReset) {
        TtConfirmDialog(
            title = stringResource(R.string.demo_reset_title),
            body = DEMO_RESET_BODY.asString(),
            confirmLabel = stringResource(R.string.demo_reset_confirm),
            destructive = true,
            confirmLoading = kids.resetting,
            onConfirm = { childVm.reset() },
            onDismiss = { confirmReset = false },
        )
    }
    if (confirmLogout) {
        TtConfirmDialog(
            title = stringResource(R.string.logout_title),
            body = stringResource(R.string.logout_body),
            confirmLabel = stringResource(R.string.logout_action),
            destructive = true,
            confirmLoading = loggingOut,
            onConfirm = {
                loggingOut = true
                scope.launch {
                    container.authRepository.logout()
                    // Local demo data belongs to the signed-out account (ADR 0017); no-op outside demo mode.
                    runCatching { container.demoAccount.onSignedOut() }
                    loggingOut = false; confirmLogout = false; onLoggedOut()
                }
            },
            onDismiss = { confirmLogout = false },
        )
    }
}

/**
 * Top of Akun (human request 2026-12-10): one sage card with the parent's avatar, greeting and email, an "Ubah
 * profil" link, and a plan strip that names the ACTIVE plan and its end date (server only), or invites to
 * choose a plan. Theme colours only.
 */
@Composable
private fun ParentHeader(
    name: String?,
    email: String?,
    kids: AccountChildrenUi,
    onEdit: () -> Unit,
    onPlans: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.extraLarge, color = cs.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(Modifier.padding(start = TtSpacing.s4, end = TtSpacing.s2, top = TtSpacing.s4, bottom = TtSpacing.s3), verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = CircleShape, color = cs.primary, contentColor = cs.onPrimary, modifier = Modifier.size(64.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        val initial = name?.trim()?.firstOrNull()?.uppercaseChar()
                        if (initial != null) Text(initial.toString(), style = TtTypeA.pageTitle, color = cs.onPrimary, modifier = Modifier.clearAndSetSemantics { })
                        else Icon(Icons.Filled.Person, contentDescription = null, modifier = Modifier.size(32.dp))
                    }
                }
                Spacer(Modifier.width(TtSpacing.s3))
                Column(Modifier.weight(1f)) {
                    Text(
                        name ?: stringResource(R.string.account_parent_fallback), style = TtTypeA.panelTitle, color = cs.onSecondaryContainer,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() },
                    )
                    email?.let { Text(it, color = cs.onSecondaryContainer.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                val editA11y = stringResource(R.string.account_edit_parent_a11y)
                IconButton(
                    onClick = onEdit,
                    colors = IconButtonDefaults.iconButtonColors(containerColor = cs.surface, contentColor = cs.primary),
                    modifier = Modifier.size(TtSize.minTouch),
                ) { Icon(Icons.Filled.Edit, contentDescription = editA11y, modifier = Modifier.size(TtIconSize.md)) }
                Spacer(Modifier.width(TtSpacing.s2))
            }
            if (kids.serverMode) PlanStrip(kids, onPlans)
        }
    }
}

/** The plan line inside [ParentHeader]: "Paket aktif · Tumbuh Lengkap · s.d. 9 Jan 2027", or "Belum ada paket". */
@Composable
private fun PlanStrip(kids: AccountChildrenUi, onPlans: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val sub = kids.activeSubscription
    val active = kids.premium == true
    Surface(
        onClick = onPlans,
        shape = MaterialTheme.shapes.large,
        color = cs.surface,
        modifier = Modifier.fillMaxWidth().padding(start = TtSpacing.s3, end = TtSpacing.s3, bottom = TtSpacing.s3),
    ) {
        Row(Modifier.heightIn(min = TtSize.listItemMin).padding(horizontal = TtSpacing.s3, vertical = TtSpacing.s2), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = CircleShape, color = if (active) cs.tertiaryContainer else cs.surfaceVariant, modifier = Modifier.size(40.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        if (active) Icons.Filled.Star else Icons.Filled.Lock, contentDescription = null,
                        tint = if (active) cs.onTertiaryContainer else TtTheme.colors.mutedText, modifier = Modifier.size(TtIconSize.md),
                    )
                }
            }
            Spacer(Modifier.width(TtSpacing.s3))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(if (active) R.string.plan_active_badge else R.string.account_plan_none),
                    style = MaterialTheme.typography.labelLarge, color = if (active) TtTheme.colors.success else TtTheme.colors.mutedText,
                )
                Text(
                    sub?.plan?.name ?: stringResource(if (active) R.string.subscription_active else R.string.account_plan_choose),
                    style = TtTypeA.rowTitle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                sub?.let { Text(stringResource(R.string.subscription_valid_until, formatDate(it.endsAt)), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText) }
            }
            Text(
                stringResource(if (active) R.string.account_plan_manage else R.string.account_plan_see),
                style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = cs.primary,
            )
        }
    }
}

/** "Keluar" row in the error colour (the text carries the meaning; opens a confirmation). */
private val RowBadgeSize = 36.dp

/** Leading icon of an Akun row: one calm sage circle for every row. */
@Composable
private fun RowBadge(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    val cs = MaterialTheme.colorScheme
    Box(Modifier.size(RowBadgeSize).background(cs.secondaryContainer, CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = cs.onSecondaryContainer, modifier = Modifier.size(TtIconSize.md))
    }
}

@Composable
private fun LogoutRow(onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = TtSize.listItemMin)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = TtSpacing.s4, vertical = TtSpacing.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(RowBadgeSize).background(MaterialTheme.colorScheme.errorContainer, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(TtIconSize.md))
        }
        Spacer(Modifier.width(TtSpacing.s3))
        Text(stringResource(R.string.logout_action), style = TtTypeA.rowTitle, color = MaterialTheme.colorScheme.error)
    }
}

// ---------------------------------------------------------------- forms

class FormViewModel : ViewModel() {
    val busy = MutableStateFlow(false)
    val message = MutableStateFlow<UiText?>(null)
    /** true when [message] is an error (banner style; the text always carries the meaning). */
    val isError = MutableStateFlow(false)
    val done = MutableStateFlow(false)
    fun run(block: suspend () -> Result<*>, ok: UiText) {
        if (busy.value) return
        busy.value = true; message.value = null
        viewModelScope.launch {
            block().fold(
                { message.value = ok; isError.value = false; done.value = true },
                { message.value = it.userMessage; isError.value = true },
            )
            busy.value = false
        }
    }
}

@Composable
private fun FormMessage(vm: FormViewModel) {
    val msg by vm.message.collectAsStateWithLifecycle()
    val err by vm.isError.collectAsStateWithLifecycle()
    msg?.let { if (err) ErrorBanner(it) else TtBanner(it.asString(), BadgeTone.SUCCESS, live = true) }
}

private const val F_NAME = "name"
private const val F_PHONE = "phone"
private const val F_CURRENT = "current"
private const val F_NEW = "new"
private const val F_CONFIRM = "confirm"

internal fun currentPasswordError(v: String): UiText? = if (v.isEmpty()) UiText.res(R.string.error_current_password_required) else null
internal fun repeatPasswordError(new: String, confirm: String): UiText? = if (confirm != new) UiText.res(R.string.auth_error_confirm_mismatch) else null

@Composable
fun ProfileEditScreen(container: AppContainer, onBack: () -> Unit) {
    val user by container.authRepository.currentUser.collectAsStateWithLifecycle()
    var name by rememberSaveable(user?.id) { mutableStateOf(user?.name.orEmpty()) }
    var phone by rememberSaveable(user?.id) { mutableStateOf(user?.phone.orEmpty()) }
    var feedback by rememberSaveable(stateSaver = FormFeedback.Saver) { mutableStateOf(FormFeedback()) }
    val vm = viewModel { FormViewModel() }
    val busy by vm.busy.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    val nameFocus = remember { FocusRequester() }
    val phoneFocus = remember { FocusRequester() }
    val res = LocalContext.current.resources
    val nameError = feedback.errorFor(F_NAME, name, AuthValidation.name(name)?.resolve(res))
    // TT-034: Indonesian mobile format (optional); a valid number is sent as `+628…`.
    val phoneError = feedback.errorFor(F_PHONE, phone, AuthValidation.phone(phone)?.resolve(res))

    val submit: () -> Unit = {
        feedback = feedback.submitAttempted()
        if (AuthValidation.name(name) != null) nameFocus.requestFocus()
        else if (AuthValidation.phone(phone) != null) phoneFocus.requestFocus()
        else {
            keyboard?.hide()
            vm.run({
                container.accountRepository.update(name.trim(), PhoneValidation.toRequest(phone), null)
                    .onSuccess { container.authRepository.setUser(it) }
            }, UiText.res(R.string.profile_saved))
        }
    }

    val demo = container.demo.enabled
    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(R.string.profile_edit_title), onBack = onBack)
        Column(
            Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(TtSpacing.screen),
            verticalArrangement = Arrangement.spacedBy(TtSpacing.fieldGap),
        ) {
            ContentWidth {
                Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.fieldGap)) {
                    TtTextField(
                        name, { name = it }, stringResource(R.string.field_name), required = true, error = nameError,
                        imeAction = ImeAction.Next, focusRequester = nameFocus,
                        onFocusLost = { feedback = feedback.blurred(F_NAME) },
                    )
                    TtTextField(
                        phone, { phone = it }, stringResource(R.string.field_phone), helper = stringResource(R.string.field_phone_optional_helper),
                        error = phoneError, focusRequester = phoneFocus, onFocusLost = { feedback = feedback.blurred(F_PHONE) },
                        keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done,
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                    )
                    Text(stringResource(R.string.profile_email_fixed, user?.email.orEmpty()), color = TtTheme.colors.mutedText, style = MaterialTheme.typography.bodyMedium)
                    // Demo mode (ADR 0017): the write guard refuses PATCH /me, so say so instead of failing.
                    if (demo) TtBanner(DemoWriteNotes.PROFILE.asString(), BadgeTone.INFO)
                    FormMessage(vm)
                    TtPrimaryButton(stringResource(R.string.action_save), onClick = submit, loading = busy, enabled = !demo, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
fun ChangePasswordScreen(container: AppContainer, onBack: () -> Unit, onLoggedOut: () -> Unit) {
    // Passwords are deliberately not saved across process death (plain remember).
    var current by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var feedback by rememberSaveable(stateSaver = FormFeedback.Saver) { mutableStateOf(FormFeedback()) }
    val vm = viewModel { FormViewModel() }
    val busy by vm.busy.collectAsStateWithLifecycle()
    val done by vm.done.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    val currentFocus = remember { FocusRequester() }
    val newFocus = remember { FocusRequester() }
    val confirmFocus = remember { FocusRequester() }
    val res = LocalContext.current.resources
    val accountEmail = container.authRepository.currentUser.collectAsStateWithLifecycle().value?.email

    fun errorOf(fb: FormFeedback, field: String): String? = when (field) {
        F_CURRENT -> fb.errorFor(F_CURRENT, current, currentPasswordError(current)?.resolve(res))
        // TT-034: the same policy as registration, including "does not contain the email name".
        F_NEW -> fb.errorFor(F_NEW, new, AuthValidation.newPassword(new, accountEmail)?.resolve(res))
        F_CONFIRM -> fb.errorFor(F_CONFIRM, confirm, repeatPasswordError(new, confirm)?.resolve(res))
        else -> null
    }
    // The server revokes all sessions after a password change, so sign in again.
    LaunchedEffect(done) {
        if (done) {
            container.authRepository.logout()
            runCatching { container.demoAccount.onSignedOut() }
            onLoggedOut()
        }
    }

    val submit: () -> Unit = {
        if (!busy) {
            val next = feedback.submitAttempted()
            feedback = next
            when (next.firstInvalid(listOf(F_CURRENT, F_NEW, F_CONFIRM)) { errorOf(next, it) }) {
                F_CURRENT -> currentFocus.requestFocus()
                F_NEW -> newFocus.requestFocus()
                F_CONFIRM -> confirmFocus.requestFocus()
                else -> { keyboard?.hide(); vm.run({ container.accountRepository.changePassword(current, new) }, UiText.res(R.string.password_changed)) }
            }
        }
    }

    val demo = container.demo.enabled
    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(R.string.password_change_title), onBack = onBack)
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(TtSpacing.screen)) {
            ContentWidth {
                Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.fieldGap)) {
                    TtPasswordField(
                        current, { current = it }, stringResource(R.string.field_current_password), required = true, error = errorOf(feedback, F_CURRENT),
                        imeAction = ImeAction.Next, keyboardActions = KeyboardActions(onNext = { newFocus.requestFocus() }),
                        focusRequester = currentFocus, onFocusLost = { feedback = feedback.blurred(F_CURRENT) },
                    )
                    TtPasswordField(
                        new, { new = it }, stringResource(R.string.field_new_password), required = true, error = errorOf(feedback, F_NEW),
                        helper = stringResource(R.string.field_password_helper),
                        imeAction = ImeAction.Next, keyboardActions = KeyboardActions(onNext = { confirmFocus.requestFocus() }),
                        focusRequester = newFocus, onFocusLost = { feedback = feedback.blurred(F_NEW) },
                    )
                    PasswordChecklist(PasswordPolicy.check(new, accountEmail))
                    TtPasswordField(
                        confirm, { confirm = it }, stringResource(R.string.field_new_password_repeat), required = true, error = errorOf(feedback, F_CONFIRM),
                        imeAction = ImeAction.Done, keyboardActions = KeyboardActions(onDone = { submit() }),
                        focusRequester = confirmFocus, onFocusLost = { feedback = feedback.blurred(F_CONFIRM) },
                    )
                    TtBanner(stringResource(R.string.password_relogin_note), BadgeTone.INFO)
                    // Demo mode (ADR 0017): the write guard refuses the password change, so say so up front.
                    if (demo) TtBanner(DemoWriteNotes.PASSWORD.asString(), BadgeTone.INFO)
                    FormMessage(vm)
                    TtPrimaryButton(stringResource(R.string.password_save), onClick = submit, loading = busy, enabled = !demo, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

// ---------------------------------------------------------------- notification preferences

/** Narrow port of the preference calls (unit-testable with a fake). */
interface NotificationPrefsSource {
    suspend fun preferences(): Result<List<NotificationPreference>>
    suspend fun update(items: List<NotificationPreference>): Result<List<NotificationPreference>>
}

class NotificationPrefsRepoSource(private val repo: NotificationRepository) : NotificationPrefsSource {
    override suspend fun preferences() = repo.preferences()
    override suspend fun update(items: List<NotificationPreference>) = repo.updatePreferences(items)
}

/**
 * Push preferences with an optimistic toggle. One save at a time: while a PUT is in flight further
 * toggles are ignored and the switches are disabled ([saving]). Before, two fast toggles sent two
 * overlapping PUTs and a failing older one rolled the screen back over the newer, successful state.
 */
class NotificationPrefsViewModel(private val source: NotificationPrefsSource) : ViewModel() {
    private val _state = MutableStateFlow<UiState<List<NotificationPreference>>>(UiState.Loading)
    val state: StateFlow<UiState<List<NotificationPreference>>> = _state
    val message = MutableStateFlow<UiText?>(null)
    private val _saving = MutableStateFlow(false)
    val saving: StateFlow<Boolean> = _saving
    init { load() }
    fun load() {
        _state.value = UiState.Loading
        viewModelScope.launch { _state.value = source.preferences().fold({ UiState.Success(it) }, { it.toErrorState() }) }
    }
    fun toggle(category: String, push: Boolean) {
        if (_saving.value) return
        val cur = (_state.value as? UiState.Success)?.data ?: return
        val next = cur.map { if (it.category == category) it.copy(pushEnabled = push) else it }
        _saving.value = true
        _state.value = UiState.Success(next)
        viewModelScope.launch {
            source.update(next).fold(
                { _state.value = UiState.Success(it); message.value = null },
                { message.value = it.userMessage; _state.value = UiState.Success(cur) },
            )
            _saving.value = false
        }
    }
}

fun prefLabel(c: String): UiText = when (c) {
    "PAYMENT" -> UiText.res(R.string.pref_payment); "CONSULTATION" -> UiText.res(R.string.pref_consultation)
    "MATERIAL" -> UiText.res(R.string.pref_material); "ACCOUNT" -> UiText.res(R.string.pref_account)
    "ANNOUNCEMENT" -> UiText.res(R.string.pref_announcement); "EARNINGS" -> UiText.res(R.string.pref_earnings)
    "ADMIN" -> UiText.res(R.string.pref_admin); else -> UiText.raw(c)
}

@Composable
fun NotificationPrefsScreen(container: AppContainer, onBack: () -> Unit) {
    val vm = viewModel { NotificationPrefsViewModel(NotificationPrefsRepoSource(container.notificationRepository)) }
    val state by vm.state.collectAsStateWithLifecycle()
    val msg by vm.message.collectAsStateWithLifecycle()
    val saving by vm.saving.collectAsStateWithLifecycle()
    val demo = container.demo.enabled
    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(R.string.notif_prefs_title), onBack = onBack)
        StateContent(state, onRetry = vm::load, modifier = Modifier.fillMaxSize()) { prefs ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(TtSpacing.screen), verticalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
                Text(stringResource(R.string.notif_prefs_note), color = TtTheme.colors.mutedText)
                // Demo mode (ADR 0017): the PUT is refused by the write guard; the switches are read-only.
                if (demo) TtBanner(DemoWriteNotes.NOTIF_PREFS.asString(), BadgeTone.INFO)
                msg?.let { ErrorBanner(it) }
                TtCard {
                    prefs.filter { it.category !in setOf("EARNINGS", "ADMIN") }.forEach { p ->
                        TtSwitchRow(prefLabel(p.category).asString(), checked = p.pushEnabled, onCheckedChange = { vm.toggle(p.category, it) }, description = stringResource(R.string.notif_push), enabled = !saving && !demo)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- help

@Composable
fun HelpScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(R.string.help_title), onBack = onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(TtSpacing.screen), verticalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
            TtCard {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                Text(stringResource(R.string.help_version, BuildConfig.VERSION_NAME), color = TtTheme.colors.mutedText)
                Spacer(Modifier.height(TtSpacing.s2))
                Text(stringResource(R.string.help_about))
            }
            TtCard {
                Text(stringResource(R.string.help_ai_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                Text(stringResource(R.string.help_ai))
            }
            TtCard {
                Text(stringResource(R.string.help_payment_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                Text(stringResource(R.string.help_payment))
            }
            TtCard {
                Text(stringResource(R.string.help_privacy_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                Text(stringResource(R.string.help_privacy))
            }
        }
    }
}
