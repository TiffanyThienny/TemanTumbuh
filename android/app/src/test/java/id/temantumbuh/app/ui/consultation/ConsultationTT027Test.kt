package id.temantumbuh.app.ui.consultation

import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.inId
import id.temantumbuh.app.data.demo.ChildProfile
import id.temantumbuh.app.data.demo.ChildProfileView
import id.temantumbuh.app.data.demo.DateSort
import id.temantumbuh.app.data.demo.Hybrid
import id.temantumbuh.app.data.demo.MergedBooking
import id.temantumbuh.app.domain.model.Booking
import id.temantumbuh.app.domain.model.PartyRef
import id.temantumbuh.app.domain.model.Review
import id.temantumbuh.app.domain.model.Service
import id.temantumbuh.app.domain.model.Slot
import id.temantumbuh.app.domain.model.TeacherDetail
import id.temantumbuh.app.domain.model.TeacherProfile
import id.temantumbuh.app.domain.navigation.Routes
import id.temantumbuh.app.ui.common.UiState
import id.temantumbuh.app.ui.components.DatePreset
import id.temantumbuh.app.ui.components.DateRangeSelection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/** TT-027 S4: Konsultasi logic (discovery, slots, demo vs server booking, schedule tabs, filters, calendar). */
@OptIn(ExperimentalCoroutinesApi::class)
class ConsultationTT027Test {
    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    /** Sunday 29 Nov 2026, 10:00 WIB. */
    private val now = Instant.parse("2026-11-29T03:00:00Z").toEpochMilli()
    private val clock = ConsultationClock { now }
    private val today = LocalDate.of(2026, 11, 29)

    private val svc = Service(id = "s1", teacherId = "t1", title = "Konsultasi Calistung Awal", durationMinutes = 30, price = 75_000)
    private val svcExpensive = Service(id = "s2", teacherId = "t1", title = "Pendampingan", durationMinutes = 60, price = 120_000)

    private fun booking(
        id: String,
        start: String,
        end: String,
        status: String = "CONFIRMED",
        teacherId: String = "t1",
        teacherName: String = "Bu Ani",
        title: String = svc.title,
    ) = Booking(
        id = id,
        service = svc.copy(teacherId = teacherId, title = title),
        teacher = PartyRef(teacherId, teacherName),
        startAt = start,
        endAt = end,
        status = status,
    )

    private fun merged(b: Booking, sim: Boolean = false, child: String? = null) =
        MergedBooking(b, if (sim) null else b, isSimulated = sim, childProfileId = child)

    private fun teacher(id: String, name: String, expertise: List<String> = emptyList(), rating: Double = 0.0, count: Int = 0) =
        TeacherProfile(userId = id, name = name, expertise = expertise, ratingAvg = rating, ratingCount = count)

    private class FakePort(override val demoEnabled: Boolean) : ConsultationPort {
        override val changes = MutableStateFlow(0L)
        var teacherList: List<TeacherProfile> = emptyList()
        var details: Map<String, TeacherDetail> = emptyMap()
        var slotList: List<Slot> = emptyList()
        var upcoming: List<MergedBooking> = emptyList()
        var past: List<MergedBooking> = emptyList()
        var byId: Map<String, MergedBooking> = emptyMap()
        var childList: List<ChildProfileView> = emptyList()
        var simulateFailure: Throwable? = null
        var createFailure: Throwable? = null
        val calls = mutableListOf<String>()

