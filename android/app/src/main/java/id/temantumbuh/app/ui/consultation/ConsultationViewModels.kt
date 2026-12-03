package id.temantumbuh.app.ui.consultation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.temantumbuh.app.data.api.AppError
import androidx.annotation.StringRes
import id.temantumbuh.app.ui.common.userMessage
import id.temantumbuh.app.data.demo.ChildProfileView
import id.temantumbuh.app.data.demo.DateSort
import id.temantumbuh.app.data.demo.DemoBookings
import id.temantumbuh.app.data.demo.MergedBooking
import id.temantumbuh.app.data.demo.parseInstant
import id.temantumbuh.app.domain.JAKARTA
import id.temantumbuh.app.domain.model.PartyRef
import id.temantumbuh.app.domain.model.Review
import id.temantumbuh.app.domain.model.Service
import id.temantumbuh.app.domain.model.Slot
import id.temantumbuh.app.domain.model.TeacherDetail
import id.temantumbuh.app.domain.model.TeacherProfile
import id.temantumbuh.app.ui.common.UiState
import id.temantumbuh.app.ui.common.toErrorState
import id.temantumbuh.app.ui.components.DateRangeSelection
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import id.temantumbuh.app.R
import id.temantumbuh.app.ui.common.UiText

/** Wall clock of the Konsultasi screens (WIB), injectable for tests. */
class ConsultationClock(val nowMillis: () -> Long = System::currentTimeMillis) {
    fun today(): LocalDate = Instant.ofEpochMilli(nowMillis()).atZone(JAKARTA).toLocalDate()
}

/** Result of the last action on a screen; [error] decides the banner style (the text carries the meaning). */
data class ActionMessage(val text: UiText, val error: Boolean)

// ================================================================ A-11 discovery

/** What a teacher row shows beyond the profile: the cheapest service and the nearest free slot (if any). */
data class TeacherExtras(val cheapest: Service? = null, val nextStartAt: String? = null)

data class DiscoveryState(
    val query: String = "",
    val expertise: String? = null,
    val sort: TeacherSort = TeacherSort.RELEVANCE,
    val teachers: UiState<List<TeacherProfile>> = UiState.Loading,
    val extras: Map<String, TeacherExtras> = emptyMap(),
    val upcoming: Int = 0,
) {
    val loaded: List<TeacherProfile> get() = (teachers as? UiState.Success)?.data.orEmpty()

    /** Expertise chips from the loaded teachers; the selected one stays visible. */
    val expertiseChips: List<String> get() = expertiseOptions(loaded).let { if (expertise != null && expertise !in it) listOf(expertise) + it else it }

    /** Loaded teachers after the expertise chip (client-side) and the sort. */
    val visible: List<TeacherProfile> get() =
        sortTeachers(loaded.filter { matchesExpertise(it, expertise) }, sort) { id -> extras[id]?.cheapest?.price }
}

/**
 * Teacher discovery (A-11): `GET /teachers?q` (debounced), expertise chips and sort on the client (the
 * repository passes no `expertise` parameter), plus per-teacher reads for the "Mulai" price
 * (`GET /teachers/{id}`) and the "Terdekat" slot (`GET /teachers/{id}/slots`, 14 days). A failed extra read
 * just leaves that line out.
 */
