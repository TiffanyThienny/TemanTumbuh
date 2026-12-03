package id.temantumbuh.app.ui.learning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.temantumbuh.app.data.prefs.PreferencesRepository
import id.temantumbuh.app.data.repository.LearningRepository
import id.temantumbuh.app.data.demo.ProgressStatus
import id.temantumbuh.app.domain.learning.LearningItem
import id.temantumbuh.app.domain.learning.LocalLearningProgress
import id.temantumbuh.app.domain.learning.LearningItemMapper
import id.temantumbuh.app.domain.model.LearningContent
import id.temantumbuh.app.ui.common.UiState
import id.temantumbuh.app.ui.common.toErrorState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

import id.temantumbuh.app.R
import id.temantumbuh.app.ui.common.UiText

fun categoryLabel(code: String): UiText = when (code) {
    "NUMBER" -> UiText.res(R.string.category_number)
    "LETTER" -> UiText.res(R.string.category_letter)
    "VOCABULARY" -> UiText.res(R.string.category_vocabulary)
    "OBJECT" -> UiText.res(R.string.category_object)
    else -> UiText.raw(code)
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
    /** Demo mode: progress is kept on the device (no server session, ADR 0017). */
    val localMode: Boolean = false,
    /** Demo mode: local status per content key (selected child). */
    val statuses: Map<String, ProgressStatus> = emptyMap(),
    /** Demo mode: items opened in this visit (for the local summary). */
    val viewed: Set<String> = emptySet(),
    /** Demo mode: set by [LearningViewModel.finish]; the screen opens the local summary. */
    val finishedLocal: LocalSessionResult? = null,
) {
    val items: List<LearningItem>
        get() = (contents as? UiState.Success)?.data?.map { LearningItemMapper.map(it, language) }.orEmpty()
    val current: LearningItem? get() = items.getOrNull(index)
}

/** Result of a local (demo) learning visit: items marked done and items opened. */
data class LocalSessionResult(val done: Int, val seen: Int)

/**
 * @param startKey content key to open first (from the Belajar path); the first item when null/unknown.
 * @param local non-null in demo mode: progress goes to the device and no session or event is POSTed.
 */