        override suspend fun teachers(q: String?) = Result.success(teacherList).also { calls += "teachers:$q" }
        override suspend fun teacher(id: String) = details[id]?.let { Result.success(it) } ?: Result.failure(AppError.Api(404, "NOT_FOUND", "x"))
        override suspend fun teacherReviews(id: String) = Result.success(emptyList<Review>())
        override suspend fun slots(teacherId: String, serviceId: String, from: LocalDate, days: Int) =
            Result.success(slotList).also { calls += "slots:$teacherId:$serviceId:$from:$days" }
        override suspend fun bookings(scope: String) = Hybrid(if (scope == "past") past else upcoming)
        override suspend fun booking(id: String) = byId[id]?.let { Result.success(it) } ?: Result.failure(AppError.Api(404, "NOT_FOUND", "x"))
        override suspend fun children() = childList
        override suspend fun selectedChildId() = childList.firstOrNull()?.profile?.id
        override suspend fun createBooking(serviceId: String, startAt: String, note: String?): Result<Booking> {
            calls += "createBooking:$serviceId:$startAt"
            createFailure?.let { return Result.failure(it) }
            return Result.success(Booking(id = "srv-1", startAt = startAt, endAt = startAt, status = "PENDING_PAYMENT"))
        }
        override suspend fun cancel(id: String, reason: String): Result<Booking> {
            calls += "cancel:$id"; return Result.success(byId[id]?.booking ?: Booking(id = id, startAt = "", endAt = "", status = "CANCELLED"))
        }
        override suspend fun reschedule(id: String, startAt: String): Result<Booking> {
            calls += "reschedule:$id:$startAt"; return Result.success(Booking(id = id, startAt = startAt, endAt = startAt, status = "CONFIRMED"))
        }
        override suspend fun simulateBooking(teacher: PartyRef, service: Service, startAt: Instant, note: String?, childProfileId: String?): Result<MergedBooking> {
            calls += "simulateBooking:${teacher.id}:${service.id}:$startAt:$childProfileId"
            simulateFailure?.let { return Result.failure(it) }
            val b = Booking(id = "SIM-BK-1", service = service, teacher = teacher, startAt = startAt.toString(), endAt = startAt.plusSeconds(1800).toString(), status = "WAITING_CONFIRMATION", topicNote = note, orderId = "SIM-20261129-0001")
            return Result.success(MergedBooking(b, null, isSimulated = true, childProfileId = childProfileId))
        }
        override suspend fun simulateCancel(booking: MergedBooking, reason: String): Result<MergedBooking> {
            calls += "simulateCancel:${booking.booking.id}"; return Result.success(booking.copy(booking = booking.booking.copy(status = "CANCELLED")))
        }
        override suspend fun simulateReschedule(booking: MergedBooking, newStart: Instant): Result<MergedBooking> {
            calls += "simulateReschedule:${booking.booking.id}:$newStart"
            return Result.success(booking.copy(booking = booking.booking.copy(startAt = newStart.toString()), rescheduledFrom = booking.booking.startAt))
        }
    }

    private fun portWithTeacher(demo: Boolean) = FakePort(demo).apply {
        details = mapOf("t1" to TeacherDetail(profile = teacher("t1", "Bu Ani (Demo)"), services = listOf(svcExpensive, svc)))
        // Tue 1 Dec 10:00 and 10:30 WIB, Wed 2 Dec 09:00 WIB.
        slotList = listOf(
            Slot("2026-12-01T03:00:00Z", "2026-12-01T03:30:00Z"),
            Slot("2026-12-01T03:30:00Z", "2026-12-01T04:00:00Z"),
            Slot("2026-12-02T02:00:00Z", "2026-12-02T02:30:00Z"),
        )
    }

    // ------------------------------------------------------------ pure helpers

    @Test
    fun `teacher initial skips honorifics`() {
        assertEquals("A", teacherInitial("Bu Ani (Demo)"))
        assertEquals("B", teacherInitial("Pak Bayu"))
        assertEquals("C", teacherInitial("citra"))
        assertEquals("?", teacherInitial("  "))
    }

    @Test
    fun `cheapest bookable service and price text`() {
        val suspended = svc.copy(id = "s0", price = 10, isSuspended = true)
        assertEquals("s1", cheapestService(listOf(svcExpensive, svc, suspended))?.id)
        assertEquals("Rp 75.000 / 30 mnt", priceFromText(svc).inId)
        assertNull(cheapestService(emptyList()))
    }

