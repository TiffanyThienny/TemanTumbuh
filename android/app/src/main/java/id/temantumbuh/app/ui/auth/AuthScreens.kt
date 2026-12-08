package id.temantumbuh.app.ui.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.temantumbuh.app.AppContainer
import id.temantumbuh.app.R
import id.temantumbuh.app.ui.common.UiText
import id.temantumbuh.app.ui.common.asString
import id.temantumbuh.app.ui.common.resolve
import id.temantumbuh.app.ui.components.*
import id.temantumbuh.app.ui.theme.TtBorderWidth
import id.temantumbuh.app.ui.theme.TtElevation
import id.temantumbuh.app.ui.theme.TtIconSize
import id.temantumbuh.app.ui.theme.TtSize
import id.temantumbuh.app.ui.theme.TtSpacing
import id.temantumbuh.app.ui.theme.TtTheme
import id.temantumbuh.app.ui.theme.TtTypeA
import kotlinx.coroutines.launch

// Login and parent registration. Business behaviour (validation rules, repository calls, double-submit
// guard) stays in AuthViewModels.kt / AuthRules.kt; this file only adds presentation: validation timing
// (FormFeedback), focus order and IME actions, insets, password visibility and loading buttons.
// TT-034 redesign: a calm brand header (soft Sage gradient with fine sprout line art, the mark in a rounded tile,
// the wordmark and the tagline), one outlined form card and a footer link. No large flat blob shapes.

private const val F_EMAIL = "email"
private const val F_PASSWORD = "password"
private const val F_NAME = "name"
private const val F_PHONE = "phone"
private const val F_CONFIRM = "confirm"
private const val F_TERMS = "terms"

/** Tabs of the Terms & Privacy viewer. */
const val LEGAL_TAB_TERMS = 0
const val LEGAL_TAB_PRIVACY = 1

internal fun loginPasswordError(v: String): UiText? = if (v.isEmpty()) UiText.res(R.string.auth_error_password_required) else null
internal fun confirmError(password: String, confirm: String): UiText? =
    if (confirm != password) UiText.res(R.string.auth_error_confirm_mismatch) else null
internal fun termsError(accepted: Boolean, opened: Boolean = true): UiText? =
    if (!accepted) UiText.res(if (opened) R.string.auth_error_terms else R.string.auth_error_terms_open) else null

@Composable
fun LoginScreen(container: AppContainer, onLoggedIn: () -> Unit, onRegister: () -> Unit, onVerify: (String) -> Unit = {}) {
    val vm = viewModel { LoginViewModel(container.authRepository) }
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(s.loggedIn) { if (s.loggedIn) onLoggedIn() }
    // TT-034: 403 EMAIL_NOT_VERIFIED opens the verify screen for that email (a new code is requested there once).
    LaunchedEffect(s.verifyEmail) { s.verifyEmail?.let { onVerify(it); vm.verifyHandled() } }

    var feedback by rememberSaveable(stateSaver = FormFeedback.Saver) { mutableStateOf(FormFeedback()) }
    var forgot by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val emailFocus = remember { FocusRequester() }
    val passwordFocus = remember { FocusRequester() }
    val res = LocalContext.current.resources

    fun errorOf(fb: FormFeedback, field: String): String? = when (field) {
        F_EMAIL -> fb.errorFor(F_EMAIL, s.email, AuthValidation.email(s.email)?.resolve(res))
        F_PASSWORD -> fb.errorFor(F_PASSWORD, s.password, loginPasswordError(s.password)?.resolve(res))
        else -> null
    }

    val submit: () -> Unit = {
        if (!s.loading) {
            val next = feedback.submitAttempted()
            feedback = next
            when (next.firstInvalid(listOf(F_EMAIL, F_PASSWORD)) { errorOf(next, it) }) {
                F_EMAIL -> emailFocus.requestFocus()
                F_PASSWORD -> passwordFocus.requestFocus()
                else -> keyboard?.hide()
            }
            vm.submit()
        }
    }

    AuthFrame(
        title = stringResource(R.string.auth_login_title),
        subtitle = stringResource(R.string.auth_login_subtitle),
        footer = { AuthSwitchRow(stringResource(R.string.auth_no_account), stringResource(R.string.auth_register_short), onRegister, enabled = !s.loading) },
    ) {
        TtTextField(
            value = s.email, onValueChange = vm::onEmail, label = stringResource(R.string.field_email), required = true,
            error = errorOf(feedback, F_EMAIL),
            keyboardType = KeyboardType.Email, imeAction = ImeAction.Next,
            keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }),
            focusRequester = emailFocus, onFocusLost = { feedback = feedback.blurred(F_EMAIL) },
        )
        TtPasswordField(
            value = s.password, onValueChange = vm::onPassword, label = stringResource(R.string.field_password), required = true,
            error = errorOf(feedback, F_PASSWORD),
            imeAction = ImeAction.Done,
            keyboardActions = KeyboardActions(onDone = { submit() }),
            focusRequester = passwordFocus, onFocusLost = { feedback = feedback.blurred(F_PASSWORD) },
        )
        // Quiet link, right-aligned under the password (48dp target).
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            TtTextButton(stringResource(R.string.auth_forgot_link), onClick = { forgot = true }, enabled = !s.loading)
        }
        s.error?.let { ErrorBanner(it.asString()) }
        TtPrimaryButton(stringResource(R.string.auth_login_title), onClick = submit, loading = s.loading, modifier = Modifier.fillMaxWidth())
    }

    if (forgot) {
        AlertDialog(
            onDismissRequest = { forgot = false },
            title = { Text(stringResource(R.string.auth_forgot_link), modifier = Modifier.semantics { heading() }) },
            text = { Text(stringResource(R.string.auth_forgot_password)) },
            confirmButton = { TtTextButton(stringResource(R.string.action_understood), onClick = { forgot = false }) },
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = TtElevation.level0,
        )
    }
}