class LearningViewModel(
    private val category: String,
    private val repo: LearningRepository,
    private val prefs: PreferencesRepository,
    private val startKey: String? = null,
    private val local: LocalLearningProgress? = null,
    /** Demo mode off (TT-030): the child profile sent as `child_id` with the new session; null = none. */
    private val sessionChild: (suspend () -> String?)? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(LearningUi(localMode = local != null))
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
                    val start = startKey?.let { k -> cached.data.indexOfFirst { (it.key.ifBlank { it.id }) == k } }?.takeIf { it >= 0 } ?: 0
                    _state.update { it.copy(contents = UiState.Success(cached.data, cached.fromCache), index = start) }
                    if (local != null) {
                        val statuses = local.statuses(category)
                        val doneIds = _state.value.items.filter { statuses[it.key] == ProgressStatus.DONE }.map { it.id }
                        _state.update { it.copy(statuses = statuses, completed = it.completed + doneIds) }
                    } else if (_state.value.sessionId == null) startSession()
                    viewed()
                },
                onFailure = { e -> _state.update { it.copy(contents = e.toErrorState()) } },
            )
        }
    }

    private suspend fun startSession() {
        val childId = runCatching { sessionChild?.invoke() }.getOrNull()
        var result = repo.startSession(category, childId)
        // The server is the authority on the profile (ADR 0018): when it was deleted meanwhile, the
        // session is still recorded for the Parent account, without a child.
        val code = (result.exceptionOrNull() as? id.temantumbuh.app.data.api.AppError.Api)?.code
        if (childId != null && code in CHILD_SESSION_ERRORS) result = repo.startSession(category, null)
        result.fold(
            onSuccess = { s -> _state.update { it.copy(sessionId = s.id, trackingUnavailable = false) } },
            onFailure = { _state.update { it.copy(trackingUnavailable = true) } },
        )
    }

    fun toggleLanguage() = setLanguage(if (_state.value.language == "id") "en" else "id")

    /**
     * Switches the language of the content and TTS for this activity only (TT-030 A2): the stored language is the
     * app language (Akun / Register), so this in-activity switch is not persisted and the next activity starts in
     * the app language again.
     */
    fun setLanguage(next: String) {
        if (next == _state.value.language) return
        _state.update { it.copy(language = next) }
    }

    fun go(delta: Int) {
        val size = _state.value.items.size
        if (size == 0) return
        val next = (_state.value.index + delta).coerceIn(0, size - 1)
        if (next == _state.value.index) return
        _state.update { it.copy(index = next, feedback = Feedback.NONE) }
        viewed()
    }

    fun audioPlayed() { if (local == null) event("AUDIO_PLAYED") }

    /** Answer for the number quiz; non-shaming feedback. */
    fun answer(choice: String) {
        val item = _state.value.current ?: return
        if (choice == item.glyph) markCompleted() else _state.update { it.copy(feedback = Feedback.TRY_AGAIN) }
    }

    fun markCompleted() {
        val item = _state.value.current ?: return
        val first = item.id !in _state.value.completed
        _state.update { it.copy(completed = it.completed + item.id, feedback = Feedback.CORRECT) }
        if (local != null) {
            _state.update { it.copy(statuses = it.statuses + (item.key to ProgressStatus.DONE)) }
            viewModelScope.launch { local.mark(category, item.key, ProgressStatus.DONE) }
        } else if (first) event("ITEM_COMPLETED")
    }

    fun finish() {
        if (_state.value.finishing) return
        if (local != null) {
            val s = _state.value
            val done = s.items.count { it.id in s.completed && it.key in s.viewed }
            _state.update { it.copy(finishedLocal = LocalSessionResult(done = done, seen = s.viewed.size)) }
            return
        }
        val id = _state.value.sessionId
        if (id == null) { _state.update { it.copy(finishedSessionId = "") }; return }
        _state.update { it.copy(finishing = true) }
        viewModelScope.launch {
            val result = repo.completeSession(id) // idempotent; summary screen re-reads from the server
            // A deleted session (404, B1) has no summary: leave the activity quietly instead.
            val target = if (isSessionGone(result.exceptionOrNull())) "" else id
            _state.update { it.copy(finishing = false, finishedSessionId = target) }
        }
    }

    private fun viewed() {
        if (local == null) { event("ITEM_VIEWED"); return }
        val item = _state.value.current ?: return
        _state.update { s ->
            val status = if (s.statuses[item.key] == ProgressStatus.DONE) ProgressStatus.DONE else ProgressStatus.IN_PROGRESS
            s.copy(viewed = s.viewed + item.key, statuses = s.statuses + (item.key to status))
        }
        viewModelScope.launch { local.mark(category, item.key, ProgressStatus.IN_PROGRESS) }
    }

    private fun event(type: String) {
        val s = _state.value
        val sid = s.sessionId ?: return
        val item = s.current ?: return
        viewModelScope.launch {
            val failure = repo.sendEvent(sid, type, item.id, category).exceptionOrNull()
            // B1: a 404 means the session is gone (deleted together with its child profile). Treat it as "session
            // ended" and quietly start a new one; learning goes on and no error is shown.
            if (isSessionGone(failure) && _state.value.sessionId == sid) {
                _state.update { it.copy(sessionId = null) }
                startSession()
            }
        }
    }

    /** 3 choices including the answer, stable per item. */
    fun choicesFor(item: LearningItem): List<String> = numberChoices(item.glyph, _state.value.items.map { it.glyph })
}

/** True when the server no longer has the session (404, e.g. deleted together with its child profile, ADR 0018). */
internal fun isSessionGone(e: Throwable?): Boolean = (e as? id.temantumbuh.app.data.api.AppError.Api)?.httpStatus == 404

/** Session errors after which the session is started again without `child_id`. */
private val CHILD_SESSION_ERRORS = setOf(
    id.temantumbuh.app.data.demo.ChildErrorCodes.NOT_FOUND,
)

fun numberChoices(answer: String, all: List<String>, count: Int = 3): List<String> {
    val others = all.distinct().filter { it != answer && it.isNotBlank() }
    val seed = answer.hashCode()
    val picked = others.sortedBy { (it.hashCode() xor seed) }.take(count - 1)
    return (picked + answer).sortedBy { it.toIntOrNull() ?: Int.MAX_VALUE }
}