    @Test
    fun `expertise chips by frequency then name, case-insensitive`() {
        val list = listOf(
            teacher("a", "A", listOf("Calistung", "Rutinitas")),
            teacher("b", "B", listOf("calistung", "Bahasa Inggris")),
            teacher("c", "C", listOf("Motorik")),
        )
        assertEquals(listOf("Calistung", "Bahasa Inggris", "Motorik", "Rutinitas"), expertiseOptions(list))
        assertTrue(matchesExpertise(list[1], "Calistung"))
        assertFalse(matchesExpertise(list[2], "Calistung"))
    }

    @Test
    fun `teacher sort - price low puts unknown prices last`() {
        val list = listOf(teacher("a", "Zed", rating = 4.0, count = 1), teacher("b", "Ani", rating = 5.0, count = 1), teacher("c", "Mia"))
        val prices = mapOf("a" to 90_000L, "b" to 60_000L)
        assertEquals(listOf("b", "a", "c"), sortTeachers(list, TeacherSort.PRICE_LOW) { prices[it] }.map { it.userId })
        assertEquals(listOf("b", "a", "c"), sortTeachers(list, TeacherSort.RATING) { null }.map { it.userId })
        assertEquals(listOf("b", "c", "a"), sortTeachers(list, TeacherSort.NAME) { null }.map { it.userId })
        assertEquals(list, sortTeachers(list, TeacherSort.RELEVANCE) { null })
    }

    @Test
    fun `slot days mark own bookings and drop past slots`() {
        val days = weekDays(today)
        val free = listOf(
            Slot("2026-11-29T02:00:00Z", "2026-11-29T02:30:00Z"), // 09:00 today, already past
            Slot("2026-12-01T03:00:00Z", "2026-12-01T03:30:00Z"), // overlaps own booking with another teacher
            Slot("2026-12-01T03:30:00Z", "2026-12-01T04:00:00Z"),
        )
        val own = listOf(
            booking("o1", "2026-12-01T03:00:00Z", "2026-12-01T03:30:00Z", teacherId = "t2"),
            booking("o2", "2026-12-02T03:00:00Z", "2026-12-02T03:30:00Z", status = "WAITING_CONFIRMATION"), // same teacher, not free
            booking("o3", "2026-12-03T03:00:00Z", "2026-12-03T03:30:00Z", status = "CANCELLED"),
        )
        val result = buildSlotDays(days, free, own, "t1", now)
        assertEquals(7, result.size)
        assertFalse(result[0].selectable) // today: only a past slot
        val tue = result[2]
        assertEquals(LocalDate.of(2026, 12, 1), tue.date)
        assertEquals(listOf(true, false), tue.options.map { it.mine })
        assertTrue(tue.selectable)
        val wed = result[3]
        assertEquals(1, wed.options.size)
        assertTrue(wed.options.single().mine)
        assertFalse(wed.selectable)
        assertEquals("Jadwal Anda", slotDayNote(wed).inId)
        assertEquals("Tidak ada", slotDayNote(result[4]).inId)
        assertTrue(result[4].options.isEmpty()) // cancelled booking is not listed
    }

    @Test
    fun `schedule tab by status and end time`() {
        assertEquals(ScheduleTab.UPCOMING, scheduleTab(booking("a", "2026-12-01T03:00:00Z", "2026-12-01T03:30:00Z"), now))
        assertEquals(ScheduleTab.DONE, scheduleTab(booking("b", "2026-11-20T03:00:00Z", "2026-11-20T03:30:00Z"), now))
        assertEquals(ScheduleTab.DONE, scheduleTab(booking("c", "2026-12-01T03:00:00Z", "2026-12-01T03:30:00Z", status = "COMPLETED"), now))
        assertEquals(ScheduleTab.CANCELLED, scheduleTab(booking("d", "2026-12-01T03:00:00Z", "2026-12-01T03:30:00Z", status = "REJECTED"), now))
        assertEquals(ScheduleTab.CANCELLED, scheduleTab(booking("e", "2026-12-01T03:00:00Z", "2026-12-01T03:30:00Z", status = "CANCELLED"), now))
    }