@Composable
fun RegisterScreen(
    container: AppContainer,
    onRegistered: () -> Unit,
    onBack: () -> Unit,
    onOpenLegal: (Int) -> Unit = {},
    onVerify: (email: String, emailSent: Boolean) -> Unit = { _, _ -> },
    onLogin: () -> Unit = onBack,
) {
    val vm = viewModel { RegisterViewModel(container.authRepository) }
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(s.registered) { if (s.registered) onRegistered() }
    // TT-034: a new account must verify its email before any token exists.
    LaunchedEffect(s.verifyEmail) { s.verifyEmail?.let { onVerify(it, s.verifyEmailSent); vm.verifyHandled() } }

    var feedback by rememberSaveable(stateSaver = FormFeedback.Saver) { mutableStateOf(FormFeedback()) }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val requesters = remember { listOf(F_NAME, F_EMAIL, F_PHONE, F_PASSWORD, F_CONFIRM).associateWith { FocusRequester() } }
    val order = listOf(F_NAME, F_EMAIL, F_PHONE, F_PASSWORD, F_CONFIRM, F_TERMS)

    // Field errors from the ViewModel (client check on submit, or server field errors) are bound to
    // the value that was sent; editing the field hides them again.
    val res = LocalContext.current.resources
    LaunchedEffect(s.errors) {
        if (s.errors.isNotEmpty()) {
            feedback = feedback.withServerErrors(
                s.errors.mapValues { (_, t) -> t.resolve(res) },
                mapOf(F_NAME to s.name, F_EMAIL to s.email, F_PHONE to s.phone, F_PASSWORD to s.password, F_CONFIRM to s.confirm),
            )
        }
    }

    fun errorOf(fb: FormFeedback, field: String): String? = when (field) {
        F_NAME -> fb.errorFor(F_NAME, s.name, AuthValidation.name(s.name)?.resolve(res))
        F_EMAIL -> fb.errorFor(F_EMAIL, s.email, AuthValidation.email(s.email)?.resolve(res))
        F_PHONE -> fb.errorFor(F_PHONE, s.phone, AuthValidation.phone(s.countryCode, s.phone)?.resolve(res))
        // The checklist below the field lists every rule; the field error only points to it (no repeated rule text).
        F_PASSWORD -> fb.errorFor(
            F_PASSWORD, s.password,
            AuthValidation.newPassword(s.password, s.email)?.let { res.getString(R.string.auth_error_password_see_rules) },
        )
        F_CONFIRM -> fb.errorFor(F_CONFIRM, s.confirm, confirmError(s.password, s.confirm)?.resolve(res))
        F_TERMS -> if (fb.submitted) termsError(s.acceptedTerms, s.legalOpened)?.resolve(res) else null
        else -> null
    }

    val submit: () -> Unit = {
        if (!s.loading) {
            val next = feedback.submitAttempted()
            feedback = next
            val first = next.firstInvalid(order) { errorOf(next, it) }
            val requester = first?.let { requesters[it] }
            if (requester != null) requester.requestFocus() else { focus.clearFocus(); keyboard?.hide() }
            vm.submit()
        }
    }
    val nextField = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) })
    val blur: (String) -> () -> Unit = { f -> { feedback = feedback.blurred(f) } }
    val openLegal: (Int) -> Unit = { tab -> vm.legalOpened(); onOpenLegal(tab) }

    AuthFrame(
        title = stringResource(R.string.auth_register_title),
        subtitle = stringResource(R.string.auth_register_subtitle),
        compactHeader = true,
        onBack = onBack,
        footer = { AuthSwitchRow(stringResource(R.string.auth_have_account), stringResource(R.string.auth_login_title), onLogin, enabled = !s.loading) },
    ) {
        // TT-030 A2: the app language is picked here and applies at once (the activity is recreated; the form
        // state survives in the ViewModel and rememberSaveable). Sent as `language` with the registration (TT-034).
        val language by container.appLanguage.current.collectAsStateWithLifecycle()
        val scope = rememberCoroutineScope()
        val codes = listOf("id", "en")
        TtSectionLabel(stringResource(R.string.language_label))
        TtSegmented(
            options = listOf(stringResource(R.string.language_name_id), stringResource(R.string.language_name_en)),
            selectedIndex = codes.indexOf(language),
            onSelect = { i -> if (!s.loading) scope.launch { container.appLanguage.set(codes[i]) } },
            groupLabel = stringResource(R.string.language_label),
        )
        Text(stringResource(R.string.form_required_note), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
        TtSectionLabel(stringResource(R.string.auth_section_personal))
        TtTextField(
            value = s.name, onValueChange = { v -> vm.update { it.copy(name = v) } }, label = stringResource(R.string.field_name), required = true,
            error = errorOf(feedback, F_NAME), imeAction = ImeAction.Next, keyboardActions = nextField,
            focusRequester = requesters[F_NAME], onFocusLost = blur(F_NAME),
        )
        TtTextField(
            value = s.email, onValueChange = { v -> vm.update { it.copy(email = v) } }, label = stringResource(R.string.field_email), required = true,
            error = errorOf(feedback, F_EMAIL), helper = stringResource(R.string.field_email_verify_helper),
            keyboardType = KeyboardType.Email, imeAction = ImeAction.Next, keyboardActions = nextField,
            focusRequester = requesters[F_EMAIL], onFocusLost = blur(F_EMAIL),
        )
        PhoneWithCountryField(
            countryCode = s.countryCode,
            onCountryCode = { code -> vm.update { it.copy(countryCode = code) } },
            phone = s.phone,
            onPhone = { v -> vm.update { it.copy(phone = v) } },
            error = errorOf(feedback, F_PHONE),
            nextField = nextField,
            focusRequester = requesters[F_PHONE],
            onFocusLost = blur(F_PHONE),
        )
        TtSectionLabel(stringResource(R.string.auth_section_security), Modifier.padding(top = TtSpacing.s2))
        TtPasswordField(
            value = s.password, onValueChange = { v -> vm.update { it.copy(password = v) } }, label = stringResource(R.string.field_password), required = true,
            error = errorOf(feedback, F_PASSWORD),
            imeAction = ImeAction.Next, keyboardActions = nextField,
            focusRequester = requesters[F_PASSWORD], onFocusLost = blur(F_PASSWORD),
        )
        PasswordChecklist(s.passwordChecks)
        TtPasswordField(
            value = s.confirm, onValueChange = { v -> vm.update { it.copy(confirm = v) } }, label = stringResource(R.string.field_password_repeat), required = true,
            error = errorOf(feedback, F_CONFIRM),
            imeAction = ImeAction.Done,
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus(); keyboard?.hide() }),
            focusRequester = requesters[F_CONFIRM], onFocusLost = blur(F_CONFIRM),
        )
        LegalConsentRow(
            checked = s.acceptedTerms,
            opened = s.legalOpened,
            onCheckedChange = vm::setAccepted,
            onOpen = openLegal,
            error = errorOf(feedback, F_TERMS),
        )
        s.error?.let { ErrorBanner(it.asString()) }
        Spacer(Modifier.height(TtSpacing.s1))
        TtPrimaryButton(
            stringResource(R.string.auth_register_button), onClick = submit, loading = s.loading, enabled = s.canSubmit,
            modifier = Modifier.fillMaxWidth(),
        )
        if (!s.canSubmit) {
            Text(
                stringResource(R.string.auth_register_disabled_hint), style = MaterialTheme.typography.bodySmall,
                color = TtTheme.colors.mutedText, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Checklist items in display order (pure, unit-tested): label and whether the rule is met. */
fun passwordChecklist(c: PasswordChecks): List<Pair<UiText, Boolean>> = listOf(
    UiText.res(R.string.pw_rule_length, PasswordPolicy.MIN_BYTES, PasswordPolicy.MAX_BYTES) to c.length,
    UiText.res(R.string.pw_rule_lower) to c.lowercase,
    UiText.res(R.string.pw_rule_upper) to c.uppercase,
    UiText.res(R.string.pw_rule_digit) to c.digit,
    UiText.res(R.string.pw_rule_symbol) to c.symbol,
    UiText.res(R.string.pw_rule_email) to c.noEmailName,
)

/** Live password checklist (TT-034): a filled check when a rule is met, an empty ring otherwise. */
@Composable
fun PasswordChecklist(checks: PasswordChecks, modifier: Modifier = Modifier) {
    val met = stringResource(R.string.pw_rule_met)
    val notMet = stringResource(R.string.pw_rule_not_met)
    val success = TtTheme.colors.success
    val ring = TtTheme.colors.borderStrong
    Column(modifier.fillMaxWidth().padding(start = TtSpacing.s1), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
        Text(stringResource(R.string.pw_rules_title), style = MaterialTheme.typography.labelLarge, color = TtTheme.colors.mutedText)
        passwordChecklist(checks).forEach { (label, ok) ->
            val text = label.asString()
            Row(
                Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = text; stateDescription = if (ok) met else notMet },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (ok) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = success, modifier = Modifier.size(TtIconSize.sm))
                } else {
                    Box(Modifier.size(TtIconSize.sm).padding(TtBorderWidth.hairline).border(TtBorderWidth.strong, ring, CircleShape))
                }
                Spacer(Modifier.width(TtSpacing.s2))
                Text(
                    text, style = MaterialTheme.typography.bodySmall,
                    color = if (ok) MaterialTheme.colorScheme.onSurface else TtTheme.colors.mutedText,
                )
            }
        }
    }
}