class TeacherDiscoveryViewModel(
    private val port: ConsultationPort,
    private val clock: ConsultationClock = ConsultationClock(),
) : ViewModel() {
    private val _state = MutableStateFlow(DiscoveryState())
    val state: StateFlow<DiscoveryState> = _state
    private var searchJob: Job? = null
    private var extrasJob: Job? = null

    init {
        search(immediate = true)
        // StateFlow replays the current value, so this also performs the first count.
        viewModelScope.launch { port.changes.collect { loadUpcoming() } }
    }

    fun onQuery(q: String) { _state.update { it.copy(query = q) }; search() }
    fun clearSearch() { _state.update { it.copy(query = "", expertise = null) }; search(immediate = true) }
    fun setExpertise(e: String?) = _state.update { it.copy(expertise = e) }
    fun setSort(s: TeacherSort) = _state.update { it.copy(sort = s) }
    fun retry() = search(immediate = true)

    /** Debounced while typing; [immediate] for the keyboard "Cari" action and retry. */
    fun search(immediate: Boolean = false) {
        searchJob?.cancel()
        val q = _state.value.query
        searchJob = viewModelScope.launch {
            if (!immediate && q.isNotEmpty()) delay(SEARCH_DEBOUNCE_MS)
            _state.update { it.copy(teachers = UiState.Loading) }
            val result = port.teachers(q.trim())
            _state.update { s -> s.copy(teachers = result.fold({ UiState.Success(it) }, { it.toErrorState() })) }
            result.getOrNull()?.let { loadExtras(it) }
        }
    }

    private fun loadExtras(teachers: List<TeacherProfile>) {
        extrasJob?.cancel()
        val missing = teachers.filter { it.userId !in _state.value.extras }
        if (missing.isEmpty()) return
        extrasJob = viewModelScope.launch {
            coroutineScope {
                missing.forEach { t ->
                    launch {
                        val extras = extrasFor(t.userId)
                        _state.update { it.copy(extras = it.extras + (t.userId to extras)) }
                    }
                }
            }
        }
    }

    private suspend fun extrasFor(teacherId: String): TeacherExtras {
        val detail = port.teacher(teacherId).getOrNull() ?: return TeacherExtras()
        val cheapest = cheapestService(detail.services) ?: return TeacherExtras()
        val now = clock.nowMillis()
        val next = port.slots(teacherId, cheapest.id, clock.today(), NEXT_SLOT_DAYS).getOrNull()
            ?.mapNotNull { s -> parseInstant(s.startAt)?.takeIf { it.toEpochMilli() > now }?.let { it to s } }
            ?.minByOrNull { it.first }?.second
        return TeacherExtras(cheapest, next?.startAt)
    }

    private suspend fun loadUpcoming() {
        val hybrid = port.bookings(DemoBookings.SCOPE_UPCOMING)
        _state.update { it.copy(upcoming = upcomingCount(hybrid.items, clock.nowMillis())) }
    }

    companion object {
        const val SEARCH_DEBOUNCE_MS = 400L
        const val NEXT_SLOT_DAYS = 14
    }
}

// ================================================================ A-12 profile

data class TeacherPage(val detail: TeacherDetail, val reviews: List<Review>)

data class TeacherProfileState(val page: UiState<TeacherPage> = UiState.Loading, val selectedServiceId: String? = null) {
    val services: List<Service> get() = (page as? UiState.Success)?.data?.detail?.services?.let(::bookableServices).orEmpty()
    val selectedService: Service? get() = services.firstOrNull { it.id == selectedServiceId } ?: services.firstOrNull()
}

/** Teacher profile (A-12): `GET /teachers/{id}` + reviews (a failed review read shows none). */
class TeacherProfileViewModel(private val port: ConsultationPort, private val teacherId: String) : ViewModel() {
    private val _state = MutableStateFlow(TeacherProfileState())
    val state: StateFlow<TeacherProfileState> = _state

    init { load() }

    fun load() {
        _state.update { it.copy(page = UiState.Loading) }
        viewModelScope.launch {
            val page = coroutineScope {
                val d = async { port.teacher(teacherId) }
                val r = async { port.teacherReviews(teacherId) }
                d.await().map { TeacherPage(it, r.await().getOrDefault(emptyList())) }
            }
            _state.update { it.copy(page = page.fold({ UiState.Success(it) }, { it.toErrorState() })) }
        }
    }

    fun selectService(id: String) = _state.update { it.copy(selectedServiceId = id) }
}

// ================================================================ A-13 / A-14 booking flow

/** What the date/time screen books: a new consultation, or a new time for an existing booking. */
sealed interface BookingTarget {
    data class New(val teacherId: String, val serviceId: String) : BookingTarget
    data class Reschedule(val bookingId: String) : BookingTarget
}

enum class BookingStep { PICK, CONFIRM, DONE }

data class BookingContext(val teacher: PartyRef, val service: Service, val existing: MergedBooking? = null)

