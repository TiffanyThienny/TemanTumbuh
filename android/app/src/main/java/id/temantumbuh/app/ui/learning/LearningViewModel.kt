package id.temantumbuh.app.ui.learning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.temantumbuh.app.data.prefs.PreferencesRepository
import id.temantumbuh.app.data.repository.LearningRepository
import id.temantumbuh.app.domain.learning.LearningItem
import id.temantumbuh.app.domain.learning.LearningItemMapper
import id.temantumbuh.app.domain.model.LearningContent
import id.temantumbuh.app.ui.common.UiState
import id.temantumbuh.app.ui.common.toErrorState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

fun categoryLabel(code: String) = when (code) {
    "NUMBER" -> "Angka"
    "LETTER" -> "Huruf"
    "VOCABULARY" -> "Kosakata"
    "OBJECT" -> "Benda"
    else -> code
}

enum class Feedback { NONE, CORRECT, TRY_AGAIN }

data class LearningUi(
    val contents: UiState<List<LearningContent>> = UiState.Loading,
    val language: String = "id",
    val index: Int = 0,
    val completed: Set<String> = emptySet(),
    val feedback: Feedback = Feedback.NONE,
    val sessionId: String? = null,
    /** Tracking failed (e.g. backend 503 when MongoDB is down). Learning still works. */
    val trackingUnavailable: Boolean = false,
    val finishing: Boolean = false,
    val finishedSessionId: String? = null,
) {
    val items: List<LearningItem>
        get() = (contents as? UiState.Success)?.data?.map { LearningItemMapper.map(it, language) }.orEmpty()
    val current: LearningItem? get() = items.getOrNull(index)
}

class LearningViewModel(
    private val category: String,
    private val repo: LearningRepository,
    private val prefs: PreferencesRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(LearningUi())
    val state: StateFlow<LearningUi> = _state

    init {
        viewModelScope.launch {
            _state.update { it.copy(language = prefs.language.first()) }
            load()
        }
    }

    fun load() {
        _state.update { it.copy(contents = UiState.Loading) }
        viewModelScope.launch {
            repo.contents(category).fold(
                onSuccess = { cached ->
                    _state.update { it.copy(contents = UiState.Success(cached.data, cached.fromCache), index = 0) }
                    if (_state.value.sessionId == null) startSession()
                    viewed()
                },
                onFailure = { e -> _state.update { it.copy(contents = e.toErrorState()) } },
            )
        }
    }

    private suspend fun startSession() {
        repo.startSession(category).fold(
            onSuccess = { s -> _state.update { it.copy(sessionId = s.id, trackingUnavailable = false) } },
            onFailure = { _state.update { it.copy(trackingUnavailable = true) } },
        )
    }

    fun toggleLanguage() {
        val next = if (_state.value.language == "id") "en" else "id"
        _state.update { it.copy(language = next) }
        viewModelScope.launch { prefs.setLanguage(next) }
    }

    fun go(delta: Int) {
        val size = _state.value.items.size
        if (size == 0) return
        val next = (_state.value.index + delta).coerceIn(0, size - 1)
        if (next == _state.value.index) return
        _state.update { it.copy(index = next, feedback = Feedback.NONE) }
        viewed()
    }

    fun audioPlayed() = event("AUDIO_PLAYED")

    /** Answer for the number quiz; non-shaming feedback. */
    fun answer(choice: String) {
        val item = _state.value.current ?: return
        if (choice == item.glyph) markCompleted() else _state.update { it.copy(feedback = Feedback.TRY_AGAIN) }
    }

    fun markCompleted() {
        val item = _state.value.current ?: return
        val first = item.id !in _state.value.completed
        _state.update { it.copy(completed = it.completed + item.id, feedback = Feedback.CORRECT) }
        if (first) event("ITEM_COMPLETED")
    }

    fun finish() {
        if (_state.value.finishing) return
        val id = _state.value.sessionId
        if (id == null) { _state.update { it.copy(finishedSessionId = "") }; return }
        _state.update { it.copy(finishing = true) }
        viewModelScope.launch {
            repo.completeSession(id) // idempotent; summary screen re-reads from the server
            _state.update { it.copy(finishing = false, finishedSessionId = id) }
        }
    }

    private fun viewed() = event("ITEM_VIEWED")

    private fun event(type: String) {
        val s = _state.value
        val sid = s.sessionId ?: return
        val item = s.current ?: return
        viewModelScope.launch { repo.sendEvent(sid, type, item.id, category) }
    }

    /** 3 choices including the answer, stable per item. */
    fun choicesFor(item: LearningItem): List<String> = numberChoices(item.glyph, _state.value.items.map { it.glyph })
}

fun numberChoices(answer: String, all: List<String>, count: Int = 3): List<String> {
    val others = all.distinct().filter { it != answer && it.isNotBlank() }
    val seed = answer.hashCode()
    val picked = others.sortedBy { (it.hashCode() xor seed) }.take(count - 1)
    return (picked + answer).sortedBy { it.toIntOrNull() ?: Int.MAX_VALUE }
}