    @Test
    fun `month grid starts on Monday and fills whole weeks`() {
        val cells = monthCells(YearMonth.of(2026, 12)) // 1 Dec 2026 is a Tuesday
        assertNull(cells[0])
        assertEquals(LocalDate.of(2026, 12, 1), cells[1])
        assertEquals(0, cells.size % 7)
        assertEquals(31, cells.count { it != null })
    }

    @Test
    fun `calendar day label for TalkBack`() {
        assertEquals("2 Desember, 1 konsultasi", calendarDayA11y(LocalDate.of(2026, 12, 2), 1, today).inId)
        assertEquals("29 November, hari ini", calendarDayA11y(today, 0, today).inId)
    }

    @Test
    fun `day markers and status text`() {
        assertEquals(DayMarker.CONFIRMED, dayMarker("COMPLETED"))
        assertEquals(DayMarker.WAITING, dayMarker("WAITING_CONFIRMATION"))
        assertEquals(DayMarker.INACTIVE, dayMarker("REJECTED"))
        assertEquals("Menunggu guru", bookingStatusText("WAITING_CONFIRMATION").inId)
        assertEquals("Ditolak guru", bookingStatusText("REJECTED").inId)
    }

    @Test
    fun `booking range presets look ahead on the upcoming tab`() {
        val seven = bookingRange(DateRangeSelection(DatePreset.LAST_7), ScheduleTab.UPCOMING, today)
        assertEquals(today, seven.from); assertEquals(today.plusDays(6), seven.to)
        val past = bookingRange(DateRangeSelection(DatePreset.LAST_7), ScheduleTab.DONE, today)
        assertEquals(today.minusDays(6), past.from); assertEquals(today, past.to)
        assertTrue(bookingRange(DateRangeSelection(), ScheduleTab.UPCOMING, today).isOpen)
    }

    @Test
    fun `visible schedule applies tab, filters and default sort`() {
        val a = merged(booking("a", "2026-12-06T03:00:00Z", "2026-12-06T03:30:00Z", teacherName = "Pak Bayu")) // outside "7 hari"
        val b = merged(booking("SIM-BK-1", "2026-12-01T03:00:00Z", "2026-12-01T03:30:00Z", status = "WAITING_CONFIRMATION"), sim = true, child = "c1")
        val c = merged(booking("c", "2026-11-17T02:30:00Z", "2026-11-17T03:00:00Z", status = "COMPLETED"))
        val items = listOf(a, b, c)
        assertEquals(listOf("SIM-BK-1", "a"), visibleSchedule(items, ScheduleTab.UPCOMING, ScheduleFilters(), today, now).map { it.booking.id })
        assertEquals(listOf("a", "SIM-BK-1"), visibleSchedule(items, ScheduleTab.UPCOMING, ScheduleFilters(sort = DateSort.NEWEST_FIRST), today, now).map { it.booking.id })
        assertEquals(listOf("a"), visibleSchedule(items, ScheduleTab.UPCOMING, ScheduleFilters(query = "bayu"), today, now).map { it.booking.id })
        assertEquals(listOf("SIM-BK-1"), visibleSchedule(items, ScheduleTab.UPCOMING, ScheduleFilters(simulatedOnly = true), today, now).map { it.booking.id })
        assertEquals(listOf("SIM-BK-1"), visibleSchedule(items, ScheduleTab.UPCOMING, ScheduleFilters(childProfileId = "c1"), today, now).map { it.booking.id })
        assertEquals(listOf("SIM-BK-1"), visibleSchedule(items, ScheduleTab.UPCOMING, ScheduleFilters(range = DateRangeSelection(DatePreset.LAST_7)), today, now).map { it.booking.id })
        assertEquals(listOf("c"), visibleSchedule(items, ScheduleTab.DONE, ScheduleFilters(), today, now).map { it.booking.id })
        assertEquals(mapOf(ScheduleTab.UPCOMING to 2, ScheduleTab.DONE to 1, ScheduleTab.CANCELLED to 0), scheduleCounts(items, now))
    }