data class BookingFlowState(
    val context: UiState<BookingContext> = UiState.Loading,
    /** Bookable dates (TT-032): today through today + 1 month (WIB), inclusive. */
    val days: List<LocalDate> = emptyList(),
    val selectedDate: LocalDate? = null,
    /** Month shown by the calendar; always one of [months]. */
    val month: YearMonth = YearMonth.now(JAKARTA),
    val slotDays: UiState<List<SlotDay>> = UiState.Loading,
    val selected: Slot? = null,
    val step: BookingStep = BookingStep.PICK,
    val children: List<ChildProfileView> = emptyList(),
    val childId: String? = null,
    val note: String = "",
    val noteError: UiText? = null,
    val submitting: Boolean = false,
    val error: UiText? = null,
    /** Demo: the simulated booking after a successful submit. */
    val result: MergedBooking? = null,
    /** Non-demo: server booking to open the CONSULTATION checkout for (one-shot). */
    val serverBookingId: String? = null,
) {
    val selectedDay: SlotDay? get() = (slotDays as? UiState.Success)?.data?.firstOrNull { it.date == selectedDate }
    val months: List<YearMonth> get() = bookingMonths(days)
    val canPrevMonth: Boolean get() = months.firstOrNull()?.let { month > it } == true
    val canNextMonth: Boolean get() = months.lastOrNull()?.let { month < it } == true
    val lastDay: LocalDate? get() = days.lastOrNull()
    val child: ChildProfileView? get() = children.firstOrNull { it.profile.id == childId }
}

/**
 * Date/time selection, confirmation and submit (A-13, A-14).
 *
 * - Demo mode: [submit] calls only the local simulate* functions (never a server POST, never the CONSULTATION
 *   checkout); the result is a "Simulasi" booking.
 * - Otherwise the flow is the existing one: `POST /bookings` then the CONSULTATION checkout
 *   ([BookingFlowState.serverBookingId]), or `POST /bookings/{id}/reschedule`.
 */
