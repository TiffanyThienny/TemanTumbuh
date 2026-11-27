package id.temantumbuh.app.domain.simulation

import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.data.api.SimulationApi
import id.temantumbuh.app.domain.model.Envelope
import id.temantumbuh.app.domain.model.SIMULATION_DISCLAIMER
import id.temantumbuh.app.domain.model.SimulationConfig
import id.temantumbuh.app.domain.model.SimulationLabel
import id.temantumbuh.app.domain.model.SimulationRequest
import id.temantumbuh.app.domain.model.SimulationResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SimulatedRecognizersTest {

    private class FakeSimulationApi(
        var mode: String = "SIMULATED",
        var error: Throwable? = null,
    ) : SimulationApi {
        val requests = mutableListOf<SimulationRequest>()
        override suspend fun config(): Envelope<SimulationConfig> = Envelope(SimulationConfig())
        override suspend fun gesture(body: SimulationRequest) = respond("GESTURE", body)
        override suspend fun detectObject(body: SimulationRequest) = respond("OBJECT", body)
        private fun respond(kind: String, body: SimulationRequest): Envelope<SimulationResult> {
            requests += body
            error?.let { throw it }
            return Envelope(SimulationResult(mode = mode, kind = kind, label = body.selectedLabel))
        }
    }

    private val config = SimulationConfig(
        gestureEnabled = true,
        objectEnabled = true,
        gestureLabels = listOf("1", "2", "3").map { SimulationLabel(it) },
        objectLabels = listOf("apple", "cat").map { SimulationLabel(it) },
    )

    @Test
    fun `valid gesture label returns simulated result`() = runTest {
        val api = FakeSimulationApi()
        val outcome = SimulatedGestureRecognizer(api).recognize(config, "2", "s1")
        outcome as RecognitionOutcome.Simulated
        assertEquals("SIMULATED", outcome.result.mode)
        assertEquals("2", outcome.result.label)
        assertEquals(SIMULATION_DISCLAIMER, outcome.result.disclaimer)
        assertEquals(1, api.requests.size)
    }

    @Test
    fun `valid object label returns simulated result`() = runTest {
        val outcome = SimulatedObjectRecognizer(FakeSimulationApi()).recognize(config, "cat", null)
        outcome as RecognitionOutcome.Simulated
        assertEquals("SIMULATED", outcome.result.mode)
        assertEquals("OBJECT", outcome.result.kind)
    }

    @Test
    fun `invalid label is rejected locally without calling server`() = runTest {
        val api = FakeSimulationApi()
        assertEquals(RecognitionOutcome.InvalidLabel("9"), SimulatedGestureRecognizer(api).recognize(config, "9", null))
        assertEquals(RecognitionOutcome.InvalidLabel("dog"), SimulatedObjectRecognizer(api).recognize(config, "dog", null))
        assertTrue(api.requests.isEmpty())
    }

    @Test
    fun `disabled config returns Disabled without calling server`() = runTest {
        val api = FakeSimulationApi()
        val off = config.copy(gestureEnabled = false, objectEnabled = false)
        assertEquals(RecognitionOutcome.Disabled, SimulatedGestureRecognizer(api).recognize(off, "2", null))
        assertEquals(RecognitionOutcome.Disabled, SimulatedObjectRecognizer(api).recognize(off, "cat", null))
        assertTrue(api.requests.isEmpty())
    }

    @Test
    fun `server SIMULATION_DISABLED maps to Disabled and 422 maps to InvalidLabel`() = runTest {
        val api = FakeSimulationApi(error = AppError.Api(409, "SIMULATION_DISABLED", "off"))
        assertEquals(RecognitionOutcome.Disabled, SimulatedGestureRecognizer(api).recognize(config, "1", null))
        api.error = AppError.Api(422, "VALIDATION_ERROR", "bad")
        assertEquals(RecognitionOutcome.InvalidLabel("1"), SimulatedGestureRecognizer(api).recognize(config, "1", null))
    }

    @Test
    fun `non simulated server result is never presented as success`() = runTest {
        val outcome = SimulatedGestureRecognizer(FakeSimulationApi(mode = "REAL")).recognize(config, "1", null)
        assertTrue(outcome is RecognitionOutcome.Failed)
    }

    @Test
    fun `gesture labels default to finger counts when config has none`() {
        val labels = SimulatedGestureRecognizer(FakeSimulationApi()).availableLabels(SimulationConfig(gestureEnabled = true))
        assertEquals(DEFAULT_FINGER_LABELS, labels)
    }
}
