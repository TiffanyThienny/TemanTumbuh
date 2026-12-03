package id.temantumbuh.app.ui

import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.inId
import id.temantumbuh.app.data.api.SimulationApi
import id.temantumbuh.app.domain.model.Booking
import id.temantumbuh.app.domain.model.Envelope
import id.temantumbuh.app.domain.model.NotificationPreference
import id.temantumbuh.app.domain.model.SimulationConfig
import id.temantumbuh.app.domain.model.SimulationRequest
import id.temantumbuh.app.domain.model.SimulationResult
import id.temantumbuh.app.domain.simulation.GestureRecognizer
import id.temantumbuh.app.domain.simulation.ObjectRecognizer
import id.temantumbuh.app.domain.simulation.RecognitionOutcome
import id.temantumbuh.app.ui.account.NotificationPrefsSource
import id.temantumbuh.app.ui.account.NotificationPrefsViewModel
import id.temantumbuh.app.ui.common.UiState
import id.temantumbuh.app.ui.consultation.BookingDetailSource
import id.temantumbuh.app.ui.consultation.BookingDetailViewModel
import id.temantumbuh.app.ui.home.continueLearningTitle
import id.temantumbuh.app.ui.home.homeSubscriptionText
import id.temantumbuh.app.ui.learning.GLYPH_BASE_SIZE
import id.temantumbuh.app.ui.learning.GLYPH_CHAR_WIDTH_EM
import id.temantumbuh.app.ui.learning.learningGlyphSizeDp
import id.temantumbuh.app.ui.simulation.SimulationKind
import id.temantumbuh.app.ui.simulation.SimulationViewModel
import id.temantumbuh.app.ui.simulation.cameraBoxMaxWidthDp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** TT-021: presentation and interaction fixes from the UI/UX QA pass. */
@OptIn(ExperimentalCoroutinesApi::class)
class PolishTT021Test {

    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    // ------------------------------------------------------------ TA-04 learning glyph

    @Test
    fun `glyph keeps its 120 size at default font scale on a 320dp phone`() {
        // 320dp - 2 x 20dp screen padding - 2 x 24dp card padding = 232dp
        assertEquals(GLYPH_BASE_SIZE, learningGlyphSizeDp(232f, "10", 1f), 0.001f)
        assertEquals(GLYPH_BASE_SIZE, learningGlyphSizeDp(232f, "Aa", 1f), 0.001f)
        assertEquals(GLYPH_BASE_SIZE, learningGlyphSizeDp(232f, "7", 1f), 0.001f)
    }

    @Test
    fun `glyph follows font scale only up to 1_3`() {
        assertEquals(GLYPH_BASE_SIZE * 1.3f, learningGlyphSizeDp(1000f, "7", 2f), 0.001f)
        assertEquals(GLYPH_BASE_SIZE * 1.15f, learningGlyphSizeDp(1000f, "7", 1.15f), 0.001f)
    }

    @Test
    fun `glyph shrinks to fit one line at font scale 2 on narrow phones`() {
        for (width in listOf(232f, 272f)) {
            for (glyph in listOf("10", "Aa", "Mm", "20")) {
                val size = learningGlyphSizeDp(width, glyph, 2f)
                assertTrue("$glyph at $width", size * glyph.length * GLYPH_CHAR_WIDTH_EM <= width + 0.01f)
                assertTrue(size > 0f)
            }
        }
    }

    // ------------------------------------------------------------ TA-08 camera box

    @Test
    fun `camera box width is capped by the screen height`() {
        assertEquals(320f, cameraBoxMaxWidthDp(640), 0.001f)   // portrait phone: unchanged at 320dp wide
        assertEquals(200f, cameraBoxMaxWidthDp(360), 0.001f)   // landscape phone: floor
        assertEquals(480f, cameraBoxMaxWidthDp(1280), 0.001f)  // tablet: ceiling
        // Height of the 3:4 box stays within 2/3 of the screen whenever the floor does not apply.
        assertTrue(cameraBoxMaxWidthDp(800) * 4f / 3f <= 800 * 2f / 3f + 0.01f)
    }

    // ------------------------------------------------------------ TA-06 home honesty

    @Test
    fun `home cards do not claim no subscription or first session when the request failed`() {
        assertEquals("Ayo mulai belajar pertama bersama si kecil", continueLearningTitle(false, false).inId)
        assertEquals("Lanjutkan belajar", continueLearningTitle(true, true).inId)
        assertFalse(continueLearningTitle(false, true).inId.contains("pertama"))
        assertTrue(homeSubscriptionText(false).inId.startsWith("Belum berlangganan"))
        assertFalse(homeSubscriptionText(true).inId.contains("Belum berlangganan"))
    }

    // ------------------------------------------------------------ TA-10 notification preferences race

    private class FakePrefs : NotificationPrefsSource {
        val initial = listOf(NotificationPreference("PAYMENT", true, false), NotificationPreference("MATERIAL", true, false))
        val updates = mutableListOf<List<NotificationPreference>>()
        var pending: CompletableDeferred<Result<List<NotificationPreference>>>? = null
        override suspend fun preferences() = Result.success(initial)
        override suspend fun update(items: List<NotificationPreference>): Result<List<NotificationPreference>> {
            updates += items
            return pending?.await() ?: Result.success(items)
        }
    }