class BookingFlowViewModel(
    private val port: ConsultationPort,
    val target: BookingTarget,
    private val clock: ConsultationClock = ConsultationClock(),
) : ViewModel() {
    private val _state = MutableStateFlow(clock.today().let { t -> BookingFlowState(days = bookingDays(t), month = YearMonth.from(t)) })
    val state: StateFlow<BookingFlowState> = _state
    val demoEnabled: Boolean get() = port.demoEnabled
    val isReschedule: Boolean get() = target is BookingTarget.Reschedule
    /**
     * True only for a demo-mode reschedule (local simulation, ADR 0017). A NEW booking always goes to the
     * server (`POST /bookings`) and is paid through the Midtrans Sandbox checkout, also in demo mode (TT-029).
     */
    val isSimulated: Boolean get() = port.demoEnabled && isReschedule

    init { load() }

    fun load() {
        _state.update { it.copy(context = UiState.Loading, slotDays = UiState.Loading) }
        viewModelScope.launch {
            val ctx = loadContext()
            _state.update { it.copy(context = ctx.fold({ c -> UiState.Success(c) }, { e -> e.toErrorState() })) }
            val c = ctx.getOrNull() ?: return@launch
            loadSlots(c)
        }
    }

    private suspend fun loadContext(): Result<BookingContext> = when (val t = target) {
        is BookingTarget.New -> port.teacher(t.teacherId).mapCatching { d ->
            val svc = bookableServices(d.services).firstOrNull { it.id == t.serviceId }
                ?: throw AppError.Api(0, "SERVICE_UNAVAILABLE", "SERVICE_UNAVAILABLE", text = UiText.res(R.string.service_unavailable))
            BookingContext(PartyRef(d.profile.userId, d.profile.name, d.profile.photoUrl), svc)
        }
        is BookingTarget.Reschedule -> port.booking(t.bookingId).mapCatching { m ->
            val b = m.booking
            val svc = b.service ?: throw AppError.Api(0, "NOT_FOUND", "NOT_FOUND", text = UiText.res(R.string.booking_service_not_found))
            val teacher = b.teacher ?: PartyRef(svc.teacherId, "")
            if (teacher.id.isBlank()) throw AppError.Api(0, "NOT_FOUND", "NOT_FOUND", text = UiText.res(R.string.booking_teacher_not_found))
            BookingContext(teacher, svc, m)
        }
    }

    fun reloadSlots() {
        val c = (_state.value.context as? UiState.Success)?.data ?: return load()
        viewModelScope.launch { loadSlots(c) }
    }

    private suspend fun loadSlots(c: BookingContext) {
        _state.update { it.copy(slotDays = UiState.Loading) }
        val days = _state.value.days
        // TT-032: the endpoint takes at most 14 days, so the month is loaded in chunks and merged. A chunk the
        // backend refuses as BOOKING_TOO_FAR has no bookable slot; any other failure fails the whole load.
        val parts = coroutineScope {
            slotChunks(days).map { ch -> async { port.slots(c.teacher.id, c.service.id, ch.from, ch.days) } }.map { it.await() }
        }
        val free = parts.firstOrNull { r -> r.isFailure && !isBookingTooFar((r.exceptionOrNull() as? AppError.Api)?.code) }
            ?.let { Result.failure<List<Slot>>(it.exceptionOrNull()!!) }
            ?: Result.success(mergeSlots(parts.map { it.getOrDefault(emptyList()) }))
        val result = free.map { slots ->
            val own = port.bookings(DemoBookings.SCOPE_UPCOMING).items.map { it.booking }
            buildSlotDays(days, slots, own, c.teacher.id, clock.nowMillis(), excludeBookingId = c.existing?.booking?.id)
        }
        _state.update { s ->
            val list = result.getOrNull()
            val keep = list?.firstOrNull { it.date == s.selectedDate }?.takeIf { it.selectable }
            val date = keep?.date ?: list?.firstOrNull { it.selectable }?.date ?: s.selectedDate ?: days.first()
            val stillFree = s.selected?.takeIf { sel -> list?.any { d -> d.options.any { it.selectable && it.slot.startAt == sel.startAt } } == true }
            s.copy(slotDays = result.fold({ UiState.Success(it) }, { it.toErrorState() }), selectedDate = date, selected = stillFree, month = YearMonth.from(date))
        }
    }

    fun selectDate(date: LocalDate) {
        val day = (_state.value.slotDays as? UiState.Success)?.data?.firstOrNull { it.date == date } ?: return
        if (!day.selectable) return
        _state.update { it.copy(selectedDate = date, month = YearMonth.from(date), selected = if (it.selectedDate == date) it.selected else null, error = null) }
    }

    /** Calendar month navigation, limited to the booking range. */
    fun prevMonth() = _state.update { if (it.canPrevMonth) it.copy(month = it.month.minusMonths(1)) else it }
    fun nextMonth() = _state.update { if (it.canNextMonth) it.copy(month = it.month.plusMonths(1)) else it }

    fun selectSlot(option: SlotOption) {
        if (!option.selectable) return
        _state.update { it.copy(selected = option.slot, error = null) }
    }

    /** PICK -> CONFIRM (new bookings only; a reschedule submits from PICK). */
    fun toConfirm() {
        if (_state.value.selected == null || isReschedule) return
        _state.update { it.copy(step = BookingStep.CONFIRM, error = null) }
    }

    /** Back inside the flow; false when the screen should close. */
    fun back(): Boolean {
        val s = _state.value
        if (s.submitting) return true
        return if (s.step == BookingStep.CONFIRM) { _state.update { it.copy(step = BookingStep.PICK, error = null, noteError = null) }; true } else false
    }

    fun setNote(text: String) { if (text.length <= NOTE_MAX) _state.update { it.copy(note = text, noteError = null) } }
    fun setChild(id: String?) = _state.update { it.copy(childId = id) }

    fun submit() {
        val s = _state.value
        if (s.submitting) return
        val c = (s.context as? UiState.Success)?.data ?: return
        val slot = s.selected ?: return
        val start = parseInstant(slot.startAt) ?: return
        _state.update { it.copy(submitting = true, error = null, noteError = null) }
        viewModelScope.launch {
            val existing = c.existing
            when {
                // TT-029: a new booking is a real server booking (slot hold), then the Midtrans checkout.
                port.demoEnabled && existing != null ->
                    port.simulateReschedule(existing, start).fold(::done, ::failed)
                existing == null -> port.createBooking(c.service.id, slot.startAt, s.note).fold(
                    { b -> _state.update { it.copy(submitting = false, serverBookingId = b.id) } }, ::failed,
                )
                else -> port.reschedule(existing.booking.id, slot.startAt).fold(
                    { b -> done(MergedBooking(b, b, isSimulated = false)) }, ::failed,
                )
            }
        }
    }

    private fun done(m: MergedBooking) = _state.update { it.copy(submitting = false, step = BookingStep.DONE, result = m) }

    private fun failed(e: Throwable) {
        val api = e as? AppError.Api
        when {
            isSlotConflict(api?.code) -> {
                // Local conflicts carry their own reason; server conflicts get the standard text.
                val text = if (isSimulated && api != null) e.userMessage else SLOT_CONFLICT_TEXT
                _state.update { it.copy(submitting = false, step = BookingStep.PICK, selected = null, error = text) }
                reloadSlots()
            }
            // TT-032: past the 1-month limit (for example the phone's date is ahead of the server's).
            isBookingTooFar(api?.code) -> {
                _state.update { it.copy(submitting = false, step = BookingStep.PICK, selected = null, error = bookingTooFarText(api?.fieldErrors?.get("max_date"))) }
                reloadSlots()
            }
            api?.code == "VALIDATION_ERROR" && api.fieldMessages["topic_note"] != null ->
                _state.update { it.copy(submitting = false, noteError = api.fieldMessages["topic_note"]) }
            else -> _state.update { it.copy(submitting = false, error = e.userMessage) }
        }
    }

    fun serverBookingConsumed() = _state.update { it.copy(serverBookingId = null) }
}

