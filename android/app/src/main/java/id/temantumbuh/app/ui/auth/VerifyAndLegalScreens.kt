package id.temantumbuh.app.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.temantumbuh.app.AppContainer
import id.temantumbuh.app.R
import id.temantumbuh.app.ui.common.UiText
import id.temantumbuh.app.ui.common.asString
import id.temantumbuh.app.ui.components.*
import id.temantumbuh.app.ui.theme.TtBorderWidth
import id.temantumbuh.app.ui.theme.TtSize
import id.temantumbuh.app.ui.theme.TtSpacing
import id.temantumbuh.app.ui.theme.TtTheme
import id.temantumbuh.app.ui.theme.TtTypeA

// TT-034: the "Verifikasi email" screen (6-digit code, resend with a 60 s countdown) and the in-app Terms & Privacy
// viewer. No token exists before the code is accepted; the verify screen is reached only with an email argument.

/** "0:45" for the resend countdown (pure). */
fun countdownText(seconds: Int): String = "%d:%02d".format(seconds.coerceAtLeast(0) / 60, seconds.coerceAtLeast(0) % 60)

/** Label of the resend button (pure): with the countdown while it runs. */
fun resendLabel(seconds: Int): UiText =
    if (seconds > 0) UiText.res(R.string.verify_resend_in, countdownText(seconds)) else UiText.res(R.string.verify_resend)

private val CodeBoxHeight = 56.dp

@Composable
fun VerifyEmailScreen(
    container: AppContainer,
    email: String,
    autoResend: Boolean,
    onVerified: () -> Unit,
    onBack: () -> Unit,
    emailSent: Boolean = true,
) {
    val vm = viewModel { VerifyEmailViewModel(container.authRepository, email, autoResend, emailSent) }
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(s.verified) { if (s.verified) onVerified() }
    val keyboard = LocalSoftwareKeyboardController.current
    val codeFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { codeFocus.requestFocus() } }

    AuthFrame(
        title = stringResource(R.string.verify_title),
        subtitle = stringResource(R.string.verify_subtitle),
        compactHeader = true,
        onBack = onBack,
        footer = {
            Text(
                stringResource(R.string.verify_spam_note), style = MaterialTheme.typography.bodySmall,
                color = TtTheme.colors.mutedText, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
            )
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(TtSize.minTouch).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Email, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
            Spacer(Modifier.width(TtSpacing.s3))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.verify_sent_to), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
                Text(s.email, style = TtTypeA.rowTitle)
            }
        }
        CodeBoxes(
            code = s.code,
            onCode = vm::onCode,
            isError = s.error != null,
            enabled = !s.loading,
            focusRequester = codeFocus,
            onDone = { keyboard?.hide(); vm.submit() },
        )
        if (s.needsPassword) {
            // No password in memory (e.g. the app was closed): the account password confirms the verification.
            TtPasswordField(
                value = s.password, onValueChange = vm::onPassword, label = stringResource(R.string.field_password), required = true,
                helper = stringResource(R.string.verify_password_helper),
                imeAction = ImeAction.Done, keyboardActions = KeyboardActions(onDone = { keyboard?.hide(); vm.submit() }),
            )
        }
        s.error?.let { ErrorBanner(it.asString()) }
        s.info?.let { TtBanner(it.asString(), BadgeTone.SUCCESS, live = true) }
        TtPrimaryButton(
            stringResource(R.string.verify_button), onClick = { keyboard?.hide(); vm.submit() },
            loading = s.loading, enabled = s.canSubmit, modifier = Modifier.fillMaxWidth(),
        )
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TtTextButton(
                resendLabel(s.resendSeconds).asString(), onClick = vm::resend,
                enabled = s.canResend, loading = s.resending,
            )
        }
    }
}

/**
 * Six code boxes over one hidden text field, so a pasted code (also with spaces or dashes) fills all boxes at once
 * and the numeric keyboard is used. TalkBack reads the field with its label and the digits typed so far.
 */
@Composable
private fun CodeBoxes(
    code: String,
    onCode: (String) -> Unit,
    isError: Boolean,
    enabled: Boolean,
    focusRequester: FocusRequester,
    onDone: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val label = stringResource(R.string.verify_code_label)
    var focused by remember { mutableStateOf(false) }
    // The cursor always sits at the end: the boxes show the digits in order.
    val value = TextFieldValue(code, selection = TextRange(code.length))
    BasicTextField(
        value = value,
        onValueChange = { onCode(it.text) },
        enabled = enabled,
        singleLine = true,
        cursorBrush = SolidColor(cs.primary.copy(alpha = 0f)),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = Modifier.fillMaxWidth()
            .focusRequester(focusRequester)
            .onFocusChanged { focused = it.isFocused }
            .semantics { contentDescription = label },
        decorationBox = { inner ->
            Box {
                // The real field is kept (invisible) for input, paste and accessibility.
                Box(Modifier.size(1.dp)) { inner() }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                    repeat(VERIFY_CODE_LENGTH) { i ->
                        val active = focused && (i == code.length || (i == VERIFY_CODE_LENGTH - 1 && code.length == VERIFY_CODE_LENGTH))
                        val border = when {
                            isError -> cs.error
                            active -> cs.primary
                            else -> cs.outlineVariant
                        }
                        Box(
                            Modifier.weight(1f).heightIn(min = CodeBoxHeight)
                                .background(cs.surface, MaterialTheme.shapes.medium)
                                .border(if (active || isError) TtBorderWidth.strong else TtBorderWidth.hairline, border, MaterialTheme.shapes.medium),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(code.getOrNull(i)?.toString().orEmpty(), style = TtTypeA.pageTitle, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        },
    )
}

// ---------------------------------------------------------------------------------------------
// Terms & Privacy viewer
// ---------------------------------------------------------------------------------------------

@Composable
fun LegalScreen(initialTab: Int, onBack: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(initialTab.coerceIn(LEGAL_TAB_TERMS, LEGAL_TAB_PRIVACY)) }
    val terms = stringResource(R.string.legal_terms_title)
    val privacy = stringResource(R.string.legal_privacy_title)
    val body = stringResource(if (tab == LEGAL_TAB_TERMS) R.string.legal_terms_body else R.string.legal_privacy_body)
    val blocks = remember(body) { legalBlocks(body) }
    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(R.string.legal_title), onBack = onBack)
        TtTabRow(listOf(terms, privacy), selected = tab, onSelect = { tab = it })
        // A new scroll state per tab: switching tabs starts the other text at its top.
        key(tab) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = TtSpacing.screen, vertical = TtSpacing.s4),
            ) {
                ContentWidth {
                    Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
                        Text(
                            if (tab == LEGAL_TAB_TERMS) terms else privacy, style = TtTypeA.pageTitle,
                            modifier = Modifier.semantics { heading() },
                        )
                        blocks.forEach { b ->
                            when (b) {
                                is LegalBlock.Heading -> Text(
                                    b.text, style = TtTypeA.rowTitle,
                                    modifier = Modifier.padding(top = TtSpacing.s2).semantics { heading() },
                                )
                                is LegalBlock.Paragraph -> Text(b.text, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        Spacer(Modifier.height(TtSpacing.s4))
                    }
                }
            }
        }
    }
}
