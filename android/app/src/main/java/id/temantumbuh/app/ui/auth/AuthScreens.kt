package id.temantumbuh.app.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.temantumbuh.app.AppContainer
import id.temantumbuh.app.ui.components.*
import id.temantumbuh.app.ui.theme.TtElevation
import id.temantumbuh.app.ui.theme.TtSize
import id.temantumbuh.app.ui.theme.TtSpacing
import id.temantumbuh.app.ui.theme.TtTheme

// Login and parent registration. Business behaviour (validation rules, repository calls, double-submit
// guard) stays in AuthViewModels.kt; this file only adds presentation: validation timing (FormFeedback),
// focus order and IME actions, insets, password visibility and loading buttons.

private const val F_EMAIL = "email"
private const val F_PASSWORD = "password"
private const val F_NAME = "name"
private const val F_PHONE = "phone"
private const val F_CONFIRM = "confirm"
private const val F_TERMS = "terms"

internal fun loginPasswordError(v: String): String? = if (v.isEmpty()) "Kata sandi wajib diisi" else null
internal fun confirmError(password: String, confirm: String): String? =
    if (confirm != password) "Konfirmasi kata sandi tidak sama" else null
internal fun termsError(accepted: Boolean): String? = if (!accepted) "Setujui syarat dan ketentuan" else null