// ================================================================ A-15 / A-16 schedule

enum class ScheduleView(@StringRes val label: Int) { CALENDAR(R.string.schedule_view_calendar), LIST(R.string.schedule_view_list) }

data class ScheduleState(
    val loading: Boolean = true,
    val items: List<MergedBooking> = emptyList(),
    /** Nothing could be shown (server failed and there is no local record). */
    val loadError: UiState.Error? = null,
    /** The server read failed but local simulated records are shown. */
    val partialError: Boolean = false,
    val view: ScheduleView = ScheduleView.CALENDAR,
    val tab: ScheduleTab = ScheduleTab.UPCOMING,
    val filters: ScheduleFilters = ScheduleFilters(),
    val filtersOpen: Boolean = false,
    val month: YearMonth,
    val selectedDate: LocalDate,
    val expandedId: String? = null,
    val children: List<ChildProfileView> = emptyList(),
    val cancelTarget: MergedBooking? = null,
    val busy: Boolean = false,
    val cancelError: UiText? = null,
    val message: ActionMessage? = null,
)

/**
 * Jadwal Saya (A-15 calendar + A-16 list). Reads `GET /me/bookings?scope=upcoming|past` through the hybrid
 * layer (local simulated bookings and overlays added in demo mode; plain server data otherwise). Tabs,
 * filters, date range and sort are client-side ([visibleSchedule]). Cancel: simulated in demo mode, the
 * existing `POST /bookings/{id}/cancel` otherwise.
 */
