package id.temantumbuh.app.ui.consultation

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import id.temantumbuh.app.AppContainer
import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.data.api.userMessage
import id.temantumbuh.app.data.repository.CatalogRepository
import id.temantumbuh.app.data.repository.ConsultationRepository
import id.temantumbuh.app.domain.JAKARTA
import id.temantumbuh.app.domain.formatDateTime
import id.temantumbuh.app.domain.formatDay
import id.temantumbuh.app.domain.formatRupiah
import id.temantumbuh.app.domain.formatTime
import id.temantumbuh.app.domain.model.Booking
import id.temantumbuh.app.domain.model.Review
import id.temantumbuh.app.domain.model.Slot
import id.temantumbuh.app.domain.model.TeacherDetail
import id.temantumbuh.app.domain.model.TeacherProfile
import id.temantumbuh.app.domain.navigation.Routes
import id.temantumbuh.app.domain.parseInstant
import id.temantumbuh.app.ui.common.LoaderViewModel
import id.temantumbuh.app.ui.common.NO_APP_FOR_LINK
import id.temantumbuh.app.ui.common.startActivitySafely
import id.temantumbuh.app.ui.common.UiState
import id.temantumbuh.app.ui.common.toErrorState
import id.temantumbuh.app.ui.components.*
import id.temantumbuh.app.ui.theme.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

const val NOTE_MAX = 500

// ---------------------------------------------------------------- teacher list + my bookings

@Composable
fun ConsultationsScreen(container: AppContainer, navigate: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val vm = viewModel { TeacherSearchViewModel(container.catalogRepository) }
    val state by vm.state.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    Column(Modifier.fillMaxSize()) {
        TtTopBar("Konsultasi")
        TtTabRow(listOf("Guru", "Jadwal Saya"), tab, { tab = it })
        if (tab == 1) { MyBookingsContent(container, navigate); return@Column }
        Box(Modifier.padding(start = TtSpacing.screen, end = TtSpacing.screen, top = TtSpacing.s3)) {
            TtSearchField(query, { query = it; vm.search(it) }, "Cari guru atau topik", onSearch = { keyboard?.hide(); vm.search(query, immediate = true) })
        }
        when (val st = state) {
            UiState.Loading -> SkeletonList()
            is UiState.Error -> ErrorView(st.message, st.offline, { vm.search(query, immediate = true) })
            is UiState.Success -> if (st.data.isEmpty()) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    if (query.isNotBlank()) {
                        EmptyView(
                            "Guru tidak ditemukan", description = "Coba kata kunci lain, misalnya topik yang ingin dibahas.",
                            actionLabel = "Hapus pencarian", onAction = { query = ""; vm.search("", immediate = true) }, icon = Icons.Filled.Search,
                        )
                    } else {
                        EmptyView("Belum ada guru yang tersedia", description = "Guru yang sudah terverifikasi akan tampil di sini.")
                    }
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(TtSpacing.screen), verticalArrangement = Arrangement.spacedBy(TtSpacing.cardGap)) {
                    items(st.data, key = { it.userId }) { t -> TeacherCard(t) { navigate(Routes.teacher(t.userId)) } }
                }
            }
        }
    }
}

@Composable
private fun TeacherCard(t: TeacherProfile, onClick: () -> Unit) {
    TtCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar()
            Spacer(Modifier.width(TtSpacing.s3))
            Column(Modifier.weight(1f)) {
                Text(t.name, style = MaterialTheme.typography.titleMedium)
                if (t.expertise.isNotEmpty()) Text(t.expertise.joinToString(" · "), color = TtTheme.colors.mutedText, style = MaterialTheme.typography.bodyMedium)
                Rating(t.ratingAvg, t.ratingCount)
            }
        }
    }
}

@Composable
private fun Avatar() {
    Surface(shape = TtPillShape, color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(TtSize.avatar)) {
        Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.Person, contentDescription = null) }
    }
}