/**
 * Consent row (TT-034): the checkbox is enabled only after the Terms & Privacy viewer was opened. The text holds two
 * inline links, and a 48dp "Baca" button is shown until the viewer was opened.
 */
@Composable
private fun LegalConsentRow(
    checked: Boolean,
    opened: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onOpen: (Int) -> Unit,
    error: String?,
) {
    val cs = MaterialTheme.colorScheme
    val terms = stringResource(R.string.legal_terms_title)
    val privacy = stringResource(R.string.legal_privacy_title)
    val sentence = stringResource(R.string.auth_terms_consent, terms, privacy)
    val linkStyle = TextLinkStyles(SpanStyle(color = cs.primary, fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline))
    val annotated = remember(sentence, terms, privacy, linkStyle) {
        buildAnnotatedString {
            val links = listOf(terms to LEGAL_TAB_TERMS, privacy to LEGAL_TAB_PRIVACY)
                .mapNotNull { (t, tab) -> sentence.indexOf(t).takeIf { it >= 0 }?.let { Triple(it, t, tab) } }
                .sortedBy { it.first }
            var at = 0
            links.forEach { (start, t, tab) ->
                if (start < at) return@forEach
                append(sentence.substring(at, start))
                withLink(LinkAnnotation.Clickable("legal-$tab", linkStyle) { onOpen(tab) }) { append(t) }
                at = start + t.length
            }
            append(sentence.substring(at))
        }
    }
    val lockedNote = stringResource(R.string.auth_terms_locked)
    Column(Modifier.fillMaxWidth().semantics { if (error != null) error(error) }) {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                Modifier.size(TtSize.minTouch)
                    .toggleable(value = checked, enabled = opened, role = Role.Checkbox, onValueChange = onCheckedChange)
                    .semantics { contentDescription = sentence; if (!opened) stateDescription = lockedNote },
                contentAlignment = Alignment.Center,
            ) {
                Checkbox(
                    checked = checked, onCheckedChange = null, enabled = opened,
                    colors = CheckboxDefaults.colors(
                        uncheckedColor = if (error != null) cs.error else TtTheme.colors.borderStrong,
                        checkedColor = cs.primary,
                    ),
                )
            }
            Spacer(Modifier.width(TtSpacing.s1))
            Text(annotated, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(top = TtSpacing.s3))
        }
        // One short hint while the box is locked (the links above open the texts); the error replaces it.
        if (!opened && error == null) {
            Text(
                lockedNote, style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText,
                modifier = Modifier.padding(start = TtSize.minTouch + TtSpacing.s1),
            )
        }
        error?.let {
            Text(it, color = cs.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = TtSize.minTouch + TtSpacing.s1))
        }
    }
}