class ScheduleViewModel(
    private val port: ConsultationPort,
    private val clock: ConsultationClock = ConsultationClock(),
) : ViewModel() {
    private val _state = MutableStateFlow(clock.today().let { ScheduleState(month = YearMonth.from(it), selectedDate = it) })
    val state: StateFlow<ScheduleState> = _state
    val demoEnabled: Boolean get() = port.demoEnabled
    fun nowMillis() = clock.nowMillis()
    fun today() = clock.today()

    init {
        load()
        // The first value is the current one (already loaded above); reload on every later local change.
        viewModelScope.launch { port.changes.drop(1).collect { load(showLoading = false) } }
    }

    fun load(showLoading: Boolean = true) {
        if (showLoading) _state.update { it.copy(loading = true, loadError = null) }
        viewModelScope.launch {
            val (up, past) = coroutineScope {
                val u = async { port.bookings(DemoBookings.SCOPE_UPCOMING) }
                val p = async { port.bookings(DemoBookings.SCOPE_PAST) }
                u.await() to p.await()
            }
            val items = mergeScopes(up.items, past.items)
            val error = up.serverError ?: past.serverError
            val children = if (port.demoEnabled) port.children() else emptyList()
            _state.update {
                it.copy(
                    loading = false,
                    items = items,
                    loadError = if (error != null && items.isEmpty()) error.toErrorState() else null,
                    partialError = error != null && items.isNotEmpty(),
                    children = children,
                )
            }
        }
    }

    fun setView(v: ScheduleView) = _state.update { it.copy(view = v) }
    fun setTab(t: ScheduleTab) = _state.update { it.copy(tab = t, expandedId = null, filters = it.filters.copy(sort = null)) }
    fun toggleFilters() = _state.update { it.copy(filtersOpen = !it.filtersOpen) }
    fun setQuery(q: String) = _state.update { it.copy(filters = it.filters.copy(query = q)) }
    fun setChild(id: String?) = _state.update { it.copy(filters = it.filters.copy(childProfileId = id)) }
    fun toggleSimulatedOnly() = _state.update { it.copy(filters = it.filters.copy(simulatedOnly = !it.filters.simulatedOnly)) }
    fun setRange(r: DateRangeSelection) = _state.update { it.copy(filters = it.filters.copy(range = r)) }
    fun setSort(s: DateSort) = _state.update { it.copy(filters = it.filters.copy(sort = s)) }
    fun clearFilters() = _state.update { it.copy(filters = ScheduleFilters()) }
    fun toggleExpanded(id: String) = _state.update { it.copy(expandedId = if (it.expandedId == id) null else id) }

    fun prevMonth() = showMonth(_state.value.month.minusMonths(1))
    fun nextMonth() = showMonth(_state.value.month.plusMonths(1))

    /** Moves the calendar; the selected day becomes today (if in that month) or the 1st. */
    fun showMonth(month: YearMonth) {
        val today = clock.today()
        _state.update { it.copy(month = month, selectedDate = if (YearMonth.from(today) == month) today else month.atDay(1)) }
    }

    fun selectDate(d: LocalDate) = _state.update { it.copy(selectedDate = d, month = YearMonth.from(d)) }

    fun openCancel(m: MergedBooking) = _state.update { it.copy(cancelTarget = m, cancelError = null, message = null) }
    fun dismissCancel() { if (!_state.value.busy) _state.update { it.copy(cancelTarget = null, cancelError = null) } }

    fun confirmCancel(reason: String) {
        val s = _state.value
        val target = s.cancelTarget ?: return
        if (s.busy) return
        _state.update { it.copy(busy = true, cancelError = null) }
        viewModelScope.launch {
            val result = if (port.demoEnabled) port.simulateCancel(target, reason).map { } else port.cancel(target.booking.id, reason).map { }
            result.fold(
                {
                    val text = UiText.res(if (port.demoEnabled) R.string.cancel_simulated_saved else R.string.consultation_cancelled)
                    _state.update { it.copy(busy = false, cancelTarget = null, message = ActionMessage(text, false)) }
                    if (!port.demoEnabled) load(showLoading = false)
                },
                { e -> _state.update { it.copy(busy = false, cancelError = e.userMessage) } },
            )
        }
    }

    fun clearMessage() = _state.update { it.copy(message = null) }
}

// ================================================================ demo booking detail

/**
 * Booking detail in demo mode: a local `SIM-BK-` booking or a server booking with its local overlay. Only
 * simulated cancel is offered here (reschedule goes through the date/time screen); no server write.
 */
class DemoBookingDetailViewModel(
    private val port: ConsultationPort,
    private val id: String,
    private val clock: ConsultationClock = ConsultationClock(),
) : ViewModel() {
    private val _state = MutableStateFlow<UiState<MergedBooking>>(UiState.Loading)
    val state: StateFlow<UiState<MergedBooking>> = _state
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy
    private val _message = MutableStateFlow<ActionMessage?>(null)
    val message: StateFlow<ActionMessage?> = _message
    fun nowMillis() = clock.nowMillis()

    init {
        load()
        viewModelScope.launch { port.changes.drop(1).collect { load() } }
    }

    fun load() { viewModelScope.launch { _state.value = port.booking(id).fold({ UiState.Success(it) }, { it.toErrorState() }) } }
    fun retry() { _state.value = UiState.Loading; load() }

    fun cancel(reason: String, after: () -> Unit = {}) {
        val m = (_state.value as? UiState.Success)?.data ?: return
        if (_busy.value) return
        _busy.value = true; _message.value = null
        viewModelScope.launch {
            port.simulateCancel(m, reason).fold(
                { updated -> _state.value = UiState.Success(updated); _message.value = ActionMessage(UiText.res(R.string.cancel_simulated_saved), false); after() },
                { _message.value = ActionMessage(it.userMessage, true) },
            )
            _busy.value = false
        }
    }

    fun clearMessage() { if (!_busy.value) _message.value = null }
}