class TeacherSearchViewModel(private val repo: CatalogRepository) : ViewModel() {
    private val _state = MutableStateFlow<UiState<List<TeacherProfile>>>(UiState.Loading)
    val state: StateFlow<UiState<List<TeacherProfile>>> = _state
    private var job: Job? = null
    init { search("", immediate = true) }

    /** Debounced while typing; [immediate] for the keyboard "Cari" action and retry. */
    fun search(q: String, immediate: Boolean = false) {
        job?.cancel()
        job = viewModelScope.launch {
            if (!immediate && q.isNotEmpty()) delay(400)
            _state.value = UiState.Loading
            _state.value = repo.teachers(q).fold({ UiState.Success(it.items) }, { it.toErrorState() })
        }
    }
}

/** Rating as icon + text; "Belum ada ulasan" when there is none (no invented numbers). */
@Composable
private fun Rating(avg: Double, count: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.Star, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(TtIconSize.sm))
        Spacer(Modifier.width(TtSpacing.s1))
        Text(ratingSummary(avg, count), style = MaterialTheme.typography.bodyMedium)
    }
}

/** "4,5 (12 ulasan)" or "Belum ada ulasan" (pure, unit-tested). */
fun ratingSummary(avg: Double, count: Int): String =
    if (count <= 0) "Belum ada ulasan" else "${"%.1f".format(java.util.Locale("id", "ID"), avg)} ($count ulasan)"

// ---------------------------------------------------------------- teacher profile

data class TeacherPage(val detail: TeacherDetail, val reviews: List<Review>)