    @Test
    fun `change actions follow the 24 hour rule`() {
        val soon = booking("a", "2026-11-29T20:00:00Z", "2026-11-29T20:30:00Z") // 17 h ahead
        val later = booking("b", "2026-12-01T03:00:00Z", "2026-12-01T03:30:00Z")
        assertFalse(canRescheduleBooking(soon, now)); assertFalse(canCancelBooking(soon, now))
        assertTrue(canRescheduleBooking(later, now)); assertTrue(canCancelBooking(later, now))
        val pending = booking("c", "2026-11-29T20:00:00Z", "2026-11-29T20:30:00Z", status = "PENDING_PAYMENT")
        assertTrue(canCancelBooking(pending, now)); assertFalse(canRescheduleBooking(pending, now))
    }

    @Test
    fun `notes are honest about simulated records`() {
        val sim = merged(booking("SIM-BK-1", "2026-12-01T03:00:00Z", "2026-12-01T03:30:00Z", status = "WAITING_CONFIRMATION"), sim = true)
        assertEquals(SIM_BOOKING_NOTE.inId, bookingNote(sim)?.inId)
        val overlay = merged(booking("x", "2026-12-01T03:00:00Z", "2026-12-01T03:30:00Z")).copy(hasSimulatedChange = true)
        assertEquals(SIM_CHANGE_NOTE.inId, bookingNote(overlay)?.inId)
        assertTrue(sim.showSimulationLabel && overlay.showSimulationLabel)
    }

    @Test
    fun `reschedule route is additive`() {
        assertEquals("bookings/SIM-BK-1/reschedule", Routes.reschedule("SIM-BK-1"))
        assertEquals("bookings/{id}/reschedule", Routes.RESCHEDULE)
    }

    // ------------------------------------------------------------ discovery

    @Test
    fun `discovery loads price from and nearest slot, counts upcoming, filters expertise locally`() = runTest(dispatcher) {
        val port = portWithTeacher(demo = true).apply {
            teacherList = listOf(teacher("t1", "Bu Ani (Demo)", listOf("Calistung")), teacher("t2", "Pak Bayu", listOf("Bahasa Inggris")))
            upcoming = listOf(merged(booking("SIM-BK-1", "2026-12-01T03:00:00Z", "2026-12-01T03:30:00Z", status = "WAITING_CONFIRMATION"), sim = true))
        }
        val vm = TeacherDiscoveryViewModel(port, clock)
        advanceUntilIdle()
        val s = vm.state.value
        assertEquals(2, s.visible.size)
        assertEquals("s1", s.extras["t1"]?.cheapest?.id)
        assertEquals("2026-12-01T03:00:00Z", s.extras["t1"]?.nextStartAt)
        assertNull(s.extras["t2"]?.cheapest) // detail read failed: line left out
        assertEquals(1, s.upcoming)
        assertTrue("slots:t1:s1:2026-11-29:14" in port.calls)
        vm.setExpertise("Calistung")
        assertEquals(listOf("t1"), vm.state.value.visible.map { it.userId })
        assertEquals(1, port.calls.count { it.startsWith("teachers:") }) // chip filter is client-side
    }

    @Test
    fun `discovery search is debounced and clear resets`() = runTest(dispatcher) {
        val port = FakePort(demoEnabled = false)
        val vm = TeacherDiscoveryViewModel(port, clock)
        advanceUntilIdle()
        vm.onQuery("ca"); vm.onQuery("cal")
        advanceUntilIdle()
        assertEquals(listOf("teachers:", "teachers:cal"), port.calls.filter { it.startsWith("teachers:") })
        vm.clearSearch()
        advanceUntilIdle()
        assertEquals("", vm.state.value.query)
        assertNull(vm.state.value.expertise)
    }