    private fun NotificationPrefsViewModel.data() = (state.value as UiState.Success).data

    @Test
    fun `second toggle while a save is in flight is ignored`() = runTest(dispatcher) {
        val src = FakePrefs()
        val vm = NotificationPrefsViewModel(src)
        advanceUntilIdle()
        src.pending = CompletableDeferred()
        vm.toggle("PAYMENT", false)
        runCurrent()
        assertTrue(vm.saving.value)
        vm.toggle("MATERIAL", false)
        runCurrent()
        assertEquals(1, src.updates.size)
        assertTrue(vm.data().first { it.category == "MATERIAL" }.pushEnabled)
        src.pending!!.complete(Result.success(src.updates.single()))
        advanceUntilIdle()
        assertFalse(vm.saving.value)
        assertFalse(vm.data().first { it.category == "PAYMENT" }.pushEnabled)
    }

    @Test
    fun `failed save rolls back to the state before the toggle and allows the next toggle`() = runTest(dispatcher) {
        val src = FakePrefs()
        val vm = NotificationPrefsViewModel(src)
        advanceUntilIdle()
        src.pending = CompletableDeferred()
        vm.toggle("PAYMENT", false)
        runCurrent()
        src.pending!!.complete(Result.failure(AppError.Offline()))
        advanceUntilIdle()
        assertEquals(src.initial, vm.data())
        assertNotEquals(null, vm.message.value)
        assertFalse(vm.saving.value)
        src.pending = null
        vm.toggle("MATERIAL", false)
        advanceUntilIdle()
        assertEquals(2, src.updates.size)
        assertFalse(vm.data().first { it.category == "MATERIAL" }.pushEnabled)
        assertNull(vm.message.value)
    }

    // ------------------------------------------------------------ TA-11 stale error inside consultation dialogs

    private class FakeBooking : BookingDetailSource {
        var cancelResult: Result<Unit> = Result.failure(AppError.Api(422, "VALIDATION_ERROR", "Alasan tidak valid"))
        var cancelGate: CompletableDeferred<Unit>? = null
        override suspend fun booking(id: String) = Result.success(
            Booking(id = id, startAt = "2030-01-01T03:00:00Z", endAt = "2030-01-01T04:00:00Z", status = "CONFIRMED"),
        )
        override suspend fun cancel(id: String, reason: String): Result<*> { cancelGate?.await(); return cancelResult }
        override suspend fun reschedule(id: String, startAt: String): Result<*> = Result.failure<Unit>(AppError.Offline())
        override suspend fun review(id: String, rating: Int, comment: String): Result<*> = Result.success(Unit)
    }

    @Test
    fun `opening a dialog clears the error of an earlier action`() = runTest(dispatcher) {
        val vm = BookingDetailViewModel(FakeBooking(), "b1")
        advanceUntilIdle()
        vm.reschedule("2030-01-02T03:00:00Z")
        advanceUntilIdle()
        assertTrue(vm.message.value!!.error)
        vm.clearMessage() // the screen calls this when the cancel dialog opens
        assertNull(vm.message.value)
    }

    @Test
    fun `clearMessage does not hide the running action's result`() = runTest(dispatcher) {
        val src = FakeBooking().apply { cancelGate = CompletableDeferred() }
        val vm = BookingDetailViewModel(src, "b1")
        advanceUntilIdle()
        vm.cancel("alasan")
        runCurrent()
        assertTrue(vm.busy.value)
        vm.clearMessage()
        src.cancelGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals("Alasan tidak valid", vm.message.value!!.text.inId)
    }

    // ------------------------------------------------------------ TA-09 simulation "Selesai" double tap

    private class FakeSimApi : SimulationApi {
        override suspend fun config() = Envelope(SimulationConfig(objectEnabled = true))
        override suspend fun gesture(body: SimulationRequest): Envelope<SimulationResult> = error("unused")
        override suspend fun detectObject(body: SimulationRequest): Envelope<SimulationResult> = error("unused")
    }

    private object NoGesture : GestureRecognizer {
        override fun availableLabels(config: SimulationConfig) = emptyList<String>()
        override suspend fun recognize(config: SimulationConfig, selectedLabel: String, sessionId: String?) = RecognitionOutcome.Disabled
    }

    private object NoObject : ObjectRecognizer {
        override fun availableLabels(config: SimulationConfig) = listOf("apple")
        override suspend fun recognize(config: SimulationConfig, selectedLabel: String, sessionId: String?) = RecognitionOutcome.Disabled
    }

    @Test
    fun `simulation finish runs once on a double tap`() = runTest(dispatcher) {
        val vm = SimulationViewModel(SimulationKind.OBJECT, FakeSimApi(), NoGesture, NoObject, null)
        advanceUntilIdle()
        var done = 0
        vm.finish { done++ }
        vm.finish { done++ }
        advanceUntilIdle()
        assertEquals(1, done)
        assertTrue(vm.state.value.finishing)
    }
}
