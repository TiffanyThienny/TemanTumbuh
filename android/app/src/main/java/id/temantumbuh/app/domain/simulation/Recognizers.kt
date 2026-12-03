package id.temantumbuh.app.domain.simulation

import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.data.api.SimulationApi
import id.temantumbuh.app.data.api.apiCall
import id.temantumbuh.app.domain.model.SimulationConfig
import id.temantumbuh.app.domain.model.SimulationRequest
import id.temantumbuh.app.domain.model.SimulationResult
import id.temantumbuh.app.R
import id.temantumbuh.app.ui.common.UiText

/*
 * AI is simulation-only in this phase. No camera frames are analysed, stored, or uploaded.
 * The parent picks the label in Demo Mode; the backend returns a deterministic SIMULATED result.
 * A real on-device model can later implement the same interfaces.
 */

sealed interface RecognitionOutcome {
    data class Simulated(val result: SimulationResult) : RecognitionOutcome
    /** Admin disabled this simulation (`*_enabled=false` or 409 SIMULATION_DISABLED). */
    data object Disabled : RecognitionOutcome
    /** Label is not offered by the config (or server answered 422). */
    data class InvalidLabel(val label: String) : RecognitionOutcome
    data class Failed(val error: AppError) : RecognitionOutcome
}

interface GestureRecognizer {
    /** Finger-count labels the parent can choose in Demo Mode. */
    fun availableLabels(config: SimulationConfig): List<String>
    suspend fun recognize(config: SimulationConfig, selectedLabel: String, sessionId: String?): RecognitionOutcome
}

interface ObjectRecognizer {
    fun availableLabels(config: SimulationConfig): List<String>
    suspend fun recognize(config: SimulationConfig, selectedLabel: String, sessionId: String?): RecognitionOutcome
}

val DEFAULT_FINGER_LABELS = listOf("0", "1", "2", "3", "4", "5")

class SimulatedGestureRecognizer(private val api: SimulationApi) : GestureRecognizer {
    override fun availableLabels(config: SimulationConfig): List<String> =
        config.gestureLabels.map { it.label }.filter { it in DEFAULT_FINGER_LABELS }.ifEmpty { DEFAULT_FINGER_LABELS }

    override suspend fun recognize(config: SimulationConfig, selectedLabel: String, sessionId: String?): RecognitionOutcome {
        if (!config.gestureEnabled) return RecognitionOutcome.Disabled
        if (selectedLabel !in availableLabels(config)) return RecognitionOutcome.InvalidLabel(selectedLabel)
        return callServer(selectedLabel) { api.gesture(SimulationRequest(selectedLabel, sessionId)).data }
    }
}

class SimulatedObjectRecognizer(private val api: SimulationApi) : ObjectRecognizer {
    override fun availableLabels(config: SimulationConfig): List<String> = config.objectLabels.map { it.label }

    override suspend fun recognize(config: SimulationConfig, selectedLabel: String, sessionId: String?): RecognitionOutcome {
        if (!config.objectEnabled) return RecognitionOutcome.Disabled
        if (selectedLabel !in availableLabels(config)) return RecognitionOutcome.InvalidLabel(selectedLabel)
        return callServer(selectedLabel) { api.detectObject(SimulationRequest(selectedLabel, sessionId)).data }
    }
}

private suspend fun callServer(label: String, call: suspend () -> SimulationResult): RecognitionOutcome {
    val result = apiCall(call)
    result.onSuccess { r ->
        // Defensive: never present a non-simulated result as such in this phase.
        if (r.mode != "SIMULATED") return RecognitionOutcome.Failed(AppError.Api(200, "UNEXPECTED_MODE", "Mode hasil tidak dikenali", text = UiText.res(R.string.sim_error_unexpected_mode)))
        return RecognitionOutcome.Simulated(r)
    }
    val error = result.exceptionOrNull() as AppError
    return when {
        error is AppError.Api && error.code == "SIMULATION_DISABLED" -> RecognitionOutcome.Disabled
        error is AppError.Api && error.httpStatus == 422 -> RecognitionOutcome.InvalidLabel(label)
        else -> RecognitionOutcome.Failed(error)
    }
}