    // ------------------------------------------------------------ booking flow

    @Test
    fun `demo-mode new booking goes to the server booking and checkout (TT-029)`() = runTest(dispatcher) {
        // TT-029: only a demo-mode reschedule is simulated; a new booking is a real server booking, also in demo mode.
        val child = ChildProfileView(ChildProfile("c1", "Nara", 2021, createdAtMillis = 0), estimatedAge = 5, ageNotice = false)
        val port = portWithTeacher(demo = true).apply { childList = listOf(child) }
        val vm = BookingFlowViewModel(port, BookingTarget.New("t1", "s1"), clock)
        advanceUntilIdle()
        val s0 = vm.state.value
        assertEquals(LocalDate.of(2026, 12, 1), s0.selectedDate) // first day with a free slot
        vm.toConfirm(); assertEquals(BookingStep.PICK, vm.state.value.step) // nothing chosen yet
        vm.selectSlot(s0.selectedDay!!.options.first())
        vm.toConfirm()
        assertEquals(BookingStep.CONFIRM, vm.state.value.step)
        vm.setNote("Huruf ke kata pendek")
        vm.submit()
        advanceUntilIdle()
        assertEquals("srv-1", vm.state.value.serverBookingId)
        assertTrue("createBooking:s1:2026-12-01T03:00:00Z" in port.calls)
        assertFalse(port.calls.any { it.startsWith("simulateBooking") })
    }

    @Test
    fun `non-demo booking keeps the server booking and checkout flow`() = runTest(dispatcher) {
        val port = portWithTeacher(demo = false)
        val vm = BookingFlowViewModel(port, BookingTarget.New("t1", "s1"), clock)
        advanceUntilIdle()
        assertTrue(vm.state.value.children.isEmpty())
        vm.selectSlot(vm.state.value.selectedDay!!.options.first())
        vm.toConfirm()
        vm.submit()
        advanceUntilIdle()
        assertEquals("srv-1", vm.state.value.serverBookingId)
        assertTrue("createBooking:s1:2026-12-01T03:00:00Z" in port.calls)
        assertFalse(port.calls.any { it.startsWith("simulate") })
        vm.serverBookingConsumed()
        assertNull(vm.state.value.serverBookingId)
    }

    @Test
    fun `slot conflict returns to the picker with a message and reloads slots`() = runTest(dispatcher) {
        val port = portWithTeacher(demo = false).apply { createFailure = AppError.Api(409, "SLOT_UNAVAILABLE", "x") }
        val vm = BookingFlowViewModel(port, BookingTarget.New("t1", "s1"), clock)
        advanceUntilIdle()
        vm.selectSlot(vm.state.value.selectedDay!!.options.first()); vm.toConfirm(); vm.submit()
        advanceUntilIdle()
        val s = vm.state.value
        assertEquals(BookingStep.PICK, s.step)
        assertEquals(SLOT_CONFLICT_TEXT, s.error)
        assertNull(s.selected)
        // TT-032: each load is 3 chunked requests (29 Nov .. 29 Dec), so load + reload = 6.
        assertEquals(6, port.calls.count { it.startsWith("slots:") })
    }

