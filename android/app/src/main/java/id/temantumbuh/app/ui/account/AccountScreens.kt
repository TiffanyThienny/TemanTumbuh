package id.temantumbuh.app.ui.account

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import id.temantumbuh.app.AppContainer
import id.temantumbuh.app.BuildConfig
import id.temantumbuh.app.R
import id.temantumbuh.app.data.api.userMessage
import id.temantumbuh.app.data.repository.NotificationRepository
import id.temantumbuh.app.domain.model.NotificationPreference
import id.temantumbuh.app.domain.navigation.Routes
import id.temantumbuh.app.ui.auth.AuthValidation
import id.temantumbuh.app.ui.auth.FormFeedback
import id.temantumbuh.app.ui.common.UiState
import id.temantumbuh.app.ui.common.toErrorState
import id.temantumbuh.app.ui.components.*
import id.temantumbuh.app.ui.theme.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

// ---------------------------------------------------------------- account home

@Composable
fun AccountScreen(container: AppContainer, navigate: (String) -> Unit, onLoggedOut: () -> Unit) {
    val user by container.authRepository.currentUser.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { container.authRepository.refreshMe() }
    var confirmLogout by rememberSaveable { mutableStateOf(false) }
    var loggingOut by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val language by container.preferences.language.collectAsStateWithLifecycle(initialValue = "id")

    Column(Modifier.fillMaxSize()) {
        TtTopBar("Akun")
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(TtSpacing.screen),
            verticalArrangement = Arrangement.spacedBy(TtSpacing.s5),
        ) {
            TtCard(onClick = { navigate(Routes.PROFILE) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = TtPillShape, color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(TtSize.avatar)) {
                        Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.Person, contentDescription = null) }
                    }
                    Spacer(Modifier.width(TtSpacing.s3))
                    Column(Modifier.weight(1f)) {
                        Text(user?.name ?: "Akun orang tua", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                        user?.email?.let { Text(it, color = TtTheme.colors.mutedText, style = MaterialTheme.typography.bodyMedium) }
                        Text("Ubah profil", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            TtListGroup("Pembelian") {
                TtListRow("Langganan", { navigate(Routes.SUBSCRIPTION) }, icon = Icons.Filled.Star)
                TtListDivider()
                TtListRow("Materi Saya", { navigate(Routes.LIBRARY) }, iconRes = R.drawable.ic_tt_library)
                TtListDivider()
                TtListRow("Riwayat Transaksi", { navigate(Routes.ORDERS) }, icon = Icons.Filled.ShoppingCart)
            }
            TtListGroup("Belajar & konsultasi") {
                TtListRow("Riwayat Belajar", { navigate(Routes.HISTORY) }, iconRes = R.drawable.ic_tt_school)
                TtListDivider()
                TtListRow("Jadwal Konsultasi", { navigate(Routes.BOOKINGS) }, icon = Icons.Filled.DateRange)
            }
            Column {
                Text("Bahasa belajar & suara", style = MaterialTheme.typography.titleSmall, color = TtTheme.colors.mutedText, modifier = Modifier.padding(start = TtSpacing.s1, bottom = TtSpacing.s2).semantics { heading() })
                TtCard {
                    Column(Modifier.selectableGroup()) {
                        listOf("id" to "Bahasa Indonesia", "en" to "English").forEach { (code, label) ->
                            TtRadioRow(label, selected = language == code, onClick = {
                                if (language != code) scope.launch {
                                    container.preferences.setLanguage(code)
                                    container.accountRepository.update(null, null, code)
                                }
                            })
                        }
                    }
                }
            }
            TtListGroup("Pengaturan") {
                TtListRow("Pengaturan Notifikasi", { navigate(Routes.NOTIF_PREFS) }, icon = Icons.Filled.Notifications)
                TtListDivider()
                TtListRow("Ubah Kata Sandi", { navigate(Routes.PASSWORD) }, icon = Icons.Filled.Lock)
                TtListDivider()
                TtListRow("Bantuan & Tentang", { navigate(Routes.HELP) }, icon = Icons.Filled.Info)
            }
            TtButton(
                "Keluar", onClick = { confirmLogout = true }, variant = TtButtonVariant.TEXT,
                leadingIcon = Icons.AutoMirrored.Filled.ExitToApp, modifier = Modifier.fillMaxWidth(),
            )
        }
    }
    if (confirmLogout) {
        TtConfirmDialog(
            title = "Keluar dari akun?",
            body = "Kamu perlu masuk lagi dengan email dan kata sandi untuk memakai aplikasi.",
            confirmLabel = "Keluar",
            destructive = true,
            confirmLoading = loggingOut,
            onConfirm = {
                loggingOut = true
                scope.launch { container.authRepository.logout(); loggingOut = false; confirmLogout = false; onLoggedOut() }
            },
            onDismiss = { confirmLogout = false },
        )
    }
}

// ---------------------------------------------------------------- forms

class FormViewModel : ViewModel() {
    val busy = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)
    /** true when [message] is an error (banner style; the text always carries the meaning). */
    val isError = MutableStateFlow(false)
    val done = MutableStateFlow(false)
    fun run(block: suspend () -> Result<*>, ok: String) {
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
    msg?.let { if (err) ErrorBanner(it) else TtBanner(it, BadgeTone.SUCCESS, live = true) }
}

private const val F_NAME = "name"
private const val F_CURRENT = "current"
private const val F_NEW = "new"
private const val F_CONFIRM = "confirm"

internal fun currentPasswordError(v: String): String? = if (v.isEmpty()) "Kata sandi saat ini wajib diisi" else null
internal fun repeatPasswordError(new: String, confirm: String): String? = if (confirm != new) "Konfirmasi kata sandi tidak sama" else null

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
    val nameError = feedback.errorFor(F_NAME, name, AuthValidation.name(name))

    val submit: () -> Unit = {
        feedback = feedback.submitAttempted()
        if (AuthValidation.name(name) != null) nameFocus.requestFocus()
        else {
            keyboard?.hide()
            vm.run({
                container.accountRepository.update(name.trim(), phone.trim(), null)
                    .onSuccess { container.authRepository.setUser(it) }
            }, "Profil disimpan.")
        }
    }

    Column(Modifier.fillMaxSize()) {
        TtTopBar("Ubah Profil", onBack = onBack)
        Column(
            Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(TtSpacing.screen),
            verticalArrangement = Arrangement.spacedBy(TtSpacing.fieldGap),
        ) {
            ContentWidth {
                Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.fieldGap)) {
                    TtTextField(
                        name, { name = it }, "Nama", required = true, error = nameError,
                        imeAction = ImeAction.Next, focusRequester = nameFocus,
                        onFocusLost = { feedback = feedback.blurred(F_NAME) },
                    )
                    TtTextField(
                        phone, { phone = it }, "Nomor HP", helper = "Opsional. Contoh: 08123456789",
                        keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done,
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                    )
                    Text("Email: ${user?.email.orEmpty()} (tidak bisa diubah)", color = TtTheme.colors.mutedText, style = MaterialTheme.typography.bodyMedium)
                    FormMessage(vm)
                    TtPrimaryButton("Simpan", onClick = submit, loading = busy, modifier = Modifier.fillMaxWidth())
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

    fun errorOf(fb: FormFeedback, field: String): String? = when (field) {
        F_CURRENT -> fb.errorFor(F_CURRENT, current, currentPasswordError(current))
        F_NEW -> fb.errorFor(F_NEW, new, AuthValidation.newPassword(new))
        F_CONFIRM -> fb.errorFor(F_CONFIRM, confirm, repeatPasswordError(new, confirm))
        else -> null
    }
    // The server revokes all sessions after a password change, so sign in again.
    LaunchedEffect(done) { if (done) { container.authRepository.logout(); onLoggedOut() } }

    val submit: () -> Unit = {
        if (!busy) {
            val next = feedback.submitAttempted()
            feedback = next
            when (next.firstInvalid(listOf(F_CURRENT, F_NEW, F_CONFIRM)) { errorOf(next, it) }) {
                F_CURRENT -> currentFocus.requestFocus()
                F_NEW -> newFocus.requestFocus()
                F_CONFIRM -> confirmFocus.requestFocus()
                else -> { keyboard?.hide(); vm.run({ container.accountRepository.changePassword(current, new) }, "Kata sandi diubah.") }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        TtTopBar("Ubah Kata Sandi", onBack = onBack)
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(TtSpacing.screen)) {
            ContentWidth {
                Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.fieldGap)) {
                    TtPasswordField(
                        current, { current = it }, "Kata sandi saat ini", required = true, error = errorOf(feedback, F_CURRENT),
                        imeAction = ImeAction.Next, keyboardActions = KeyboardActions(onNext = { newFocus.requestFocus() }),
                        focusRequester = currentFocus, onFocusLost = { feedback = feedback.blurred(F_CURRENT) },
                    )
                    TtPasswordField(
                        new, { new = it }, "Kata sandi baru", required = true, error = errorOf(feedback, F_NEW),
                        helper = "Minimal 8 karakter, berisi huruf dan angka",
                        imeAction = ImeAction.Next, keyboardActions = KeyboardActions(onNext = { confirmFocus.requestFocus() }),
                        focusRequester = newFocus, onFocusLost = { feedback = feedback.blurred(F_NEW) },
                    )
                    TtPasswordField(
                        confirm, { confirm = it }, "Ulangi kata sandi baru", required = true, error = errorOf(feedback, F_CONFIRM),
                        imeAction = ImeAction.Done, keyboardActions = KeyboardActions(onDone = { submit() }),
                        focusRequester = confirmFocus, onFocusLost = { feedback = feedback.blurred(F_CONFIRM) },
                    )
                    TtBanner("Setelah diubah, kamu perlu masuk kembali di semua perangkat.", BadgeTone.INFO)
                    FormMessage(vm)
                    TtPrimaryButton("Simpan Kata Sandi", onClick = submit, loading = busy, modifier = Modifier.fillMaxWidth())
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
    val message = MutableStateFlow<String?>(null)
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

fun prefLabel(c: String) = when (c) {
    "PAYMENT" -> "Pembayaran"; "CONSULTATION" -> "Konsultasi"; "MATERIAL" -> "Materi"; "ACCOUNT" -> "Akun"
    "ANNOUNCEMENT" -> "Pengumuman"; "EARNINGS" -> "Pendapatan"; "ADMIN" -> "Admin"; else -> c
}

@Composable
fun NotificationPrefsScreen(container: AppContainer, onBack: () -> Unit) {
    val vm = viewModel { NotificationPrefsViewModel(NotificationPrefsRepoSource(container.notificationRepository)) }
    val state by vm.state.collectAsStateWithLifecycle()
    val msg by vm.message.collectAsStateWithLifecycle()
    val saving by vm.saving.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        TtTopBar("Pengaturan Notifikasi", onBack = onBack)
        StateContent(state, onRetry = vm::load, modifier = Modifier.fillMaxSize()) { prefs ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(TtSpacing.screen), verticalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
                Text("Notifikasi di aplikasi selalu tersimpan. Pengaturan ini hanya mengatur notifikasi push di ponsel.", color = TtTheme.colors.mutedText)
                msg?.let { ErrorBanner(it) }
                TtCard {
                    prefs.filter { it.category !in setOf("EARNINGS", "ADMIN") }.forEach { p ->
                        TtSwitchRow(prefLabel(p.category), checked = p.pushEnabled, onCheckedChange = { vm.toggle(p.category, it) }, description = "Notifikasi push", enabled = !saving)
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
        TtTopBar("Bantuan & Tentang", onBack = onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(TtSpacing.screen), verticalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
            TtCard {
                Text("TemanTumbuh", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                Text("Versi ${BuildConfig.VERSION_NAME}", color = TtTheme.colors.mutedText)
                Spacer(Modifier.height(TtSpacing.s2))
                Text("Aplikasi untuk Ayah/Bunda menemani si kecil belajar angka, huruf, kosakata, dan benda sehari-hari. Anak tidak memiliki akun sendiri dan tidak perlu memegang ponsel.")
            }
            TtCard {
                SimulationBadge()
                Spacer(Modifier.height(TtSpacing.s2))
                Text(simulationDisclaimerText(null), style = MaterialTheme.typography.titleSmall)
                Text("Fitur tebak benda dan gerakan jari adalah simulasi. Tidak ada model AI sungguhan dan tidak ada gambar kamera yang dianalisis, disimpan, atau dikirim.")
            }
            TtCard {
                Text("Pembayaran", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                Text("Pembayaran diproses melalui Midtrans. Status pembayaran selalu dikonfirmasi oleh server TemanTumbuh.")
            }
            TtCard {
                Text("Kebijakan Privasi", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                Text("Kami hanya menyimpan data akun orang tua dan aktivitas belajar di akun tersebut. Hubungi bantuan untuk penghapusan data.")
            }
        }
    }
}
