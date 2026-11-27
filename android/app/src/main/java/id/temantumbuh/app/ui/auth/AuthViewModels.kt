package id.temantumbuh.app.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.data.api.userMessage
import id.temantumbuh.app.data.repository.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")

object AuthValidation {
    fun email(v: String): String? = if (EMAIL.matches(v.trim())) null else "Email belum valid. Contoh: nama@email.com"
    /** Mirrors the contract: 8-72 chars, at least one letter and one digit. */
    fun newPassword(v: String): String? = when {
        v.length < 8 -> "Minimal 8 karakter"
        v.length > 72 -> "Maksimal 72 karakter"
        !v.any { it.isLetter() } || !v.any { it.isDigit() } -> "Harus berisi huruf dan angka"
        else -> null
    }
    fun name(v: String): String? = if (v.trim().length in 2..100) null else "Nama perlu 2–100 karakter"
}

data class LoginState(
    val email: String = "",
    val password: String = "",
    val emailError: String? = null,
    val passwordError: String? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val loggedIn: Boolean = false,
)

class LoginViewModel(private val auth: AuthRepository) : ViewModel() {
    private val _state = MutableStateFlow(LoginState())
    val state: StateFlow<LoginState> = _state

    fun onEmail(v: String) = _state.update { it.copy(email = v, emailError = null, error = null) }
    fun onPassword(v: String) = _state.update { it.copy(password = v, passwordError = null, error = null) }

    fun submit() {
        val s = _state.value
        if (s.loading) return // double-tap protection
        val emailErr = AuthValidation.email(s.email)
        val passErr = if (s.password.isEmpty()) "Kata sandi wajib diisi" else null
        if (emailErr != null || passErr != null) {
            _state.update { it.copy(emailError = emailErr, passwordError = passErr) }
            return
        }
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            auth.login(s.email, s.password).fold(
                onSuccess = { _state.update { it.copy(loading = false, loggedIn = true) } },
                onFailure = { e -> _state.update { it.copy(loading = false, error = loginMessage(e)) } },
            )
        }
    }

    private fun loginMessage(e: Throwable): String = when {
        e is AppError.Api && e.httpStatus == 401 -> "Email atau kata sandi salah"
        e is AppError.Api && e.code == "ACCOUNT_SUSPENDED" -> "Akun dinonaktifkan. Hubungi bantuan."
        e is AppError.Api && e.httpStatus == 429 -> "Terlalu banyak percobaan. Coba lagi nanti."
        else -> e.userMessage
    }
}

data class RegisterState(
    val name: String = "",
    val email: String = "",
    val phone: String = "",
    val password: String = "",
    val confirm: String = "",
    val acceptedTerms: Boolean = false,
    val errors: Map<String, String> = emptyMap(),
    val loading: Boolean = false,
    val error: String? = null,
    val registered: Boolean = false,
)

class RegisterViewModel(private val auth: AuthRepository) : ViewModel() {
    private val _state = MutableStateFlow(RegisterState())
    val state: StateFlow<RegisterState> = _state

    fun update(transform: (RegisterState) -> RegisterState) = _state.update { transform(it).copy(error = null) }

    fun submit() {
        val s = _state.value
        if (s.loading) return
        val errors = buildMap {
            AuthValidation.name(s.name)?.let { put("name", it) }
            AuthValidation.email(s.email)?.let { put("email", it) }
            AuthValidation.newPassword(s.password)?.let { put("password", it) }
            if (s.confirm != s.password) put("confirm", "Konfirmasi kata sandi tidak sama")
            if (!s.acceptedTerms) put("terms", "Setujui syarat dan ketentuan")
        }
        if (errors.isNotEmpty()) { _state.update { it.copy(errors = errors) }; return }
        _state.update { it.copy(loading = true, errors = emptyMap()) }
        viewModelScope.launch {
            auth.registerParent(s.name, s.email, s.password, s.phone).fold(
                onSuccess = { _state.update { it.copy(loading = false, registered = true) } },
                onFailure = { e ->
                    val emailTaken = e is AppError.Api && e.code == "EMAIL_TAKEN"
                    // Presentation mapping: EMAIL_TAKEN is also shown on the email field.
                    val fieldErrors = (e as? AppError.Api)?.fieldErrors.orEmpty() +
                        (if (emailTaken) mapOf("email" to "Email sudah terdaftar. Masuk dengan email ini atau pakai email lain.") else emptyMap())
                    val msg = if (emailTaken) "Email sudah terdaftar" else e.userMessage
                    _state.update { it.copy(loading = false, error = msg, errors = fieldErrors) }
                },
            )
        }
    }
}