    @Test
    fun `booking calendar loads one month in 14-day chunks and limits month navigation (TT-032)`() = runTest(dispatcher) {
        val port = portWithTeacher(demo = false)
        val vm = BookingFlowViewModel(port, BookingTarget.New("t1", "s1"), clock)
        advanceUntilIdle()
        assertEquals(
            listOf("slots:t1:s1:2026-11-29:14", "slots:t1:s1:2026-12-13:14", "slots:t1:s1:2026-12-27:3"),
            port.calls.filter { it.startsWith("slots:") }.sorted(),
        )
        val s = vm.state.value
        assertEquals(LocalDate.of(2026, 12, 29), s.lastDay)
        // The same slots came back for every chunk: merged without duplicates.
        assertEquals(2, s.slotDays.let { it as UiState.Success }.data.first { it.date == LocalDate.of(2026, 12, 1) }.options.size)
        assertEquals(java.time.YearMonth.of(2026, 12), s.month) // month of the first free day
        assertTrue(s.canPrevMonth); assertFalse(s.canNextMonth)
        vm.nextMonth(); assertEquals(java.time.YearMonth.of(2026, 12), vm.state.value.month)
        vm.prevMonth(); assertEquals(java.time.YearMonth.of(2026, 11), vm.state.value.month)
        vm.prevMonth(); assertEquals(java.time.YearMonth.of(2026, 11), vm.state.value.month)
        vm.selectDate(LocalDate.of(2026, 12, 2))
        assertEquals(java.time.YearMonth.of(2026, 12), vm.state.value.month)
    }

    @Test
    fun `BOOKING_TOO_FAR returns to the picker with the max date and reloads (TT-032)`() = runTest(dispatcher) {
        val port = portWithTeacher(demo = false).apply {
            createFailure = AppError.Api(422, "BOOKING_TOO_FAR", "x", mapOf("max_date" to "2026-12-29"))
        }
        val vm = BookingFlowViewModel(port, BookingTarget.New("t1", "s1"), clock)
        advanceUntilIdle()
        vm.selectSlot(vm.state.value.selectedDay!!.options.first()); vm.toConfirm(); vm.submit()
        advanceUntilIdle()
        val s = vm.state.value
        assertEquals(BookingStep.PICK, s.step)
        assertNull(s.selected)
        assertEquals("Jadwal hanya bisa dipesan paling lambat Selasa, 29 Desember 2026. Pilih tanggal lain.", s.error?.inId)
        assertEquals(6, port.calls.count { it.startsWith("slots:") })
    }

    @Test
    fun `validation error on the note stays on the confirmation`() = runTest(dispatcher) {
        // TT-029: a new booking is a server booking in demo mode too, so the field error comes from `POST /bookings`.
        val port = portWithTeacher(demo = true).apply {
            createFailure = AppError.Api(422, "VALIDATION_ERROR", "Catatan maksimal 500 karakter.", mapOf("topic_note" to "Maksimal 500 karakter."))
        }
        val vm = BookingFlowViewModel(port, BookingTarget.New("t1", "s1"), clock)
        advanceUntilIdle()
        vm.selectSlot(vm.state.value.selectedDay!!.options.first()); vm.toConfirm(); vm.submit()
        advanceUntilIdle()
        assertEquals(BookingStep.CONFIRM, vm.state.value.step)
        assertEquals("Maksimal 500 karakter.", vm.state.value.noteError?.inId)
        assertTrue(vm.back())
        assertEquals(BookingStep.PICK, vm.state.value.step)
        assertFalse(vm.back())
    }

    @Test
    fun `unknown service is an error state`() = runTest(dispatcher) {
        val vm = BookingFlowViewModel(portWithTeacher(demo = true), BookingTarget.New("t1", "missing"), clock)
        advanceUntilIdle()
        assertTrue(vm.state.value.context is UiState.Error)
    }

    @Test
    fun `reschedule - demo simulates, non-demo calls the server`() = runTest(dispatcher) {
        val existing = merged(booking("b1", "2026-12-02T02:00:00Z", "2026-12-02T02:30:00Z"))
        for (demo in listOf(true, false)) {
            val port = portWithTeacher(demo).apply { byId = mapOf("b1" to existing); upcoming = listOf(existing) }
            val vm = BookingFlowViewModel(port, BookingTarget.Reschedule("b1"), clock)
            advanceUntilIdle()
            val wed = (vm.state.value.slotDays as UiState.Success).data.first { it.date == LocalDate.of(2026, 12, 2) }
            assertTrue(wed.options.single().mine) // its own current time
            vm.selectSlot((vm.state.value.slotDays as UiState.Success).data.first { it.selectable }.options.first())
            vm.submit()
            advanceUntilIdle()
            assertEquals(BookingStep.DONE, vm.state.value.step)
            if (demo) {
                assertTrue(port.calls.any { it.startsWith("simulateReschedule:b1") })
                assertFalse(port.calls.any { it.startsWith("reschedule:") })
            } else {
                assertTrue(port.calls.any { it.startsWith("reschedule:b1") })
                assertFalse(port.calls.any { it.startsWith("simulate") })
            }
        }
    }