@Composable
fun LoginScreen(container: AppContainer, onLoggedIn: () -> Unit, onRegister: () -> Unit) {
    val vm = viewModel { LoginViewModel(container.authRepository) }
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(s.loggedIn) { if (s.loggedIn) onLoggedIn() }

    var feedback by rememberSaveable(stateSaver = FormFeedback.Saver) { mutableStateOf(FormFeedback()) }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val emailFocus = remember { FocusRequester() }
    val passwordFocus = remember { FocusRequester() }

    fun errorOf(fb: FormFeedback, field: String): String? = when (field) {
        F_EMAIL -> fb.errorFor(F_EMAIL, s.email, AuthValidation.email(s.email))
        F_PASSWORD -> fb.errorFor(F_PASSWORD, s.password, loginPasswordError(s.password))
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

    AuthFrame(title = "Selamat datang", subtitle = "Masuk untuk menemani si kecil belajar di rumah.") {
        TtTextField(
            value = s.email, onValueChange = vm::onEmail, label = "Email", required = true,
            error = errorOf(feedback, F_EMAIL),
            keyboardType = KeyboardType.Email, imeAction = ImeAction.Next,
            keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }),
            focusRequester = emailFocus, onFocusLost = { feedback = feedback.blurred(F_EMAIL) },
        )
        TtPasswordField(
            value = s.password, onValueChange = vm::onPassword, label = "Kata sandi", required = true,
            error = errorOf(feedback, F_PASSWORD),
            imeAction = ImeAction.Done,
            keyboardActions = KeyboardActions(onDone = { submit() }),
            focusRequester = passwordFocus, onFocusLost = { feedback = feedback.blurred(F_PASSWORD) },
        )
        s.error?.let { ErrorBanner(it) }
        TtPrimaryButton("Masuk", onClick = submit, loading = s.loading, modifier = Modifier.fillMaxWidth())
        Text(
            "Lupa kata sandi? Hubungi bantuan TemanTumbuh.",
            style = MaterialTheme.typography.bodyMedium,
            color = TtTheme.colors.mutedText,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text("Belum punya akun?", style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        TtSecondaryButton("Daftar akun baru", onClick = onRegister, modifier = Modifier.fillMaxWidth(), enabled = !s.loading)
    }
}

@Composable
fun RegisterScreen(container: AppContainer, onRegistered: () -> Unit, onBack: () -> Unit) {
    val vm = viewModel { RegisterViewModel(container.authRepository) }
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(s.registered) { if (s.registered) onRegistered() }

    var feedback by rememberSaveable(stateSaver = FormFeedback.Saver) { mutableStateOf(FormFeedback()) }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val requesters = remember { listOf(F_NAME, F_EMAIL, F_PHONE, F_PASSWORD, F_CONFIRM).associateWith { FocusRequester() } }
    val order = listOf(F_NAME, F_EMAIL, F_PHONE, F_PASSWORD, F_CONFIRM, F_TERMS)

    // Field errors from the ViewModel (client check on submit, or server field errors) are bound to
    // the value that was sent; editing the field hides them again.
    LaunchedEffect(s.errors) {
        if (s.errors.isNotEmpty()) {
            feedback = feedback.withServerErrors(
                s.errors,
                mapOf(F_NAME to s.name, F_EMAIL to s.email, F_PHONE to s.phone, F_PASSWORD to s.password, F_CONFIRM to s.confirm),
            )
        }
    }

    fun errorOf(fb: FormFeedback, field: String): String? = when (field) {
        F_NAME -> fb.errorFor(F_NAME, s.name, AuthValidation.name(s.name))
        F_EMAIL -> fb.errorFor(F_EMAIL, s.email, AuthValidation.email(s.email))
        F_PHONE -> fb.errorFor(F_PHONE, s.phone, null)
        F_PASSWORD -> fb.errorFor(F_PASSWORD, s.password, AuthValidation.newPassword(s.password))
        F_CONFIRM -> fb.errorFor(F_CONFIRM, s.confirm, confirmError(s.password, s.confirm))
        F_TERMS -> if (fb.submitted) termsError(s.acceptedTerms) else null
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

    AuthFrame(
        title = "Daftar akun orang tua",
        subtitle = "Akun ini untuk Ayah/Bunda. Si kecil belajar bersama Anda tanpa akun sendiri.",
        onBack = onBack,
    ) {
        Text("Kolom bertanda * wajib diisi.", style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
        TtTextField(
            value = s.name, onValueChange = { v -> vm.update { it.copy(name = v) } }, label = "Nama", required = true,
            error = errorOf(feedback, F_NAME), imeAction = ImeAction.Next, keyboardActions = nextField,
            focusRequester = requesters[F_NAME], onFocusLost = blur(F_NAME),
        )
        TtTextField(
            value = s.email, onValueChange = { v -> vm.update { it.copy(email = v) } }, label = "Email", required = true,
            error = errorOf(feedback, F_EMAIL), keyboardType = KeyboardType.Email, imeAction = ImeAction.Next, keyboardActions = nextField,
            focusRequester = requesters[F_EMAIL], onFocusLost = blur(F_EMAIL),
        )
        TtTextField(
            value = s.phone, onValueChange = { v -> vm.update { it.copy(phone = v) } }, label = "Nomor HP (opsional)",
            error = errorOf(feedback, F_PHONE), helper = "Contoh: 081234567890",
            keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next, keyboardActions = nextField,
            focusRequester = requesters[F_PHONE], onFocusLost = blur(F_PHONE),
        )
        TtPasswordField(
            value = s.password, onValueChange = { v -> vm.update { it.copy(password = v) } }, label = "Kata sandi", required = true,
            error = errorOf(feedback, F_PASSWORD), helper = "Minimal 8 karakter, berisi huruf dan angka",
            imeAction = ImeAction.Next, keyboardActions = nextField,
            focusRequester = requesters[F_PASSWORD], onFocusLost = blur(F_PASSWORD),
        )
        TtPasswordField(
            value = s.confirm, onValueChange = { v -> vm.update { it.copy(confirm = v) } }, label = "Ulangi kata sandi", required = true,
            error = errorOf(feedback, F_CONFIRM),
            imeAction = ImeAction.Done,
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus(); keyboard?.hide() }),
            focusRequester = requesters[F_CONFIRM], onFocusLost = blur(F_CONFIRM),
        )
        TtCheckboxRow(
            label = "Saya menyetujui Syarat & Ketentuan dan Kebijakan Privasi",
            checked = s.acceptedTerms,
            onCheckedChange = { c -> vm.update { it.copy(acceptedTerms = c) } },
            error = errorOf(feedback, F_TERMS),
        )
        s.error?.let { ErrorBanner(it) }
        TtPrimaryButton("Daftar", onClick = submit, loading = s.loading, modifier = Modifier.fillMaxWidth())
        TtTextButton("Sudah punya akun? Masuk", onClick = onBack, modifier = Modifier.fillMaxWidth(), enabled = !s.loading)
    }
}

/**
 * Scrollable auth layout: works from 320dp wide, content max 480dp, imePadding() before
 * verticalScroll so the focused field and the submit button can scroll above the keyboard.
 */
@Composable
private fun AuthFrame(title: String, subtitle: String, onBack: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = TtSpacing.screen, vertical = TtSpacing.s4),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = TtSize.formMaxWidth).fillMaxWidth()) {
            if (onBack != null) {
                TtIconButton(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali", onClick = onBack, modifier = Modifier.offset(x = -TtSpacing.s3))
            } else {
                Spacer(Modifier.height(TtSpacing.s8))
            }
            BrandMark()
            Spacer(Modifier.height(TtSpacing.s4))
            Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(TtSpacing.s1))
            Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = TtTheme.colors.mutedText)
            Spacer(Modifier.height(TtSpacing.s5))
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = TtElevation.level1),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(TtSpacing.cardPadding), verticalArrangement = Arrangement.spacedBy(TtSpacing.s3), content = content)
            }
            Spacer(Modifier.height(TtSpacing.s6))
        }
    }
}

@Composable
private fun BrandMark() {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics(mergeDescendants = true) {}) {
        Box(
            Modifier.size(TtSize.minTouch).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("🌱", style = MaterialTheme.typography.titleLarge, modifier = Modifier.clearAndSetSemantics {})
        }
        Spacer(Modifier.width(TtSpacing.s3))
        Column {
            Text("TemanTumbuh", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            // Decorative terracotta accent (accentDecor: decoration only, never text).
            Box(Modifier.width(TtSpacing.s10).height(TtSpacing.s1).background(TtTheme.colors.accentDecor, MaterialTheme.shapes.extraSmall))
        }
    }
}