/** Logo tile sizes of the auth header; everything else uses the theme tokens. */
private val LogoSizeFull = 68.dp
private val LogoSizeCompact = 52.dp

/**
 * Scrollable auth layout (TT-034): the brand header, one outlined form card (max 480dp wide) and the footer link at
 * the bottom of the viewport on tall screens. imePadding() comes before verticalScroll, so the focused field and the
 * submit button can scroll above the keyboard; works from 320dp wide and at large font scales.
 */
@Composable
internal fun AuthFrame(
    title: String,
    subtitle: String,
    compactHeader: Boolean = false,
    onBack: (() -> Unit)? = null,
    footer: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).imePadding()) {
        val viewport = maxHeight
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Column(
                Modifier.fillMaxWidth().heightIn(min = viewport),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    AuthHeader(compact = compactHeader, onBack = onBack)
                    Surface(
                        shape = MaterialTheme.shapes.extraLarge,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(TtBorderWidth.hairline, MaterialTheme.colorScheme.outlineVariant),
                        shadowElevation = TtElevation.level1,
                        modifier = Modifier.widthIn(max = TtSize.formMaxWidth).fillMaxWidth().padding(horizontal = TtSpacing.screen),
                    ) {
                        Column(
                            Modifier.padding(horizontal = TtSpacing.s5, vertical = TtSpacing.s6),
                            verticalArrangement = Arrangement.spacedBy(TtSpacing.s3),
                        ) {
                            Text(title, style = TtTypeA.pageTitle, modifier = Modifier.semantics { heading() })
                            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText)
                            Spacer(Modifier.height(TtSpacing.s1))
                            content()
                        }
                    }
                }
                Box(Modifier.widthIn(max = TtSize.formMaxWidth).fillMaxWidth().padding(horizontal = TtSpacing.screen, vertical = TtSpacing.s4)) {
                    footer()
                }
            }
        }
    }
}