@Composable
fun TeacherProfileScreen(container: AppContainer, teacherId: String, onBack: () -> Unit, navigate: (String) -> Unit) {
    val vm = viewModel(key = "teacher-$teacherId") {
        LoaderViewModel {
            runCatching {
                coroutineScope {
                    val d = async { container.catalogRepository.teacher(teacherId) }
                    val r = async { container.catalogRepository.teacherReviews(teacherId) }
                    TeacherPage(d.await().getOrThrow(), r.await().getOrDefault(emptyList()))
                }
            }
        }
    }
    val state by vm.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        TtTopBar("Profil Guru", onBack = onBack)
        when (val st = state) {
            UiState.Loading -> SkeletonList()
            is UiState.Error -> ErrorView(st.message, st.offline, { vm.reload() })
            is UiState.Success -> {
                val page = st.data
                val p = page.detail.profile
                LazyColumn(contentPadding = PaddingValues(TtSpacing.screen), verticalArrangement = Arrangement.spacedBy(TtSpacing.cardGap)) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar()
                            Spacer(Modifier.width(TtSpacing.s3))
                            Column(Modifier.weight(1f)) {
                                Text(p.name, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
                                if (p.expertise.isNotEmpty()) Text(p.expertise.joinToString(" · "), color = TtTheme.colors.mutedText)
                                Rating(page.detail.ratingAvg, page.detail.ratingCount)
                            }
                        }
                    }
                    p.bio?.takeIf { it.isNotBlank() }?.let { item { SectionTitle("Tentang"); Text(it, style = MaterialTheme.typography.bodyLarge) } }
                    p.qualifications?.takeIf { it.isNotBlank() }?.let { item { SectionTitle("Kualifikasi"); Text(it, style = MaterialTheme.typography.bodyLarge) } }
                    item { SectionTitle("Layanan") }
                    if (page.detail.services.isEmpty()) item { Text("Belum ada layanan aktif.", color = TtTheme.colors.mutedText) }
                    items(page.detail.services, key = { it.id }) { svc ->
                        TtCard {
                            Text(svc.title, style = MaterialTheme.typography.titleMedium)
                            Text("${svc.durationMinutes} menit · ${formatRupiah(svc.price)}", style = MaterialTheme.typography.bodyLarge)
                            if (svc.description.isNotBlank()) Text(svc.description, color = TtTheme.colors.mutedText, style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(TtSpacing.s3))
                            TtPrimaryButton("Pilih Jadwal", onClick = { navigate(Routes.book(teacherId, svc.id)) }, leadingIcon = Icons.Filled.DateRange)
                        }
                    }
                    item { SectionTitle("Ulasan") }
                    if (page.reviews.isEmpty()) item { Text("Belum ada ulasan.", color = TtTheme.colors.mutedText) }
                    items(page.reviews, key = { it.id }) { r ->
                        TtCard {
                            RatingStars(r.rating)
                            r.comment?.takeIf { it.isNotBlank() }?.let { Spacer(Modifier.height(TtSpacing.s1)); Text(it, style = MaterialTheme.typography.bodyLarge) }
                            r.parentName?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText) }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- booking

/** Slot picker state: 7-day strip (Asia/Jakarta), slots are an authoritative server read. */
class SlotPickerViewModel(private val repo: CatalogRepository, private val teacherId: String, private val serviceId: String) : ViewModel() {
    val days: List<LocalDate> = (0L until 7L).map { LocalDate.now(JAKARTA).plusDays(it) }
    private val _day = MutableStateFlow(days.first())
    val day: StateFlow<LocalDate> = _day
    private val _slots = MutableStateFlow<UiState<List<Slot>>>(UiState.Loading)
    val slots: StateFlow<UiState<List<Slot>>> = _slots

    init { load() }

    fun selectDay(d: LocalDate) { _day.value = d; load() }

    fun load() {
        _slots.value = UiState.Loading
        viewModelScope.launch {
            _slots.value = repo.slots(teacherId, serviceId, _day.value.toString(), 1).fold({ UiState.Success(it) }, { it.toErrorState() })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SlotPicker(vm: SlotPickerViewModel, selected: Slot?, onSelect: (Slot) -> Unit) {
    val day by vm.day.collectAsStateWithLifecycle()
    val slots by vm.slots.collectAsStateWithLifecycle()
    Text("Pilih hari", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
    Spacer(Modifier.height(TtSpacing.s2))
    LazyRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
        items(vm.days) { d -> TtChoiceChip(formatDay(d), selected = d == day, onClick = { vm.selectDay(d) }) }
    }
    Spacer(Modifier.height(TtSpacing.s4))
    Text("Pilih jam (WIB)", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
    Spacer(Modifier.height(TtSpacing.s2))
    when (val s = slots) {
        UiState.Loading -> Box(Modifier.fillMaxWidth().semantics { contentDescription = "Memuat jadwal" }) { SkeletonBlock(Modifier.fillMaxWidth(), height = TtSize.chipHeight) }
        is UiState.Error -> TtBanner(s.message, BadgeTone.ERROR, actionLabel = "Coba Lagi", onAction = vm::load, live = true)
        is UiState.Success -> if (s.data.isEmpty()) {
            TtBanner("Tidak ada jadwal kosong di hari ini. Coba hari lain, ya.", BadgeTone.NEUTRAL, live = true)
        } else {
            FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                s.data.forEach { slot ->
                    TtChoiceChip("${formatTime(slot.startAt)}–${formatTime(slot.endAt)}", selected = selected == slot, onClick = { onSelect(slot) })
                }
            }
        }
    }
}

class BookingFormViewModel(private val c: AppContainer) : ViewModel() {
    data class S(val submitting: Boolean = false, val error: String? = null, val createdBookingId: String? = null, val slotConflict: Boolean = false)
    private val _s = MutableStateFlow(S())
    val s: StateFlow<S> = _s
    fun submit(serviceId: String, slot: Slot, note: String) {
        if (_s.value.submitting) return
        _s.value = S(submitting = true)
        viewModelScope.launch {
            c.consultationRepository.createBooking(serviceId, slot.startAt, note).fold(
                onSuccess = { b -> _s.value = S(createdBookingId = b.id) },
                onFailure = { e ->
                    val conflict = e is AppError.Api && e.code == "SLOT_UNAVAILABLE"
                    _s.value = S(error = if (conflict) "Jadwal ini baru saja terisi. Pilih jadwal lain." else e.userMessage, slotConflict = conflict)
                },
            )
        }
    }
    fun consumed() = _s.update { it.copy(createdBookingId = null) }
}

@Composable
fun BookingScreen(container: AppContainer, teacherId: String, serviceId: String, onBack: () -> Unit, navigate: (String) -> Unit) {
    val picker = viewModel(key = "slots-$teacherId-$serviceId") { SlotPickerViewModel(container.catalogRepository, teacherId, serviceId) }
    val form = viewModel(key = "book-$serviceId") { BookingFormViewModel(container) }
    val fs by form.s.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<Slot?>(null) }
    var note by rememberSaveable { mutableStateOf("") }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(fs.createdBookingId) { fs.createdBookingId?.let { form.consumed(); navigate(Routes.checkout("CONSULTATION", it)) } }
    LaunchedEffect(fs.slotConflict) { if (fs.slotConflict) { selected = null; picker.load() } }

    Column(Modifier.fillMaxSize()) {
        TtTopBar("Pilih Jadwal", onBack = onBack)
        Column(
            Modifier.weight(1f).imePadding().verticalScroll(rememberScrollState()).padding(TtSpacing.screen),
        ) {
            SlotPicker(picker, selected) { selected = it }
            Spacer(Modifier.height(TtSpacing.s4))
            TtTextField(
                note, { if (it.length <= NOTE_MAX) note = it }, "Topik yang ingin dibahas (opsional)",
                singleLine = false, minLines = 3, imeAction = ImeAction.Default,
                helper = "${note.length}/$NOTE_MAX · Tulis seperlunya saja, tanpa data pribadi anak.",
            )
            Spacer(Modifier.height(TtSpacing.s3))
            selected?.let {
                TtBanner("Jadwal dipilih: ${formatDateTime(it.startAt)}", BadgeTone.SUCCESS, live = true)
                Spacer(Modifier.height(TtSpacing.s3))
            }
            fs.error?.let { ErrorBanner(it); Spacer(Modifier.height(TtSpacing.s3)) }
            TtPrimaryButton(
                "Lanjut ke Pembayaran",
                onClick = { keyboard?.hide(); selected?.let { form.submit(serviceId, it, note) } },
                enabled = selected != null, loading = fs.submitting,
                modifier = Modifier.fillMaxWidth(),
            )
            if (selected == null) {
                Spacer(Modifier.height(TtSpacing.s1))
                Text("Pilih hari dan jam terlebih dahulu.", style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
            }
        }
    }
}

@Composable
private fun MyBookingsContent(container: AppContainer, navigate: (String) -> Unit) {
    var scope by rememberSaveable { mutableStateOf("upcoming") }
    val vm = viewModel(key = "bookings-$scope") { LoaderViewModel { container.consultationRepository.myBookings(scope) } }
    val state by vm.state.collectAsStateWithLifecycle()
    Column {
        Row(Modifier.padding(horizontal = TtSpacing.screen, vertical = TtSpacing.s3).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
            TtChoiceChip("Mendatang", selected = scope == "upcoming", onClick = { scope = "upcoming" })
            TtChoiceChip("Selesai/Lewat", selected = scope == "past", onClick = { scope = "past" })
        }
        when (val st = state) {
            UiState.Loading -> SkeletonList()
            is UiState.Error -> ErrorView(st.message, st.offline, { vm.reload() })
            is UiState.Success -> if (st.data.isEmpty()) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    EmptyView(
                        if (scope == "upcoming") "Belum ada jadwal konsultasi" else "Belum ada konsultasi yang lewat",
                        description = if (scope == "upcoming") "Pilih guru di tab Guru untuk membuat jadwal." else null,
                        icon = Icons.Filled.DateRange,
                    )
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(TtSpacing.screen), verticalArrangement = Arrangement.spacedBy(TtSpacing.cardGap)) {
                    items(st.data, key = { it.id }) { b -> BookingCard(b) { navigate(Routes.booking(b.id)) } }
                }
            }
        }
    }
}

@Composable
fun MyBookingsScreen(container: AppContainer, onBack: () -> Unit, navigate: (String) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TtTopBar("Jadwal Konsultasi", onBack = onBack)
        MyBookingsContent(container, navigate)
    }
}

@Composable
private fun BookingCard(b: Booking, onClick: () -> Unit) {
    TtCard(onClick = onClick) {
        TtTitleRow(b.service?.title ?: "Konsultasi") { StatusBadge(b.status) }
        Text(listOfNotNull(b.teacher?.name, formatDateTime(b.startAt)).joinToString(" · "), color = TtTheme.colors.mutedText)
    }
}

// ---------------------------------------------------------------- booking detail

/** Narrow port of the booking calls used by [BookingDetailViewModel] (unit-testable with a fake). */
interface BookingDetailSource {
    suspend fun booking(id: String): Result<Booking>
    suspend fun cancel(id: String, reason: String): Result<*>
    suspend fun reschedule(id: String, startAt: String): Result<*>
    suspend fun review(id: String, rating: Int, comment: String): Result<*>
}

class ConsultationBookingSource(private val repo: ConsultationRepository) : BookingDetailSource {
    override suspend fun booking(id: String) = repo.booking(id)
    override suspend fun cancel(id: String, reason: String) = repo.cancel(id, reason)
    override suspend fun reschedule(id: String, startAt: String) = repo.reschedule(id, startAt)
    override suspend fun review(id: String, rating: Int, comment: String) = repo.review(id, rating, comment)
}

class BookingDetailViewModel(private val source: BookingDetailSource, private val id: String) : ViewModel() {
    /** Result of the last action; [error] decides the banner style (text always carries the meaning). */
    data class Message(val text: String, val error: Boolean)

    private val _state = MutableStateFlow<UiState<Booking>>(UiState.Loading)
    val state: StateFlow<UiState<Booking>> = _state
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy
    private val _message = MutableStateFlow<Message?>(null)
    val message: StateFlow<Message?> = _message

    init { load() }
    fun load() { viewModelScope.launch { _state.value = source.booking(id).fold({ UiState.Success(it) }, { it.toErrorState() }) } }
    fun retry() { _state.value = UiState.Loading; load() }

    private fun act(block: suspend () -> Result<*>, ok: String, after: () -> Unit) {
        if (_busy.value) return
        _busy.value = true; _message.value = null
        viewModelScope.launch {
            block().fold({ _message.value = Message(ok, false); after(); load() }, { _message.value = Message(it.userMessage, true) })
            _busy.value = false
        }
    }
    fun cancel(reason: String, after: () -> Unit = {}) = act({ source.cancel(id, reason) }, "Konsultasi dibatalkan.", after)
    fun reschedule(startAt: String, after: () -> Unit = {}) = act({ source.reschedule(id, startAt) }, "Jadwal diubah.", after)
    fun review(rating: Int, comment: String, after: () -> Unit = {}) = act({ source.review(id, rating, comment) }, "Terima kasih atas ulasanmu.", after)

    /**
     * Called when a cancel / review dialog or the reschedule panel opens: the result of an earlier
     * action must not show up inside the new dialog as if it belonged to it. Ignored while busy.
     */
    fun clearMessage() { if (!_busy.value) _message.value = null }

    /** No app could open the meeting link. */
    fun linkFailed() { _message.value = Message(NO_APP_FOR_LINK, true) }
}

/** UX hint only: the backend enforces the ≥24h rule. */
fun canChangeBooking(b: Booking, now: Instant = Instant.now()): Boolean {
    val start = parseInstant(b.startAt) ?: return false
    return when (b.status) {
        "PENDING_PAYMENT" -> true
        "WAITING_CONFIRMATION", "CONFIRMED" -> ChronoUnit.HOURS.between(now, start) >= 24
        else -> false
    }
}

@Composable
fun BookingDetailScreen(container: AppContainer, bookingId: String, onBack: () -> Unit, navigate: (String) -> Unit) {
    val vm = viewModel(key = "booking-$bookingId") { BookingDetailViewModel(ConsultationBookingSource(container.consultationRepository), bookingId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    val openDialog: (String) -> Unit = { d -> vm.clearMessage(); dialog = d }
    val context = LocalContext.current

    Column(Modifier.fillMaxSize()) {
        TtTopBar("Detail Konsultasi", onBack = onBack)
        when (val st = state) {
            UiState.Loading -> SkeletonList(count = 2)
            is UiState.Error -> ErrorView(st.message, st.offline, vm::retry)
            is UiState.Success -> {
                val b = st.data
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(TtSpacing.screen),
                    verticalArrangement = Arrangement.spacedBy(TtSpacing.s3),
                ) {
                    TtCard {
                        TtTitleRow(b.service?.title ?: "Konsultasi", style = MaterialTheme.typography.titleLarge, isHeading = true) { StatusBadge(b.status) }
                        Spacer(Modifier.height(TtSpacing.s2))
                        DetailLine("Guru", b.teacher?.name.orEmpty())
                        DetailLine("Waktu", "${formatDateTime(b.startAt)} – ${formatTime(b.endAt)}")
                        b.topicNote?.takeIf { it.isNotBlank() }?.let { DetailLine("Topik", it) }
                        b.cancelReason?.let { DetailLine("Alasan batal", it) }
                    }
                    if (b.status == "PENDING_PAYMENT") b.holdExpiresAt?.let {
                        TtBanner("Selesaikan pembayaran sebelum ${formatDateTime(it)} agar jadwal tetap tersimpan.", BadgeTone.WARNING)
                    }
                    message?.let { if (it.error) ErrorBanner(it.text) else TtBanner(it.text, BadgeTone.SUCCESS, live = true) }
                    if (b.status == "PENDING_PAYMENT") {
                        TtPrimaryButton("Bayar", onClick = { navigate(Routes.checkout("CONSULTATION", b.id)) }, modifier = Modifier.fillMaxWidth())
                    }
                    if (b.status == "CONFIRMED" && !b.meetingUrl.isNullOrBlank()) {
                        TtPrimaryButton("Buka Tautan Pertemuan", onClick = { if (!context.startActivitySafely(Intent(Intent.ACTION_VIEW, Uri.parse(b.meetingUrl)))) vm.linkFailed() }, modifier = Modifier.fillMaxWidth())
                    }
                    if (canChangeBooking(b)) {
                        if (b.status != "PENDING_PAYMENT") TtSecondaryButton("Ubah Jadwal", onClick = { openDialog("reschedule") }, enabled = !busy, modifier = Modifier.fillMaxWidth())
                        TtButton("Batalkan Konsultasi", onClick = { openDialog("cancel") }, variant = TtButtonVariant.TEXT, enabled = !busy, modifier = Modifier.fillMaxWidth())
                    } else if (b.status in setOf("WAITING_CONFIRMATION", "CONFIRMED")) {
                        Text("Perubahan jadwal hanya bisa dilakukan paling lambat 24 jam sebelum konsultasi.", color = TtTheme.colors.mutedText, style = MaterialTheme.typography.bodySmall)
                    }
                    if (b.status == "COMPLETED") {
                        val r = b.review
                        if (r != null) {
                            TtCard {
                                Text("Ulasanmu", style = MaterialTheme.typography.titleMedium)
                                RatingStars(r.rating, size = TtIconSize.lg)
                                r.comment?.takeIf { it.isNotBlank() }?.let { Text(it) }
                            }
                        } else {
                            TtPrimaryButton("Beri Ulasan", onClick = { openDialog("review") }, enabled = !busy, modifier = Modifier.fillMaxWidth())
                        }
                    }
                    if (dialog == "reschedule") {
                        val svc = b.service; val t = b.teacher
                        if (svc != null && t != null) {
                            val picker = viewModel(key = "resched-${b.id}") { SlotPickerViewModel(container.catalogRepository, t.id, svc.id) }
                            var slot by remember { mutableStateOf<Slot?>(null) }
                            TtCard {
                                Text("Pilih jadwal baru", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                                Spacer(Modifier.height(TtSpacing.s2))
                                SlotPicker(picker, slot) { slot = it }
                                Spacer(Modifier.height(TtSpacing.s3))
                                Row(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                                    TtTextButton("Batal", onClick = { dialog = null }, enabled = !busy)
                                    TtPrimaryButton("Simpan Jadwal", onClick = { slot?.let { vm.reschedule(it.startAt) { dialog = null } } }, enabled = slot != null, loading = busy)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    when (dialog) {
        "cancel" -> ReasonDialog(
            "Batalkan konsultasi?", "Jika sudah dibayar, pengembalian dana akan diproses admin.", busy,
            errorText = message?.takeIf { it.error }?.text,
            onDismiss = { dialog = null },
        ) { vm.cancel(it) { dialog = null } }
        "review" -> ReviewDialog(busy, errorText = message?.takeIf { it.error }?.text, onDismiss = { dialog = null }) { rating, comment -> vm.review(rating, comment) { dialog = null } }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Column(Modifier.padding(vertical = TtSpacing.s1)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = TtTheme.colors.mutedText)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun ReasonDialog(title: String, body: String, loading: Boolean, onDismiss: () -> Unit, errorText: String? = null, onConfirm: (String) -> Unit) {
    var reason by rememberSaveable { mutableStateOf("") }
    // Backend reasonReq: min=3, max=1000 (server.go). Enforced here as UX only.
    val valid = reason.trim().length in REASON_MIN_LENGTH..REASON_MAX_LENGTH
    TtConfirmDialog(
        title = title, body = body, confirmLabel = "Ya, batalkan", dismissLabel = "Kembali",
        onConfirm = { onConfirm(reason.trim()) }, onDismiss = onDismiss,
        destructive = true, confirmLoading = loading, confirmEnabled = valid,
    ) {
        // Errors are shown inside the dialog: a banner on the screen behind a modal is not visible.
        errorText?.let { ErrorBanner(it) }
        TtTextField(
            reason, { if (it.length <= REASON_MAX_LENGTH) reason = it }, "Alasan pembatalan", required = true, singleLine = false, minLines = 2,
            helper = "Minimal $REASON_MIN_LENGTH karakter (${reason.trim().length}/$REASON_MAX_LENGTH).",
            imeAction = ImeAction.Done, keyboardActions = KeyboardActions(onDone = { if (valid && !loading) onConfirm(reason.trim()) }),
        )
    }
}

@Composable
private fun ReviewDialog(loading: Boolean, onDismiss: () -> Unit, errorText: String? = null, onSubmit: (Int, String) -> Unit) {
    var rating by rememberSaveable { mutableIntStateOf(5) }
    var comment by rememberSaveable { mutableStateOf("") }
    TtConfirmDialog(
        title = "Beri ulasan", body = "Bagaimana konsultasi bersama guru ini?", confirmLabel = "Kirim Ulasan",
        onConfirm = { onSubmit(rating, comment) }, onDismiss = onDismiss, confirmLoading = loading, confirmEnabled = rating in 1..5,
    ) {
        errorText?.let { ErrorBanner(it) }
        TtStarRatingInput(rating, { rating = it })
        TtTextField(comment, { comment = it }, "Komentar (opsional)", singleLine = false, minLines = 2, imeAction = ImeAction.Default)
    }
}

private const val REASON_MIN_LENGTH = 3
private const val REASON_MAX_LENGTH = 1000
