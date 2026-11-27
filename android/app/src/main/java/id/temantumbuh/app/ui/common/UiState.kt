package id.temantumbuh.app.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.data.api.userMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    /** [offline] = data came from the local cache because the network failed. */
    data class Success<T>(val data: T, val offline: Boolean = false) : UiState<T>
    data class Error(val message: String, val offline: Boolean) : UiState<Nothing>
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