/**
 * Brand header: a soft Sage-to-cream gradient with fine sprout line art in the corners (decoration only), the mark in
 * a rounded surface tile, the wordmark in Forest Green and the tagline.
 */
@Composable
private fun AuthHeader(compact: Boolean, onBack: (() -> Unit)?) {
    val cs = MaterialTheme.colorScheme
    val line = cs.primary.copy(alpha = 0.18f)
    val dot = TtTheme.colors.accentDecor.copy(alpha = 0.45f)
    Box(
        Modifier.fillMaxWidth()
            .background(Brush.verticalGradient(listOf(cs.secondaryContainer, cs.background)))
            .drawBehind {
                // Fine sprout line art (Forest Green at low alpha) and two small Terracotta dots; decoration only.
                val u = size.minDimension / 100f
                val stroke = Stroke(width = 1.5f * u.coerceAtMost(2.5f), cap = StrokeCap.Round)
                fun sprout(x: Float, y: Float, s: Float, flip: Float) {
                    val stem = Path().apply { moveTo(x, y); quadraticTo(x + 4 * s * flip, y - 14 * s, x, y - 28 * s) }
                    drawPath(stem, line, style = stroke)
                    val leafA = Path().apply {
                        moveTo(x + 0.5f * s * flip, y - 16 * s)
                        quadraticTo(x + 14 * s * flip, y - 26 * s, x + 18 * s * flip, y - 18 * s)
                        quadraticTo(x + 10 * s * flip, y - 12 * s, x + 0.5f * s * flip, y - 16 * s)
                    }
                    val leafB = Path().apply {
                        moveTo(x, y - 24 * s)
                        quadraticTo(x - 12 * s * flip, y - 34 * s, x - 16 * s * flip, y - 26 * s)
                        quadraticTo(x - 8 * s * flip, y - 20 * s, x, y - 24 * s)
                    }
                    drawPath(leafA, line, style = stroke)
                    drawPath(leafB, line, style = stroke)
                }
                val s = 2.2f * u.coerceIn(1f, 2.4f) / 2f
                sprout(size.width * 0.12f, size.height * 0.92f, s, 1f)
                sprout(size.width * 0.9f, size.height * 0.6f, s * 0.8f, -1f)
                drawCircle(dot, radius = 3f * s, center = Offset(size.width * 0.2f, size.height * 0.28f))
                drawCircle(dot, radius = 2.2f * s, center = Offset(size.width * 0.82f, size.height * 0.2f))
            }
            .padding(bottom = if (compact) TtSpacing.s5 else TtSpacing.s8),
    ) {
        if (onBack != null) {
            TtIconButton(
                Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back), onClick = onBack,
                modifier = Modifier.align(Alignment.TopStart).padding(start = TtSpacing.s1, top = TtSpacing.s1),
            )
        }
        Column(
            Modifier.fillMaxWidth().padding(top = if (compact) TtSpacing.s8 else TtSpacing.s12, start = TtSpacing.s12, end = TtSpacing.s12)
                .semantics(mergeDescendants = true) {},
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = cs.surface,
                border = BorderStroke(TtBorderWidth.hairline, cs.outlineVariant),
                shadowElevation = TtElevation.level1,
                modifier = Modifier.size(if (compact) LogoSizeCompact else LogoSizeFull),
            ) {
                // The app's sprout mark (launcher foreground vector); the wordmark below names it.
                Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.height(TtSpacing.s3))
            Text(
                stringResource(R.string.app_name),
                style = if (compact) TtTypeA.panelTitle else TtTypeA.screenTitle,
                color = cs.primary,
            )
            if (!compact) {
                Spacer(Modifier.height(TtSpacing.s1))
                Text(
                    stringResource(R.string.auth_tagline),
                    style = MaterialTheme.typography.bodyLarge,
                    color = cs.onSecondaryContainer,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun PhoneWithCountryField(
    countryCode: String,
    onCountryCode: (String) -> Unit,
    phone: String,
    onPhone: (String) -> Unit,
    error: String?,
    nextField: KeyboardActions,
    focusRequester: FocusRequester?,
    onFocusLost: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.padding(top = TtSpacing.s2)) {
            Surface(
                onClick = { expanded = true },
                shape = MaterialTheme.shapes.medium,
                color = cs.surface,
                border = BorderStroke(TtBorderWidth.hairline, TtTheme.colors.borderStrong),
                modifier = Modifier.heightIn(min = 56.dp),
            ) {
                Row(
                    Modifier.padding(horizontal = TtSpacing.s3, vertical = TtSpacing.s3),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(TtSpacing.s1),
                ) {
                    Text(countryCode, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                    Text("▾", style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
                }
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                COUNTRY_DIAL_CODES.forEach { entry ->
                    DropdownMenuItem(
                        text = { Text(entry.label) },
                        onClick = { onCountryCode(entry.code); expanded = false },
                    )
                }
            }
        }
        TtTextField(
            value = phone,
            onValueChange = onPhone,
            label = stringResource(R.string.field_phone_optional),
            error = error,
            helper = stringResource(if (countryCode == "+62") R.string.field_phone_id_local_helper else R.string.field_phone_intl_helper),
            keyboardType = KeyboardType.Phone,
            imeAction = ImeAction.Next,
            keyboardActions = nextField,
            focusRequester = focusRequester,
            onFocusLost = onFocusLost,
            modifier = Modifier.weight(1f),
        )
    }
}

/** "Belum punya akun? Daftar" / "Sudah punya akun? Masuk": one centred line with a 48dp text link; wraps when narrow. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AuthSwitchRow(question: String, action: String, onClick: () -> Unit, enabled: Boolean) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(question, style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText, modifier = Modifier.align(Alignment.CenterVertically))
        TtTextButton(action, onClick = onClick, enabled = enabled)
    }
}
