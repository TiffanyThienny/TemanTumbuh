package id.temantumbuh.app.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.R
import id.temantumbuh.app.data.api.toAppError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    /** [offline] = data came from the local cache because the network failed. */
    data class Success<T>(val data: T, val offline: Boolean = false) : UiState<T>
    data class Error(val message: UiText, val offline: Boolean) : UiState<Nothing>
}

/**
 * Text to show for a failure (TT-030 A2): localized app text for offline, unknown and mapped errors; the
 * server's own message (single language, from the API) otherwise.
 */
val Throwable.userMessage: UiText
    get() = when (val e = toAppError()) {
        is AppError.Offline -> UiText.res(R.string.error_offline)
        is AppError.Unknown -> UiText.res(R.string.error_generic)
        // The demo write guard answers like the server; its note is app text (debug demo mode only).
        is AppError.Api -> e.text ?: (if (e.code == "DEMO_READ_ONLY") UiText.res(R.string.demo_read_only) else null) ?: e.message?.takeIf { it.isNotBlank() }?.let { UiText.raw(it) } ?: UiText.res(R.string.error_generic)
    }

fun Throwable.toErrorState(): UiState.Error = UiState.Error(userMessage, this is AppError.Offline)

val <T> UiState<T>.dataOrNull: T? get() = (this as? UiState.Success<T>)?.data

/** Generic "load + retry" ViewModel for read-only screens. */
class LoaderViewModel<T>(private val loader: suspend () -> Result<T>) : ViewModel() {
    private val _state = MutableStateFlow<UiState<T>>(UiState.Loading)
    val state: StateFlow<UiState<T>> = _state

    init { reload() }

    fun reload(showLoading: Boolean = true) {
        if (showLoading) _state.value = UiState.Loading
        viewModelScope.launch {
            _state.value = loader().fold({ UiState.Success(it) }, { it.toErrorState() })
        }
    }
}
