package id.temantumbuh.app.ui.learning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.temantumbuh.app.AppContainer
import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.data.demo.ProgressStatus
import id.temantumbuh.app.domain.model.Category
import id.temantumbuh.app.domain.model.LearningContent
import id.temantumbuh.app.ui.common.UiState
import id.temantumbuh.app.ui.common.toErrorState
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The four in-app learning categories, in display order. */
val LEARNING_CODES = listOf("NUMBER", "LETTER", "VOCABULARY", "OBJECT")

data class LearningHubUi(
    val categories: UiState<List<Category>> = UiState.Loading,
    /** Some data came from the Room cache because the network failed. */
    val offline: Boolean = false,
    val selected: String? = null,
    /** Contents per category code (cache-aside through Room). */
    val contents: Map<String, List<LearningContent>> = emptyMap(),
    val contentErrors: Set<String> = emptySet(),
    /** Demo mode: local status per category code and content key. Empty outside demo mode. */
    val statuses: Map<String, Map<String, ProgressStatus>> = emptyMap(),
    val childName: String? = null,
    /** Number of history entries (server + local); null when unknown. */
    val historyCount: Int? = null,
    val localMode: Boolean = false,
)

/** Orders server categories by the four learning codes; other codes are not part of the hub (pure). */
fun hubCategories(all: List<Category>): List<Category> =
    all.filter { it.code in LEARNING_CODES }.sortedBy { LEARNING_CODES.indexOf(it.code) }

class LearningHubViewModel(private val c: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(LearningHubUi(localMode = c.demo.enabled))
    val state: StateFlow<LearningHubUi> = _state
    private val local = c.localLearningProgress()

    init { load() }

    fun load() {
        _state.update { it.copy(categories = UiState.Loading) }
        viewModelScope.launch {
            c.learningRepository.categories().fold(
                onSuccess = { cached ->
                    val cats = hubCategories(cached.data)
                    _state.update { s ->
                        s.copy(
                            categories = UiState.Success(cats, cached.fromCache),
                            offline = cached.fromCache,
                            selected = s.selected?.takeIf { sel -> cats.any { it.code == sel } } ?: cats.firstOrNull()?.code,
                        )
                    }
                    loadDetails(cats.mapNotNull { it.code })
                },
                onFailure = { e -> _state.update { it.copy(categories = e.toErrorState(), offline = e is AppError.Offline) } },
            )
        }
    }

    /** Re-reads local progress (after returning from the learning detail). */
    fun refreshProgress() {
        val codes = (_state.value.categories as? UiState.Success)?.data?.mapNotNull { it.code } ?: return
        viewModelScope.launch {
            _state.update { it.copy(statuses = readStatuses(codes)) }
            loadHistoryCount()
        }
    }

    fun select(code: String) = _state.update { it.copy(selected = code) }

    fun retryContents() {
        val codes = _state.value.contentErrors.toList()
        if (codes.isNotEmpty()) viewModelScope.launch { loadContents(codes) }
    }

    private suspend fun loadDetails(codes: List<String>) {
        loadContents(codes)
        val child = c.demo.selectedChild()
        _state.update { it.copy(statuses = readStatuses(codes), childName = child?.profile?.nickname) }
        loadHistoryCount()
    }

    private suspend fun loadContents(codes: List<String>) {
        val results = coroutineScope {
            codes.map { code -> async { code to c.learningRepository.contents(code) } }.awaitAll()
        }
        _state.update { s ->
            var contents = s.contents
            var errors = s.contentErrors
            var offline = s.offline
            results.forEach { (code, r) ->
                r.onSuccess { cached ->
                    contents = contents + (code to cached.data)
                    errors = errors - code
                    offline = offline || cached.fromCache
                }.onFailure { errors = errors + code }
            }
            s.copy(contents = contents, contentErrors = errors, offline = offline)
        }
    }

    private suspend fun readStatuses(codes: List<String>): Map<String, Map<String, ProgressStatus>> =
        local?.let { l -> codes.associateWith { l.statuses(it) } }.orEmpty()

    private suspend fun loadHistoryCount() {
        val history = c.demo.learning.history()
        val count = if (history.serverOk || history.items.isNotEmpty()) history.items.size else null
        _state.update { it.copy(historyCount = count) }
    }
}

// ---------------------------------------------------------------- one category's learning list (TT-030)

data class LearningCategoryUi(
    /** Server category name (e.g. "Benda Sehari-hari"); null until loaded or when the category list failed. */
    val name: String? = null,
    val contents: UiState<List<LearningContent>> = UiState.Loading,
    /** Demo mode: local status per content key (selected child). Empty outside demo mode. */
    val statuses: Map<String, ProgressStatus> = emptyMap(),
    val childName: String? = null,
)

class LearningCategoryViewModel(private val c: AppContainer, private val code: String) : ViewModel() {
    private val _state = MutableStateFlow(LearningCategoryUi())
    val state: StateFlow<LearningCategoryUi> = _state
    private val local = c.localLearningProgress()

    init { load() }

    fun load() {
        _state.update { it.copy(contents = UiState.Loading) }
        viewModelScope.launch {
            val name = c.learningRepository.categories().getOrNull()?.data?.firstOrNull { it.code == code }?.name
            val child = c.demo.selectedChild()
            c.learningRepository.contents(code).fold(
                onSuccess = { cached ->
                    _state.update {
                        it.copy(name = name ?: it.name, contents = UiState.Success(cached.data, cached.fromCache), childName = child?.profile?.nickname)
                    }
                    refreshProgress()
                },
                onFailure = { e -> _state.update { it.copy(name = name ?: it.name, contents = e.toErrorState(), childName = child?.profile?.nickname) } },
            )
        }
    }

    /** Re-reads local progress (after returning from the learning detail). */
    fun refreshProgress() {
        val l = local ?: return
        viewModelScope.launch { _state.update { it.copy(statuses = l.statuses(code)) } }
    }
}
