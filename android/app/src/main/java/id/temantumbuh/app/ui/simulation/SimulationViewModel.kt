package id.temantumbuh.app.ui.simulation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.temantumbuh.app.data.api.SimulationApi
import id.temantumbuh.app.data.api.apiCall
import id.temantumbuh.app.data.repository.LearningRepository
import id.temantumbuh.app.domain.model.SimulationConfig
import id.temantumbuh.app.domain.simulation.GestureRecognizer
import id.temantumbuh.app.domain.simulation.ObjectRecognizer
import id.temantumbuh.app.domain.simulation.RecognitionOutcome
import id.temantumbuh.app.ui.common.UiState
import id.temantumbuh.app.ui.common.toErrorState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SimulationKind { GESTURE, OBJECT }

data class SimulationUi(
    val config: UiState<SimulationConfig> = UiState.Loading,
    val labels: List<String> = emptyList(),
    val enabled: Boolean = false,
    val selected: String? = null,
    val running: Boolean = false,
    val outcome: RecognitionOutcome? = null,
    /** "Selesai" was tapped: the session is being completed and the screen is about to leave. */
    val finishing: Boolean = false,
)

/** Wraps either recognizer behind one API so the screens share logic. */
class SimulationViewModel(
    private val kind: SimulationKind,
    private val api: SimulationApi,
    private val gesture: GestureRecognizer,
    private val objects: ObjectRecognizer,
    private val learning: LearningRepository?,
) : ViewModel() {
    private val _state = MutableStateFlow(SimulationUi())
    val state: StateFlow<SimulationUi> = _state
    private var sessionId: String? = null

    init { load() }

    fun load() {
        _state.update { it.copy(config = UiState.Loading) }
        viewModelScope.launch {
            apiCall { api.config().data }.fold(
                onSuccess = { cfg ->
                    val labels = if (kind == SimulationKind.GESTURE) gesture.availableLabels(cfg) else objects.availableLabels(cfg)
                    val enabled = if (kind == SimulationKind.GESTURE) cfg.gestureEnabled else cfg.objectEnabled
                    _state.update { it.copy(config = UiState.Success(cfg), labels = labels, enabled = enabled) }
                    if (enabled && sessionId == null && learning != null) {
                        val code = if (kind == SimulationKind.GESTURE) "NUMBER" else "OBJECT"
                        sessionId = learning.startSession(code).getOrNull()?.id
                    }
                },
                onFailure = { e -> _state.update { it.copy(config = e.toErrorState()) } },
            )
        }
    }

    fun select(label: String) = _state.update { it.copy(selected = label, outcome = null) }

    fun run() {
        val s = _state.value
        val cfg = (s.config as? UiState.Success)?.data ?: return
        val label = s.selected ?: return
        if (s.running) return
        _state.update { it.copy(running = true) }
        viewModelScope.launch {
            val outcome = if (kind == SimulationKind.GESTURE) gesture.recognize(cfg, label, sessionId)
            else objects.recognize(cfg, label, sessionId)
            _state.update { it.copy(running = false, outcome = outcome, enabled = if (outcome is RecognitionOutcome.Disabled) false else it.enabled) }
        }
    }

    fun reset() = _state.update { it.copy(outcome = null, selected = null) }

    /** One-shot: a double tap on "Selesai" used to complete twice and open the summary twice. */
    fun finish(onDone: (String?) -> Unit) {
        if (_state.value.finishing) return
        _state.update { it.copy(finishing = true) }
        val id = sessionId
        viewModelScope.launch {
            if (id != null) learning?.completeSession(id)
            onDone(id)
        }
    }
}