    // ------------------------------------------------------------ schedule

    @Test
    fun `schedule merges scopes and cancel is simulated in demo mode`() = runTest(dispatcher) {
        val up = merged(booking("SIM-BK-1", "2026-12-01T03:00:00Z", "2026-12-01T03:30:00Z", status = "WAITING_CONFIRMATION"), sim = true)
        val pastB = merged(booking("p1", "2026-11-17T02:30:00Z", "2026-11-17T03:00:00Z", status = "COMPLETED"))
        val port = FakePort(demoEnabled = true).apply { upcoming = listOf(up); past = listOf(pastB, up) }
        val vm = ScheduleViewModel(port, clock)
        advanceUntilIdle()
        assertEquals(2, vm.state.value.items.size)
        assertEquals(YearMonth.of(2026, 11), vm.state.value.month)
        vm.selectDate(LocalDate.of(2026, 12, 1))
        assertEquals(YearMonth.of(2026, 12), vm.state.value.month)
        vm.openCancel(up)
        vm.confirmCancel("Berhalangan")
        advanceUntilIdle()
        assertTrue("simulateCancel:SIM-BK-1" in port.calls)
        assertFalse(port.calls.any { it.startsWith("cancel:") })
        assertNull(vm.state.value.cancelTarget)
        assertNotNull(vm.state.value.message)
    }

    @Test
    fun `schedule cancel outside demo mode uses the server endpoint`() = runTest(dispatcher) {
        val up = merged(booking("b1", "2026-12-01T03:00:00Z", "2026-12-01T03:30:00Z"))
        val port = FakePort(demoEnabled = false).apply { upcoming = listOf(up); byId = mapOf("b1" to up) }
        val vm = ScheduleViewModel(port, clock)
        advanceUntilIdle()
        vm.openCancel(up); vm.confirmCancel("Berhalangan")
        advanceUntilIdle()
        assertTrue("cancel:b1" in port.calls)
        assertFalse(port.calls.any { it.startsWith("simulate") })
    }

    @Test
    fun `schedule tab switch resets the sort and month navigation moves the selection`() = runTest(dispatcher) {
        val vm = ScheduleViewModel(FakePort(demoEnabled = true), clock)
        advanceUntilIdle()
        vm.setSort(DateSort.NEWEST_FIRST)
        vm.setTab(ScheduleTab.DONE)
        assertNull(vm.state.value.filters.sort)
        vm.nextMonth()
        assertEquals(LocalDate.of(2026, 12, 1), vm.state.value.selectedDate)
        vm.prevMonth()
        assertEquals(today, vm.state.value.selectedDate)
        assertNull(vm.state.value.loadError)
    }

    @Test
    fun `demo booking detail cancels locally`() = runTest(dispatcher) {
        val sim = merged(booking("SIM-BK-1", "2026-12-01T03:00:00Z", "2026-12-01T03:30:00Z", status = "WAITING_CONFIRMATION"), sim = true)
        val port = FakePort(demoEnabled = true).apply { byId = mapOf("SIM-BK-1" to sim) }
        val vm = DemoBookingDetailViewModel(port, "SIM-BK-1", clock)
        advanceUntilIdle()
        var closed = false
        vm.cancel("Berhalangan") { closed = true }
        advanceUntilIdle()
        assertTrue(closed)
        assertEquals("CANCELLED", (vm.state.value as UiState.Success).data.booking.status)
        assertEquals(listOf("simulateCancel:SIM-BK-1"), port.calls)
    }
}
