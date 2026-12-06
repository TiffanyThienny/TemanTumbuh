@file:OptIn(ExperimentalLayoutApi::class)

package id.temantumbuh.app.ui.consultation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import id.temantumbuh.app.AppContainer
import id.temantumbuh.app.ui.common.userMessage
import id.temantumbuh.app.data.demo.ChildProfileView
import id.temantumbuh.app.data.demo.DateSort
import id.temantumbuh.app.data.demo.DemoBookingRules
import id.temantumbuh.app.data.demo.DemoFilters
import id.temantumbuh.app.data.demo.MergedBooking
import id.temantumbuh.app.data.repository.CatalogRepository
import id.temantumbuh.app.data.repository.ConsultationRepository
import id.temantumbuh.app.data.repository.ConsultationSessionRepository
import id.temantumbuh.app.domain.JAKARTA
import id.temantumbuh.app.domain.formatDate
import id.temantumbuh.app.domain.formatDateTime
import id.temantumbuh.app.domain.formatDay
import id.temantumbuh.app.domain.formatRupiah
import id.temantumbuh.app.domain.formatTime
import id.temantumbuh.app.domain.model.Booking
import id.temantumbuh.app.domain.model.Review
import id.temantumbuh.app.domain.model.Service
import id.temantumbuh.app.domain.model.Slot
import id.temantumbuh.app.domain.model.TeacherProfile
import id.temantumbuh.app.domain.navigation.Routes
import id.temantumbuh.app.domain.parseInstant
import id.temantumbuh.app.ui.common.UiState
import id.temantumbuh.app.ui.common.toErrorState
import id.temantumbuh.app.ui.components.*
import id.temantumbuh.app.ui.theme.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import id.temantumbuh.app.R
import id.temantumbuh.app.ui.common.UiText
import id.temantumbuh.app.ui.common.asString

const val NOTE_MAX = 500

/*
 * Konsultasi (TT-027 S4, Design A A-11..A-16). Demo mode (ADR 0017): bookings, cancels and reschedules are
 * local simulations labelled "Simulasi" and never reach the server or the CONSULTATION checkout. Outside demo
 * mode the flows call the same endpoints as before (POST /bookings -> checkout, cancel, reschedule, review).
 */

// ================================================================ shared pieces

/** Initial avatar on a theme placeholder colour (the app has no image loader). Decorative. */
@Composable
private fun TeacherAvatar(name: String, key: String, size: Dp = TtSize.avatar, large: Boolean = false, photoUrl: String? = null) {
    val (bg, fg) = placeholderColors(placeholderIndex(key, PLACEHOLDER_PALETTE_SIZE))
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, photoUrl) {
        val url = photoUrl?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
        value = if (url != null) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val conn = java.net.URL(url).openConnection().apply {
                        connectTimeout = 5000
                        readTimeout = 5000
                    }
                    conn.getInputStream().use { android.graphics.BitmapFactory.decodeStream(it)?.asImageBitmap() }
                }.getOrNull()
            }
        } else null
    }
    Box(
        Modifier.size(size).clip(TtPillShape).background(bg).clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            androidx.compose.foundation.Image(
                bitmap = bmp,
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(teacherInitial(name), style = if (large) TtTypeA.cardTitle else TtTypeA.panelTitle, color = fg)
        }
    }
}

@Composable
private fun ConsultFooter(content: @Composable ColumnScope.() -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, border = BorderStroke(TtBorderWidth.hairline, MaterialTheme.colorScheme.outlineVariant)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = TtSpacing.s5, vertical = TtSpacing.s3),
            verticalArrangement = Arrangement.spacedBy(TtSpacing.s2),
            content = content,
        )
    }
}

/** Sage expertise tag. */
@Composable
private fun ExpertiseTag(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.background(MaterialTheme.colorScheme.secondaryContainer, TtPillShape)
            .heightIn(min = TtSize.badgeHeight).padding(horizontal = TtSpacing.s2, vertical = TtSpacing.s1 / 2),
    )
}

/** Status text tag + "Simulasi" tag of a booking (text always carries the meaning). */
@Composable
private fun BookingTags(m: MergedBooking) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s1), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
        TtStatusTag(bookingStatusText(m.booking.status).asString(), statusTone(m.booking.status))
        if (m.showSimulationLabel) TtSimulatedTag()
    }
}

/** Star icon + rating text in one line. */
@Composable
private fun RatingLine(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.Star, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(TtIconSize.sm))
        Spacer(Modifier.width(TtSpacing.s1))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText)
    }
}

/** Key/value line of a review card ("Guru · Bu Ani"). */
@Composable
private fun KvRow(label: String, value: String, emphasized: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = TtSpacing.s2).semantics(mergeDescendants = true) { },
        horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3),
    ) {
        Text(
            label,
            style = if (emphasized) TtTypeA.rowTitle else MaterialTheme.typography.bodyMedium,
            color = if (emphasized) MaterialTheme.colorScheme.onSurface else TtTheme.colors.mutedText,
        )
        Text(value, style = TtTypeA.rowTitle, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
    }
}

private fun childLabel(child: ChildProfileView): UiText = UiText.plural(R.plurals.child_label_age, child.estimatedAge, child.profile.nickname, child.estimatedAge)

private fun markerColorOf(marker: DayMarker, colors: TtExtendedColors, scheme: ColorScheme): Color = when (marker) {
    DayMarker.CONFIRMED -> colors.success
    DayMarker.WAITING -> scheme.tertiary
    DayMarker.INACTIVE -> colors.borderStrong
}

// ================================================================ A-11 teacher discovery

@Composable
fun ConsultationsScreen(container: AppContainer, navigate: (String) -> Unit) {
    val port = remember(container) { ContainerConsultationPort(container) }
    val vm = viewModel { TeacherDiscoveryViewModel(port) }
    val s by vm.state.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    val chips = s.expertiseChips

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = TtSpacing.s5, end = TtSpacing.s2, top = TtSpacing.s4, bottom = TtSpacing.s1),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.consult_title), style = TtTypeA.screenTitle, modifier = Modifier.weight(1f).semantics { heading() })
            ScheduleEntry(s.upcoming) { navigate(Routes.BOOKINGS) }
        }
        Box(Modifier.padding(horizontal = TtSpacing.s5)) {
            TtSearchField(s.query, vm::onQuery, stringResource(R.string.consult_search), onSearch = { keyboard?.hide(); vm.search(immediate = true) })
        }
        if (chips.isNotEmpty()) {
            val expertiseLabel = stringResource(R.string.expertise_a11y)
            LazyRow(
                Modifier.padding(top = TtSpacing.s2).selectableGroup().semantics { contentDescription = expertiseLabel },
                contentPadding = PaddingValues(horizontal = TtSpacing.s5),
                horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2),
            ) {
                item { TtFilterChip(stringResource(R.string.filter_all), selected = s.expertise == null, onClick = { vm.setExpertise(null) }) }
                items(chips) { e -> TtFilterChip(e, selected = s.expertise == e, onClick = { vm.setExpertise(if (s.expertise == e) null else e) }) }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = TtSpacing.s5, vertical = TtSpacing.s1),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (s.teachers is UiState.Success) teacherCountText(s.visible.size).asString() else "",
                style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText, modifier = Modifier.weight(1f),
            )
            TtSortMenu(TeacherSort.entries.map { TtOption(it, stringResource(it.label)) }, selected = s.sort, onSelect = vm::setSort)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        when (val st = s.teachers) {
            UiState.Loading -> SkeletonList()
            is UiState.Error -> ErrorView(st.message.asString(), st.offline, vm::retry)
            is UiState.Success -> {
                val list = s.visible
                if (list.isEmpty()) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        if (s.query.isNotBlank() || s.expertise != null) {
                            EmptyView(
                                stringResource(R.string.teacher_not_found), description = stringResource(R.string.teacher_not_found_body),
                                actionLabel = stringResource(R.string.search_clear), onAction = vm::clearSearch, icon = Icons.Filled.Search,
                            )
                        } else {
                            EmptyView(stringResource(R.string.teacher_empty), description = stringResource(R.string.teacher_empty_body))
                        }
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = TtSpacing.s5, vertical = TtSpacing.s3),
                        verticalArrangement = Arrangement.spacedBy(TtSpacing.s3),
                    ) {
                        items(list, key = { it.userId }) { t ->
                            TeacherRow(t, s.extras[t.userId], loaded = t.userId in s.extras) { navigate(Routes.teacher(t.userId)) }
                        }
                    }
                }
            }
        }
    }
}

/** "Jadwal Saya [2]" entry in the Konsultasi header (>= 48dp). */
@Composable
private fun ScheduleEntry(upcoming: Int, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val a11y = if (upcoming > 0) pluralStringResource(R.plurals.my_bookings_a11y, upcoming, upcoming) else stringResource(R.string.account_my_bookings)
    Row(
        Modifier.clip(MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = a11y }
            .heightIn(min = TtSize.minTouch)
            .padding(horizontal = TtSpacing.s3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.account_my_bookings), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold), color = cs.primary,
            modifier = Modifier.clearAndSetSemantics { },
        )
        if (upcoming > 0) {
            Spacer(Modifier.width(TtSpacing.s2))
            Box(
                Modifier.clearAndSetSemantics { }.heightIn(min = TtSize.badgeHeight).widthIn(min = TtSize.badgeHeight).background(cs.primary, TtPillShape)
                    .padding(horizontal = TtSpacing.s1),
                contentAlignment = Alignment.Center,
            ) { Text(upcoming.toString(), style = MaterialTheme.typography.labelMedium, color = cs.onPrimary) }
        }
    }
}

@Composable
private fun TeacherRow(t: TeacherProfile, extras: TeacherExtras?, loaded: Boolean, onClick: () -> Unit) {
    TtCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TeacherAvatar(t.name, t.userId)
            Spacer(Modifier.width(TtSpacing.s3))
            Column(Modifier.weight(1f)) {
                Text(t.name, style = TtTypeA.tileTitle)
                RatingLine(listOfNotNull(ratingLine(t.ratingAvg, t.ratingCount).asString(), t.qualifications?.takeIf { it.isNotBlank() }).joinToString(" · "))
            }
        }
        if (t.expertise.isNotEmpty()) {
            Spacer(Modifier.height(TtSpacing.s2))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s1), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                t.expertise.forEach { ExpertiseTag(it) }
            }
        }
        // Price and nearest slot come from extra reads; while loading or when unknown the line is left out.
        val price = extras?.cheapest?.let(::priceFromText)?.asString()
        val next = nextSlotText(extras?.nextStartAt)
        if (price != null || next != null || (loaded && extras?.cheapest == null)) {
            Spacer(Modifier.height(TtSpacing.s3))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(TtSpacing.s2))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                if (price != null) LabeledValue(stringResource(R.string.label_from), price) else Text(stringResource(R.string.teacher_no_services), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
                if (next != null) LabeledValue(stringResource(R.string.label_nearest), next)
            }
        }
    }
}

@Composable
private fun LabeledValue(label: String, value: String) {
    Row(Modifier.semantics(mergeDescendants = true) { }) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
        Spacer(Modifier.width(TtSpacing.s1))
        Text(value, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.ExtraBold))
    }
}

/** "4,5 (12 ulasan)" or "Belum ada ulasan" (pure, unit-tested). */
fun ratingSummary(avg: Double, count: Int): UiText =
    if (count <= 0) UiText.res(R.string.rating_none_yet)
    else UiText.plural(R.plurals.rating_summary, count, count, "%.1f".format(id.temantumbuh.app.domain.AppLocale.locale, avg))

// ================================================================ A-12 teacher profile & services

@Composable
fun TeacherProfileScreen(container: AppContainer, teacherId: String, onBack: () -> Unit, navigate: (String) -> Unit) {
    val port = remember(container) { ContainerConsultationPort(container) }
    val vm = viewModel(key = "teacher-$teacherId") { TeacherProfileViewModel(port, teacherId) }
    val s by vm.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(R.string.teacher_profile_title), onBack = onBack)
        when (val st = s.page) {
            UiState.Loading -> SkeletonList()
            is UiState.Error -> ErrorView(st.message.asString(), st.offline, vm::load)
            is UiState.Success -> {
                val page = st.data
                val p = page.detail.profile
                val services = s.services
                val selected = s.selectedService
                var showAllReviews by rememberSaveable(teacherId) { mutableStateOf(false) }
                val visibleReviews = if (showAllReviews) page.reviews else page.reviews.take(5)
                LazyColumn(
                    Modifier.weight(1f),
                    contentPadding = PaddingValues(start = TtSpacing.s5, end = TtSpacing.s5, top = TtSpacing.s2, bottom = TtSpacing.s5),
                    verticalArrangement = Arrangement.spacedBy(TtSpacing.s3),
                ) {
                    item {
                        TtCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TeacherAvatar(p.name, p.userId, size = TtSize.listItemLarge, large = true, photoUrl = p.photoUrl)
                                Spacer(Modifier.width(TtSpacing.s4))
                                Column(Modifier.weight(1f)) {
                                    Text(p.name, style = TtTypeA.pageTitle, modifier = Modifier.semantics { heading() })
                                    Spacer(Modifier.height(TtSpacing.s1 / 2))
                                    RatingLine(
                                        listOfNotNull(
                                            ratingLine(page.detail.ratingAvg, page.detail.ratingCount).asString(),
                                            stringResource(R.string.teacher_verified).takeIf { p.verificationStatus == null || p.verificationStatus == "VERIFIED" },
                                        ).joinToString(" · "),
                                    )
                                }
                            }
                            p.bio?.takeIf { it.isNotBlank() }?.let {
                                Spacer(Modifier.height(TtSpacing.s3))
                                Text(it, style = MaterialTheme.typography.bodyLarge)
                            }
                            val education = p.qualifications?.takeIf { it.isNotBlank() }
                            val languages = p.languages.takeIf { it.isNotEmpty() }?.joinToString(", ")
                            if (education != null || languages != null || p.expertise.isNotEmpty()) {
                                HorizontalDivider(Modifier.padding(vertical = TtSpacing.s3), color = MaterialTheme.colorScheme.outlineVariant)
                            }
                            if (education != null || languages != null) {
                                val facts = listOfNotNull(
                                    education?.let { stringResource(R.string.teacher_education, it) },
                                    languages?.let { stringResource(R.string.teacher_languages, it) },
                                )
                                Text(facts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
                            }
                            if (p.expertise.isNotEmpty()) {
                                Spacer(Modifier.height(TtSpacing.s2))
                                Text(stringResource(R.string.teacher_expertise_label), style = MaterialTheme.typography.labelLarge, color = TtTheme.colors.mutedText)
                                Spacer(Modifier.height(TtSpacing.s1))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s1), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                                    p.expertise.forEach { ExpertiseTag(it) }
                                }
                            }
                            Spacer(Modifier.height(TtSpacing.s3))
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    stringResource(R.string.teacher_online_only_note),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = TtSpacing.s3, vertical = TtSpacing.s2),
                                )
                            }
                        }
                    }
                    item { TtSectionLabel(stringResource(R.string.choose_service), Modifier.padding(top = TtSpacing.s2)) }
                    if (services.isEmpty()) {
                        item { Text(stringResource(R.string.teacher_no_services_dot), color = TtTheme.colors.mutedText) }
                    } else {
                        item {
                            val servicesLabel = stringResource(R.string.services_a11y)
                            Column(Modifier.selectableGroup().semantics { contentDescription = servicesLabel }, verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                                services.forEach { svc -> ServiceOption(svc, selected = svc.id == selected?.id) { vm.selectService(svc.id) } }
                            }
                        }
                    }
                    item { TtSectionLabel(stringResource(R.string.parent_reviews), Modifier.padding(top = TtSpacing.s4)) }
                    if (page.reviews.isEmpty()) item { Text(stringResource(R.string.no_reviews_dot), color = TtTheme.colors.mutedText) }
                    items(visibleReviews, key = { it.id }) { r -> ReviewCard(r) }
                    if (!showAllReviews && page.reviews.size > 5) {
                        item {
                            TtTextButton(
                                stringResource(R.string.reviews_show_more, page.reviews.size),
                                onClick = { showAllReviews = true },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                ConsultFooter {
                    TtPrimaryButton(
                        if (selected != null) stringResource(R.string.choose_schedule_price, formatRupiah(selected.price)) else stringResource(R.string.choose_schedule),
                        onClick = { selected?.let { navigate(Routes.book(teacherId, it.id)) } },
                        enabled = selected != null,
                        leadingIcon = Icons.Filled.DateRange,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/** One service as a radio card; the selected one shows its description. */
@Composable
private fun ServiceOption(svc: Service, selected: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val state = stringResource(if (selected) R.string.a11y_selected else R.string.a11y_not_selected)
    Surface(
        selected = selected,
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = if (selected) cs.secondaryContainer else cs.surface,
        border = if (selected) BorderStroke(TtBorderWidth.strong, cs.primary) else BorderStroke(TtBorderWidth.hairline, TtTheme.colors.borderStrong),
        modifier = Modifier.fillMaxWidth().semantics { role = Role.RadioButton; stateDescription = state },
    ) {
        Column(Modifier.heightIn(min = TtSize.listItemMin).padding(TtSpacing.s4)) {
            Row(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
                Text(svc.title, style = TtTypeA.rowTitle, modifier = Modifier.weight(1f))
                Text(formatRupiah(svc.price), style = TtTypeA.rowTitle)
            }
            val channelLabel = when (svc.channel) {
                "VIDEO_CALL" -> "Video Call (VC)"
                "BOTH" -> "Chat & Video Call (VC)"
                else -> "Chat Online"
            }
            Text(
                "$channelLabel · ${pluralStringResource(R.plurals.duration_minutes, svc.durationMinutes, svc.durationMinutes)}",
                style = MaterialTheme.typography.bodySmall,
                color = TtTheme.colors.mutedText,
            )
            if (selected && svc.description.isNotBlank()) {
                Spacer(Modifier.height(TtSpacing.s2))
                HorizontalDivider(color = cs.outlineVariant)
                Spacer(Modifier.height(TtSpacing.s2))
                Text(svc.description, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun ReviewCard(r: Review) {
    TtCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RatingStars(r.rating)
            val by = listOfNotNull(r.parentName?.takeIf { it.isNotBlank() }, r.createdAt?.let { formatDate(it) }?.takeIf { it != "-" }).joinToString(" · ")
            if (by.isNotEmpty()) {
                Spacer(Modifier.width(TtSpacing.s2))
                Text(by, style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
            }
        }
        r.comment?.takeIf { it.isNotBlank() }?.let { Spacer(Modifier.height(TtSpacing.s1)); Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}

// ================================================================ A-13 / A-14 booking flow

/**
 * New booking: date/time (A-13) -> confirmation (A-14) -> `POST /bookings` -> the CONSULTATION checkout
 * (Midtrans Sandbox through the backend), also in demo mode (TT-029). Only a demo reschedule stays simulated.
 */
@Composable
fun BookingScreen(
    container: AppContainer,
    teacherId: String,
    serviceId: String,
    onBack: () -> Unit,
    navigate: (String) -> Unit,
    onOpenSchedule: () -> Unit = { navigate(Routes.BOOKINGS) },
    onHome: () -> Unit = { navigate(Routes.HOME) },
) {
    val port = remember(container) { ContainerConsultationPort(container) }
    BookingFlowScreen(port, BookingTarget.New(teacherId, serviceId), "book-$teacherId-$serviceId", onBack, navigate, onOpenSchedule, onHome)
}

/** New time for an existing booking. Demo: simulated reschedule; otherwise `POST /bookings/{id}/reschedule`. */
@Composable
fun RescheduleScreen(container: AppContainer, bookingId: String, onBack: () -> Unit, navigate: (String) -> Unit) {
    val port = remember(container) { ContainerConsultationPort(container) }
    BookingFlowScreen(port, BookingTarget.Reschedule(bookingId), "resched-$bookingId", onBack, navigate, onOpenSchedule = onBack, onHome = onBack)
}

@Composable
private fun BookingFlowScreen(
    port: ConsultationPort,
    target: BookingTarget,
    key: String,
    onBack: () -> Unit,
    navigate: (String) -> Unit,
    onOpenSchedule: () -> Unit,
    onHome: () -> Unit,
) {
    val vm = viewModel(key = key) { BookingFlowViewModel(port, target) }
    val s by vm.state.collectAsStateWithLifecycle()
    // Simulated (local) only for a demo-mode reschedule; a new booking is always a server booking (TT-029).
    val demo = vm.isSimulated
    val reschedule = vm.isReschedule
    // The CONSULTATION checkout for the new server booking.
    LaunchedEffect(s.serverBookingId) { s.serverBookingId?.let { vm.serverBookingConsumed(); navigate(Routes.checkout("CONSULTATION", it)) } }
    BackHandler(enabled = s.step == BookingStep.CONFIRM || s.submitting) { vm.back() }
    val back: () -> Unit = { if (!vm.back()) onBack() }

    Column(Modifier.fillMaxSize()) {
        TtTopBar(
            when (s.step) {
                BookingStep.PICK -> stringResource(if (reschedule) R.string.reschedule_title else R.string.choose_schedule)
                BookingStep.CONFIRM -> stringResource(R.string.confirm_consultation)
                BookingStep.DONE -> stringResource(if (reschedule) R.string.booking_changed else R.string.request_sent)
            },
            onBack = back,
        )
        when (val ctx = s.context) {
            UiState.Loading -> SkeletonList()
            is UiState.Error -> ErrorView(ctx.message.asString(), ctx.offline, vm::load)
            is UiState.Success -> when (s.step) {
                BookingStep.PICK -> PickStep(ctx.data, s, vm, demo, reschedule)
                BookingStep.CONFIRM -> ConfirmStep(ctx.data, s, vm, demo)
                BookingStep.DONE -> DoneStep(ctx.data, s, demo, reschedule, onOpenSchedule, onHome)
            }
        }
    }
}

@Composable
private fun ColumnScope.PickStep(c: BookingContext, s: BookingFlowState, vm: BookingFlowViewModel, demo: Boolean, reschedule: Boolean) {
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = TtSpacing.s5)) {
        Text(
            listOfNotNull(c.service.title, pluralStringResource(R.plurals.duration_minutes, c.service.durationMinutes, c.service.durationMinutes), c.teacher.name.takeIf { it.isNotBlank() }).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText,
            modifier = Modifier.padding(horizontal = TtSpacing.s5),
        )
        if (reschedule) c.existing?.let { m ->
            Spacer(Modifier.height(TtSpacing.s2))
            Box(Modifier.padding(horizontal = TtSpacing.s5)) {
                TtBanner(stringResource(R.string.current_booking_time, formatDateTime(m.booking.startAt)), BadgeTone.NEUTRAL)
            }
        }
        if (demo) {
            Spacer(Modifier.height(TtSpacing.s2))
            TtDemoBanner(Modifier.padding(horizontal = TtSpacing.s5))
        }
        s.lastDay?.let { last ->
            Text(
                stringResource(R.string.booking_window_note, fullDayYear(last)),
                style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText,
                modifier = Modifier.padding(start = TtSpacing.s5, end = TtSpacing.s5, top = TtSpacing.s3),
            )
        }
        val loadingTimes = stringResource(R.string.loading_schedule)
        when (val sd = s.slotDays) {
            UiState.Loading -> Box(Modifier.padding(horizontal = TtSpacing.s5).semantics { contentDescription = loadingTimes }) {
                SkeletonBlock(Modifier.fillMaxWidth(), height = TtSize.listItemLarge)
            }
            is UiState.Error -> Box(Modifier.padding(horizontal = TtSpacing.s5)) {
                TtBanner(sd.message.asString(), BadgeTone.ERROR, actionLabel = stringResource(R.string.action_retry), onAction = vm::reloadSlots, live = true)
            }
            is UiState.Success -> {
                BookingCalendar(s, sd.data, vm)
                val day = s.selectedDay
                if (sd.data.none { it.selectable }) {
                    Spacer(Modifier.height(TtSpacing.s4))
                    Box(Modifier.padding(horizontal = TtSpacing.s5)) {
                        TtBanner(stringResource(R.string.no_free_slots_month, s.lastDay?.let { fullDayYear(it) }.orEmpty()), BadgeTone.NEUTRAL, live = true)
                    }
                } else if (day == null || !day.selectable) {
                    Text(
                        stringResource(R.string.pick_day_prompt), style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText,
                        modifier = Modifier.padding(start = TtSpacing.s5, end = TtSpacing.s5, top = TtSpacing.s4),
                    )
                } else {
                    Text(
                        fullDayTitle(day.date), style = TtTypeA.rowTitle,
                        modifier = Modifier.padding(start = TtSpacing.s5, end = TtSpacing.s5, top = TtSpacing.s4, bottom = TtSpacing.s2).semantics { heading() },
                    )
                    SlotGrid(day.options, s.selected, vm::selectSlot)
                }
            }
        }
        s.error?.let {
            Spacer(Modifier.height(TtSpacing.s3))
            Box(Modifier.padding(horizontal = TtSpacing.s5)) { TtBanner(it.asString(), BadgeTone.ERROR, live = true) }
        }
        Spacer(Modifier.height(TtSpacing.s3))
        Text(
            stringResource(
                when {
                    demo -> R.string.time_note_demo
                    reschedule -> R.string.time_note_plain
                    else -> R.string.time_note_hold
                },
            ),
            style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText,
            modifier = Modifier.padding(horizontal = TtSpacing.s5),
        )
    }
    ConsultFooter {
        Text(
            slotSummary(s.selected).asString(), style = TtTypeA.rowTitle,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        TtPrimaryButton(
            stringResource(
                when {
                    !reschedule -> R.string.continue_to_confirm
                    demo -> R.string.save_new_time_sim
                    else -> R.string.save_new_time
                },
            ),
            onClick = { if (reschedule) vm.submit() else vm.toConfirm() },
            enabled = s.selected != null, loading = s.submitting,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * Month calendar of the booking range (TT-032): today through today + 1 month (WIB). Month navigation stays in the
 * range; days outside it or without a free time are disabled; days with free times carry a dot. Each cell is a
 * radio button whose TalkBack label says the date and its availability.
 */
@Composable
private fun BookingCalendar(s: BookingFlowState, slotDays: List<SlotDay>, vm: BookingFlowViewModel) {
    val byDate = remember(slotDays) { slotDays.associateBy { it.date } }
    val cells = remember(s.month) { monthCells(s.month) }
    val today = s.days.firstOrNull()
    val monthLabel = monthTitle(s.month)
    Column(Modifier.padding(horizontal = TtSpacing.s5).padding(top = TtSpacing.s2), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = vm::prevMonth, enabled = s.canPrevMonth) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.month_prev))
            }
            Text(
                monthLabel, style = TtTypeA.tileTitle, textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f).semantics { heading(); liveRegion = LiveRegionMode.Polite },
            )
            IconButton(onClick = vm::nextMonth, enabled = s.canNextMonth) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.month_next))
            }
        }
        Row(Modifier.fillMaxWidth().clearAndSetSemantics { }) {
            java.time.DayOfWeek.entries.map { it.getDisplayName(java.time.format.TextStyle.SHORT, id.temantumbuh.app.domain.AppLocale.locale) }.forEach {
                Text(it, style = MaterialTheme.typography.labelMedium, color = TtTheme.colors.mutedText, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            }
        }
        Column(Modifier.selectableGroup().semantics { contentDescription = monthLabel }, verticalArrangement = Arrangement.spacedBy(TtSpacing.s1 / 2)) {
            cells.chunked(7).forEach { week ->
                Row(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s1 / 2)) {
                    week.forEach { d ->
                        Box(Modifier.weight(1f)) {
                            if (d != null) PickDayCell(d, byDate[d], selected = d == s.selectedDate, isToday = d == today) { vm.selectDate(d) }
                        }
                    }
                }
            }
        }
        Row(Modifier.padding(top = TtSpacing.s1), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(TtSpacing.s2).background(MaterialTheme.colorScheme.primary, TtPillShape))
            Spacer(Modifier.width(TtSpacing.s1))
            Text(stringResource(R.string.calendar_legend_free), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
        }
    }
}

@Composable
private fun PickDayCell(date: LocalDate, day: SlotDay?, selected: Boolean, isToday: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val c = TtTheme.colors
    val state = pickDayState(day)
    val free = state == PickDayState.FREE
    val on = selected && free
    val a11y = pickDayA11y(date, day).asString()
    val selectedLabel = stringResource(R.string.a11y_selected)
    val notSelectedLabel = stringResource(R.string.a11y_not_selected)
    Surface(
        selected = on,
        onClick = onClick,
        enabled = free,
        shape = MaterialTheme.shapes.small,
        color = when { on -> cs.primary; free -> cs.surface; else -> cs.background },
        contentColor = when { on -> cs.onPrimary; free -> cs.onSurface; else -> c.disabledText },
        border = when {
            on -> null
            isToday -> BorderStroke(TtBorderWidth.strong, cs.primary)
            free -> BorderStroke(TtBorderWidth.hairline, c.borderStrong)
            else -> null
        },
        modifier = Modifier.fillMaxWidth().semantics {
            role = Role.RadioButton
            contentDescription = a11y
            stateDescription = if (on) selectedLabel else notSelectedLabel
        },
    ) {
        Column(
            Modifier.clearAndSetSemantics { }.heightIn(min = TtSize.minTouch).padding(vertical = TtSpacing.s1),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                date.dayOfMonth.toString(),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (free) FontWeight.ExtraBold else FontWeight.Normal),
            )
            Box(Modifier.heightIn(min = TtSpacing.s2), contentAlignment = Alignment.Center) {
                when (state) {
                    PickDayState.FREE -> Box(Modifier.size(TtSpacing.s1 + TtSpacing.s1 / 2).background(if (on) cs.onPrimary else cs.primary, TtPillShape))
                    PickDayState.MINE_ONLY -> Box(Modifier.size(TtSpacing.s1 + TtSpacing.s1 / 2).border(TtBorderWidth.hairline, c.disabledText, TtPillShape))
                    else -> Unit
                }
            }
        }
    }
}

/** Time buttons in 3 columns; "Jadwal Anda" times are disabled with the reason as text. */
@Composable
private fun SlotGrid(options: List<SlotOption>, selected: Slot?, onSelect: (SlotOption) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val c = TtTheme.colors
    val timesLabel = stringResource(R.string.times_a11y)
    val selectedLabel = stringResource(R.string.a11y_selected)
    val notSelectedLabel = stringResource(R.string.a11y_not_selected)
    Column(
        Modifier.padding(horizontal = TtSpacing.s5).selectableGroup().semantics { contentDescription = timesLabel },
        verticalArrangement = Arrangement.spacedBy(TtSpacing.s2),
    ) {
        options.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                row.forEach { opt ->
                    val on = opt.selectable && selected?.startAt == opt.slot.startAt
                    val time = clockTime(opt.slot.startAt)
                    val slotA11y = if (opt.mine) stringResource(R.string.slot_mine_a11y, time) else stringResource(R.string.time_wib, time)
                    Surface(
                        selected = on,
                        onClick = { onSelect(opt) },
                        enabled = opt.selectable,
                        shape = MaterialTheme.shapes.medium,
                        color = when { on -> cs.primary; !opt.selectable -> c.disabledContainer; else -> cs.surface },
                        contentColor = when { on -> cs.onPrimary; !opt.selectable -> c.disabledText; else -> cs.onSurface },
                        border = if (on || !opt.selectable) null else BorderStroke(TtBorderWidth.hairline, c.borderStrong),
                        modifier = Modifier.weight(1f).semantics {
                            role = Role.RadioButton
                            contentDescription = slotA11y
                            stateDescription = if (on) selectedLabel else notSelectedLabel
                        },
                    ) {
                        Column(
                            Modifier.clearAndSetSemantics { }.heightIn(min = TtSize.minTouch).padding(vertical = TtSpacing.s1),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(time, style = TtTypeA.rowTitle)
                            if (opt.mine) Text(stringResource(R.string.slot_mine), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun ColumnScope.ConfirmStep(c: BookingContext, s: BookingFlowState, vm: BookingFlowViewModel, demo: Boolean) {
    val keyboard = LocalSoftwareKeyboardController.current
    Column(
        Modifier.weight(1f).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = TtSpacing.s5, vertical = TtSpacing.s2),
        verticalArrangement = Arrangement.spacedBy(TtSpacing.s3),
    ) {
        if (demo) TtDemoBanner()
        BookingSummaryCard(c, s.selected?.startAt, s.selected?.endAt, s.child)
        if (demo && s.children.isNotEmpty()) {
            TtSectionLabel(stringResource(R.string.for_child))
            FlowRow(
                Modifier.selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2),
                verticalArrangement = Arrangement.spacedBy(TtSpacing.s2),
            ) {
                s.children.forEach { ch -> TtFilterChip(childLabel(ch).asString(), selected = s.childId == ch.profile.id, onClick = { vm.setChild(ch.profile.id) }) }
                TtFilterChip(stringResource(R.string.without_child_profile), selected = s.childId == null, onClick = { vm.setChild(null) })
            }
        }
        TtTextField(
            s.note, vm::setNote, stringResource(R.string.topic_label),
            singleLine = false, minLines = 3, imeAction = ImeAction.Default, error = s.noteError?.asString(),
            helper = stringResource(R.string.topic_helper, s.note.length, NOTE_MAX),
        )
        if (demo) {
            Text(
                stringResource(R.string.demo_booking_local_note),
                style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText,
            )
        }
        s.error?.let { ErrorBanner(it) }
    }
    ConsultFooter {
        TtPrimaryButton(
            stringResource(if (demo) R.string.send_request_sim else R.string.continue_to_payment_cap),
            onClick = { keyboard?.hide(); vm.submit() },
            loading = s.submitting,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun BookingSummaryCard(c: BookingContext, startAt: String?, endAt: String?, child: ChildProfileView?) {
    val (day, time) = bookingWhen(startAt, endAt)
    TtCard {
        KvRow(stringResource(R.string.kv_teacher), c.teacher.name)
        KvRow(stringResource(R.string.kv_service), c.service.title)
        KvRow(stringResource(R.string.kv_time), "$day\n$time")
        if (child != null) KvRow(stringResource(R.string.kv_for), childLabel(child).asString())
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        KvRow(stringResource(R.string.total_label), formatRupiah(c.service.price), emphasized = true)
    }
}

@Composable
private fun ColumnScope.DoneStep(
    c: BookingContext,
    s: BookingFlowState,
    demo: Boolean,
    reschedule: Boolean,
    onOpenSchedule: () -> Unit,
    onHome: () -> Unit,
) {
    val m = s.result
    val tc = TtTheme.colors
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = TtSpacing.s5, vertical = TtSpacing.s2),
        verticalArrangement = Arrangement.spacedBy(TtSpacing.s3),
    ) {
        val (title, body) = when {
            reschedule && demo -> stringResource(R.string.done_resched_sim_title) to stringResource(R.string.done_resched_sim_body)
            reschedule -> stringResource(R.string.booking_changed) to stringResource(R.string.done_resched_body)
            else -> stringResource(R.string.done_waiting_title) to stringResource(R.string.done_waiting_body)
        }
        Surface(
            shape = MaterialTheme.shapes.large,
            color = if (demo) tc.warningContainer else tc.successContainer,
            contentColor = if (demo) tc.onWarningContainer else tc.onSuccessContainer,
            modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        ) {
            Column(Modifier.padding(TtSpacing.s5), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(title, style = TtTypeA.panelTitle, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
                Spacer(Modifier.height(TtSpacing.s1))
                Text(body, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            }
        }
        if (m != null && m.showSimulationLabel) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TtSimulatedTag()
                m.booking.orderId?.takeIf { it.isNotBlank() }?.let {
                    Spacer(Modifier.width(TtSpacing.s2))
                    Text(stringResource(R.string.code_label, it), style = MaterialTheme.typography.bodySmall, color = tc.mutedText)
                }
            }
        }
        BookingSummaryCard(c, m?.booking?.startAt ?: s.selected?.startAt, m?.booking?.endAt ?: s.selected?.endAt, s.child.takeIf { !reschedule })
        m?.booking?.topicNote?.takeIf { it.isNotBlank() }?.let { Text(stringResource(R.string.topic_value, it), style = MaterialTheme.typography.bodyMedium) }
    }
    ConsultFooter {
        TtPrimaryButton(stringResource(if (reschedule) R.string.back_to_schedule else R.string.view_in_schedule), onClick = onOpenSchedule, modifier = Modifier.fillMaxWidth())
        if (!reschedule) TtSecondaryButton(stringResource(R.string.back_to_home), onClick = onHome, modifier = Modifier.fillMaxWidth())
    }
}

// ================================================================ A-15 / A-16 Jadwal Saya

@Composable
fun MyBookingsScreen(
    container: AppContainer,
    onBack: () -> Unit,
    navigate: (String) -> Unit,
    onFindTeacher: () -> Unit = { navigate(Routes.CONSULT) },
) {
    val port = remember(container) { ContainerConsultationPort(container) }
    val vm = viewModel(key = "schedule") { ScheduleViewModel(port) }
    val s by vm.state.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(R.string.account_my_bookings), onBack = onBack)
        TtSegmented(
            ScheduleView.entries.map { stringResource(it.label) }, s.view.ordinal, onSelect = { vm.setView(ScheduleView.entries[it]) },
            groupLabel = stringResource(R.string.view_mode_a11y), modifier = Modifier.padding(horizontal = TtSpacing.s5),
        )
        when {
            s.loading && s.items.isEmpty() -> SkeletonList()
            s.loadError != null -> s.loadError?.let { ErrorView(it.message.asString(), it.offline, { vm.load() }) }
            else -> {
                Column(Modifier.padding(horizontal = TtSpacing.s5), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                    if (s.partialError || s.message != null) Spacer(Modifier.height(TtSpacing.s2))
                    if (s.partialError) {
                        TtBanner(stringResource(R.string.schedule_partial_error), BadgeTone.WARNING, actionLabel = stringResource(R.string.action_retry), onAction = { vm.load() }, live = true)
                    }
                    s.message?.let { TtBanner(it.text.asString(), if (it.error) BadgeTone.ERROR else BadgeTone.SUCCESS, actionLabel = stringResource(R.string.action_close), onAction = vm::clearMessage, live = true) }
                }
                when (s.view) {
                    ScheduleView.CALENDAR -> CalendarView(s, vm, navigate, onFindTeacher)
                    ScheduleView.LIST -> ListView(s, vm, navigate, onFindTeacher)
                }
            }
        }
    }
    s.cancelTarget?.let { target ->
        ReasonDialog(
            stringResource(R.string.cancel_consultation_title),
            stringResource(if (vm.demoEnabled || target.isSimulated) R.string.cancel_sim_body else R.string.cancel_refund_body),
            s.busy,
            errorText = s.cancelError?.asString(),
            onDismiss = vm::dismissCancel,
        ) { vm.confirmCancel(it) }
    }
}

@Composable
private fun ColumnScope.CalendarView(s: ScheduleState, vm: ScheduleViewModel, navigate: (String) -> Unit, onFindTeacher: () -> Unit) {
    val byDate = remember(s.items) { DemoFilters.bookingsByDate(s.items, JAKARTA) }
    val today = vm.today()
    val cells = remember(s.month) { monthCells(s.month) }
    val events = byDate[s.selectedDate].orEmpty()
    LazyColumn(
        Modifier.weight(1f),
        contentPadding = PaddingValues(start = TtSpacing.s5, end = TtSpacing.s5, top = TtSpacing.s2, bottom = TtSpacing.s5),
        verticalArrangement = Arrangement.spacedBy(TtSpacing.s2),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = vm::prevMonth) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.month_prev)) }
                Text(
                    monthTitle(s.month), style = TtTypeA.tileTitle, textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).semantics { heading(); liveRegion = LiveRegionMode.Polite },
                )
                IconButton(onClick = vm::nextMonth) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.month_next)) }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().clearAndSetSemantics { }) {
                java.time.DayOfWeek.entries.map { it.getDisplayName(java.time.format.TextStyle.SHORT, id.temantumbuh.app.domain.AppLocale.locale) }.forEach {
                    Text(it, style = MaterialTheme.typography.labelMedium, color = TtTheme.colors.mutedText, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                }
            }
        }
        item {
            val monthLabel = monthTitle(s.month)
            Column(Modifier.selectableGroup().semantics { contentDescription = monthLabel }, verticalArrangement = Arrangement.spacedBy(TtSpacing.s1 / 2)) {
                cells.chunked(7).forEach { week ->
                    Row(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s1 / 2)) {
                        week.forEach { d ->
                            Box(Modifier.weight(1f)) {
                                if (d != null) CalendarDay(d, byDate[d].orEmpty(), selected = d == s.selectedDate, today = today) { vm.selectDate(d) }
                            }
                        }
                    }
                }
            }
        }
        item { CalendarLegend() }
        item {
            Text(
                calendarDayTitle(s.selectedDate), style = TtTypeA.rowTitle,
                modifier = Modifier.padding(top = TtSpacing.s3).semantics { heading() },
            )
        }
        if (events.isEmpty()) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(TtBorderWidth.hairline, TtTheme.colors.borderStrong),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(start = TtSpacing.s4, end = TtSpacing.s1), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.no_consultation_on_date), style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText, modifier = Modifier.weight(1f))
                        TtTextButton(stringResource(R.string.find_teacher), onClick = onFindTeacher)
                    }
                }
            }
        } else {
            items(events, key = { it.booking.id }) { m -> CalendarEventRow(m) { navigate(Routes.booking(m.booking.id)) } }
        }
    }
}

@Composable
private fun CalendarDay(date: LocalDate, events: List<MergedBooking>, selected: Boolean, today: LocalDate, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val c = TtTheme.colors
    val isToday = date == today
    val dayA11y = calendarDayA11y(date, events.size, today).asString()
    val state = stringResource(if (selected) R.string.a11y_selected else R.string.a11y_not_selected)
    Surface(
        selected = selected,
        onClick = onClick,
        shape = MaterialTheme.shapes.small,
        color = if (selected) cs.primary else Color.Transparent,
        contentColor = if (selected) cs.onPrimary else cs.onSurface,
        border = if (isToday && !selected) BorderStroke(TtBorderWidth.strong, cs.primary) else null,
        modifier = Modifier.fillMaxWidth().semantics {
            role = Role.Button
            contentDescription = dayA11y
            stateDescription = state
        },
    ) {
        Column(
            Modifier.clearAndSetSemantics { }.heightIn(min = TtSize.minTouch).padding(vertical = TtSpacing.s1),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (isToday || selected) FontWeight.ExtraBold else FontWeight.SemiBold))
            Row(Modifier.heightIn(min = TtSpacing.s2), horizontalArrangement = Arrangement.spacedBy(TtSpacing.s1 / 2), verticalAlignment = Alignment.CenterVertically) {
                events.take(3).forEach { m ->
                    val color = if (selected) cs.onPrimary else markerColorOf(dayMarker(m.booking.status), c, cs)
                    Box(Modifier.size(TtSpacing.s1 + TtSpacing.s1 / 2).background(color, TtPillShape))
                }
            }
        }
    }
}

@Composable
private fun CalendarLegend() {
    val c = TtTheme.colors
    val cs = MaterialTheme.colorScheme
    FlowRow(
        Modifier.padding(top = TtSpacing.s1),
        horizontalArrangement = Arrangement.spacedBy(TtSpacing.s3),
        verticalArrangement = Arrangement.spacedBy(TtSpacing.s1),
    ) {
        listOf(
            DayMarker.CONFIRMED to stringResource(R.string.legend_confirmed),
            DayMarker.WAITING to stringResource(R.string.booking_status_waiting),
            DayMarker.INACTIVE to stringResource(R.string.legend_inactive),
        ).forEach { (marker, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(TtSpacing.s2).background(markerColorOf(marker, c, cs), TtPillShape))
                Spacer(Modifier.width(TtSpacing.s1))
                Text(label, style = MaterialTheme.typography.bodySmall, color = c.mutedText)
            }
        }
    }
}

@Composable
private fun CalendarEventRow(m: MergedBooking, onClick: () -> Unit) {
    val b = m.booking
    val markerColor = markerColorOf(dayMarker(b.status), TtTheme.colors, MaterialTheme.colorScheme)
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(TtBorderWidth.hairline, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.height(IntrinsicSize.Min).heightIn(min = TtSize.listItemMin).padding(horizontal = TtSpacing.s4, vertical = TtSpacing.s3)) {
            Box(Modifier.width(TtSpacing.s1).fillMaxHeight().background(markerColor, TtPillShape))
            Spacer(Modifier.width(TtSpacing.s3))
            Column(Modifier.weight(1f)) {
                Text(b.service?.title ?: stringResource(R.string.order_type_consultation), style = TtTypeA.rowTitle)
                Text(
                    listOfNotNull(timeRange(b.startAt, b.endAt), b.teacher?.name).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText,
                )
            }
            Spacer(Modifier.width(TtSpacing.s2))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                TtStatusTag(bookingStatusText(b.status).asString(), statusTone(b.status))
                if (m.showSimulationLabel) TtSimulatedTag()
            }
        }
    }
}

@Composable
private fun ColumnScope.ListView(s: ScheduleState, vm: ScheduleViewModel, navigate: (String) -> Unit, onFindTeacher: () -> Unit) {
    val now = vm.nowMillis()
    val today = vm.today()
    val counts = remember(s.items, now / 60_000) { scheduleCounts(s.items, now) }
    val rows = remember(s.items, s.tab, s.filters) { visibleSchedule(s.items, s.tab, s.filters, today, now) }
    val tabs = ScheduleTab.entries
    TtTabRow(tabs.map { stringResource(R.string.tab_with_count, stringResource(it.label), counts[it] ?: 0) }, tabs.indexOf(s.tab), { vm.setTab(tabs[it]) }, Modifier.padding(top = TtSpacing.s2))
    Row(
        Modifier.fillMaxWidth().padding(horizontal = TtSpacing.s5, vertical = TtSpacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2),
    ) {
        val active = s.filters.activeCount
        TtFilterChip(if (active > 0) stringResource(R.string.filter_button_count, active) else stringResource(R.string.filter_button), selected = s.filtersOpen || active > 0, onClick = vm::toggleFilters)
        Spacer(Modifier.weight(1f))
        val sortOptions = if (s.tab == ScheduleTab.UPCOMING) {
            listOf(TtOption(DateSort.OLDEST_FIRST, stringResource(R.string.sort_nearest_first)), TtOption(DateSort.NEWEST_FIRST, stringResource(R.string.sort_farthest_first)))
        } else {
            listOf(TtOption(DateSort.NEWEST_FIRST, stringResource(R.string.sort_newest_first)), TtOption(DateSort.OLDEST_FIRST, stringResource(R.string.sort_oldest_first)))
        }
        TtSortMenu(sortOptions, selected = s.filters.sort ?: defaultSort(s.tab), onSelect = vm::setSort)
    }
    LazyColumn(
        Modifier.weight(1f),
        contentPadding = PaddingValues(start = TtSpacing.s5, end = TtSpacing.s5, bottom = TtSpacing.s5),
        verticalArrangement = Arrangement.spacedBy(TtSpacing.s3),
    ) {
        if (s.filtersOpen) item { SchedulePanel(s, vm, today) }
        if (rows.isEmpty()) {
            item {
                val filtered = s.filters.activeCount > 0
                EmptyView(
                    scheduleEmptyTitle(s.tab, filtered).asString(),
                    description = stringResource(if (filtered) R.string.schedule_empty_filtered_body else R.string.schedule_empty_body),
                    actionLabel = stringResource(if (filtered) R.string.filter_clear else R.string.find_teacher),
                    onAction = if (filtered) vm::clearFilters else onFindTeacher,
                    icon = Icons.Filled.DateRange,
                )
            }
        } else {
            items(rows, key = { it.booking.id }) { m ->
                BookingListRow(
                    m, expanded = s.expandedId == m.booking.id, upcomingTab = s.tab == ScheduleTab.UPCOMING, nowMillis = now,
                    onToggle = { vm.toggleExpanded(m.booking.id) },
                    onDetail = { navigate(Routes.booking(m.booking.id)) },
                    onReschedule = { navigate(Routes.reschedule(m.booking.id)) },
                    onCancel = { vm.openCancel(m) },
                    // TT-031: the in-app chat (server only; not in demo mode, never for a simulated booking).
                    onChat = if (!vm.demoEnabled && !m.isSimulated && m.booking.status == "CONFIRMED") {
                        { navigate(Routes.consultationChat(m.booking.id)) }
                    } else null,
                )
            }
        }
    }
}

/** Filters of the list: teacher/service text, child, simulated only, date range. */
@Composable
private fun SchedulePanel(s: ScheduleState, vm: ScheduleViewModel, today: LocalDate) {
    TtRowGroup {
        Column(Modifier.padding(TtSpacing.s4), verticalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
            TtSearchField(s.filters.query, vm::setQuery, stringResource(R.string.schedule_search))
            if (s.children.isNotEmpty()) {
                TtSectionLabel(stringResource(R.string.filter_child))
                FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                    TtFilterChip(stringResource(R.string.filter_all), selected = s.filters.childProfileId == null, onClick = { vm.setChild(null) })
                    s.children.forEach { ch ->
                        TtFilterChip(ch.profile.nickname, selected = s.filters.childProfileId == ch.profile.id, onClick = { vm.setChild(ch.profile.id) })
                    }
                }
            }
            if (vm.demoEnabled) TtFilterChip(stringResource(R.string.filter_simulated_only), selected = s.filters.simulatedOnly, onClick = vm::toggleSimulatedOnly)
            TtSectionLabel(stringResource(R.string.filter_date))
            BookingDateRangeBar(s.filters.range, s.tab, today, vm::setRange)
            if (s.filters.activeCount > 0) TtTextButton(stringResource(R.string.filter_clear), onClick = vm::clearFilters)
        }
    }
}

/**
 * Date range of the schedule: the shared presets (look ahead on "Mendatang", back on the other tabs, see
 * [bookingRange]) plus a custom from–to. The shared picker blocks dates after its `today`, so it gets a date
 * one year ahead here (upcoming consultations are in the future).
 */
@Composable
private fun BookingDateRangeBar(selection: DateRangeSelection, tab: ScheduleTab, today: LocalDate, onChange: (DateRangeSelection) -> Unit) {
    var picker by remember { mutableStateOf(false) }
    val resolved = bookingRange(selection, tab, today)
    Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
        TtSegmented(
            DATE_PRESET_LABELS.map { stringResource(it.second) },
            DATE_PRESET_LABELS.indexOfFirst { it.first == selection.preset },
            onSelect = { onChange(DateRangeSelection(DATE_PRESET_LABELS[it].first)) },
            groupLabel = stringResource(R.string.date_range_group),
        )
        TtFilterChip(
            if (selection.preset == DatePreset.CUSTOM) dateRangeText(resolved).asString() else stringResource(R.string.date_pick),
            selected = selection.preset == DatePreset.CUSTOM, onClick = { picker = true }, leadingIcon = true,
        )
        Text(stringResource(R.string.range_label, dateRangeText(resolved).asString()), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
    }
    if (picker) {
        TtDateRangePickerDialog(
            initial = resolved,
            today = today.plusYears(1),
            onConfirm = { from, to -> picker = false; onChange(DateRangeSelection.custom(from, to)) },
            onDismiss = { picker = false },
        )
    }
}

@Composable
private fun BookingListRow(
    m: MergedBooking,
    expanded: Boolean,
    upcomingTab: Boolean,
    nowMillis: Long,
    onToggle: () -> Unit,
    onDetail: () -> Unit,
    onReschedule: () -> Unit,
    onCancel: () -> Unit,
    onChat: (() -> Unit)? = null,
) {
    val b = m.booking
    val cs = MaterialTheme.colorScheme
    val (dow, day, mon) = dateBlock(b.startAt)
    val expandState = stringResource(if (expanded) R.string.state_expanded else R.string.state_collapsed)
    Surface(
        shape = MaterialTheme.shapes.large,
        color = cs.surface,
        border = if (expanded) BorderStroke(TtBorderWidth.strong, cs.primary) else BorderStroke(TtBorderWidth.hairline, cs.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth()
                    .clickable(role = Role.Button, onClickLabel = stringResource(if (expanded) R.string.details_close else R.string.details_open), onClick = onToggle)
                    .semantics { stateDescription = expandState }
                    .heightIn(min = TtSize.listItemLarge)
                    .padding(TtSpacing.s4),
                verticalAlignment = Alignment.Top,
            ) {
                Column(Modifier.widthIn(min = TtSize.avatar), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(dow, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold), color = cs.primary)
                    Text(day, style = TtTypeA.dateNumber)
                    Text(mon, style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
                }
                Spacer(Modifier.width(TtSpacing.s3))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                    Text(b.service?.title ?: stringResource(R.string.order_type_consultation), style = TtTypeA.rowTitle)
                    Text(
                        listOfNotNull(timeRange(b.startAt, b.endAt), b.teacher?.name).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText,
                    )
                    BookingTags(m)
                }
                Icon(if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = TtTheme.colors.mutedText)
            }
            if (expanded) {
                Column(
                    Modifier.fillMaxWidth().background(cs.secondaryContainer).padding(TtSpacing.s4),
                    verticalArrangement = Arrangement.spacedBy(TtSpacing.s2),
                ) {
                    Text(stringResource(R.string.topic_or_dash, b.topicNote?.takeIf { it.isNotBlank() } ?: "-"), style = MaterialTheme.typography.bodyMedium, color = cs.onSecondaryContainer)
                    rescheduledFromText(m.rescheduledFrom)?.let { Text(it.asString(), style = MaterialTheme.typography.bodySmall, color = cs.onSecondaryContainer) }
                    bookingNote(m)?.let { Text(it.asString(), style = MaterialTheme.typography.bodySmall, color = cs.onSecondaryContainer) }
                    if (upcomingTab && onChat != null) {
                        TtPrimaryButton(stringResource(R.string.chat_open), onClick = onChat, modifier = Modifier.fillMaxWidth())
                    }
                    if (upcomingTab) {
                        val canMove = canRescheduleBooking(b, nowMillis)
                        val canCancel = canCancelBooking(b, nowMillis)
                        if (canMove || canCancel) {
                            Row(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                                if (canMove) TtSecondaryButton(stringResource(R.string.reschedule_button), onClick = onReschedule, modifier = Modifier.weight(1f))
                                if (canCancel) TtButton(stringResource(R.string.cancel_button), onClick = onCancel, variant = TtButtonVariant.DESTRUCTIVE, modifier = Modifier.weight(1f))
                            }
                        } else if (DemoBookingRules.isActive(b.status)) {
                            Text(CHANGE_RULE_TEXT.asString(), style = MaterialTheme.typography.bodySmall, color = cs.onSecondaryContainer)
                        }
                    }
                    TtTextButton(stringResource(R.string.view_detail), onClick = onDetail)
                }
            }
        }
    }
}

// ================================================================ booking detail

@Composable
fun BookingDetailScreen(container: AppContainer, bookingId: String, onBack: () -> Unit, navigate: (String) -> Unit) {
    if (container.demo.enabled) {
        DemoBookingDetailScreen(remember(container) { ContainerConsultationPort(container) }, bookingId, onBack, navigate)
    } else {
        ServerBookingDetailScreen(container, bookingId, onBack, navigate)
    }
}

/**
 * Demo mode (ADR 0017): a local `SIM-BK-` booking, or a server booking with its local overlay. Read with GET
 * only; cancel and reschedule are simulated on the device; payment and review are not offered.
 */
@Composable
private fun DemoBookingDetailScreen(port: ConsultationPort, bookingId: String, onBack: () -> Unit, navigate: (String) -> Unit) {
    val vm = viewModel(key = "demo-booking-$bookingId") { DemoBookingDetailViewModel(port, bookingId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    var cancelOpen by rememberSaveable { mutableStateOf(false) }
    val children by produceState(emptyList<ChildProfileView>(), port) { value = port.children() }

    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(R.string.consult_detail_title), onBack = onBack)
        when (val st = state) {
            UiState.Loading -> SkeletonList(count = 2)
            is UiState.Error -> ErrorView(st.message.asString(), st.offline, vm::retry)
            is UiState.Success -> {
                val m = st.data
                val b = m.booking
                val now = vm.nowMillis()
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = TtSpacing.s5, vertical = TtSpacing.s2),
                    verticalArrangement = Arrangement.spacedBy(TtSpacing.s3),
                ) {
                    TtDemoBanner()
                    TtCard {
                        Text(b.service?.title ?: stringResource(R.string.order_type_consultation), style = TtTypeA.panelTitle, modifier = Modifier.semantics { heading() })
                        Spacer(Modifier.height(TtSpacing.s2))
                        BookingTags(m)
                        Spacer(Modifier.height(TtSpacing.s2))
                        DetailLine(stringResource(R.string.kv_teacher), b.teacher?.name.orEmpty())
                        DetailLine(stringResource(R.string.kv_time), "${formatDateTime(b.startAt)} – ${formatTime(b.endAt)}")
                        rescheduledFromText(m.rescheduledFrom)?.let { DetailLine(stringResource(R.string.kv_change), it.asString()) }
                        children.firstOrNull { it.profile.id == m.childProfileId }?.let { DetailLine(stringResource(R.string.kv_for), childLabel(it).asString()) }
                        b.topicNote?.takeIf { it.isNotBlank() }?.let { DetailLine(stringResource(R.string.kv_topic), it) }
                        b.cancelReason?.takeIf { it.isNotBlank() }?.let { DetailLine(stringResource(R.string.kv_cancel_reason), it) }
                        if (m.isSimulated) b.orderId?.takeIf { it.isNotBlank() }?.let { DetailLine(stringResource(R.string.kv_sim_code), it) }
                    }
                    bookingNote(m)?.let { Text(it.asString(), style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText) }
                    message?.let { if (it.error) ErrorBanner(it.text) else TtBanner(it.text.asString(), BadgeTone.SUCCESS, live = true) }
                    if (!m.isSimulated && b.status == "PENDING_PAYMENT") {
                        TtBanner(stringResource(R.string.payment_not_in_demo), BadgeTone.INFO)
                    }
                    // TT-031: the in-app chat talks to the server, so it is not available in demo mode.
                    if (!m.isSimulated && b.status == "CONFIRMED") {
                        TtBanner(stringResource(R.string.chat_demo_body), BadgeTone.INFO)
                    }
                    val canMove = canRescheduleBooking(b, now)
                    val canCancel = canCancelBooking(b, now)
                    if (canMove) TtSecondaryButton(stringResource(R.string.reschedule_sim), onClick = { vm.clearMessage(); navigate(Routes.reschedule(b.id)) }, enabled = !busy, modifier = Modifier.fillMaxWidth())
                    if (canCancel) TtButton(stringResource(R.string.cancel_sim), onClick = { vm.clearMessage(); cancelOpen = true }, variant = TtButtonVariant.TEXT, enabled = !busy, modifier = Modifier.fillMaxWidth())
                    if (!canMove && !canCancel && DemoBookingRules.isActive(b.status)) {
                        Text(CHANGE_RULE_TEXT.asString(), color = TtTheme.colors.mutedText, style = MaterialTheme.typography.bodySmall)
                    }
                    if (b.status == "COMPLETED") {
                        val r = b.review
                        if (r != null) {
                            TtCard {
                                Text(stringResource(R.string.your_review), style = MaterialTheme.typography.titleMedium)
                                RatingStars(r.rating, size = TtIconSize.lg)
                                r.comment?.takeIf { it.isNotBlank() }?.let { Text(it) }
                            }
                        } else {
                            Text(stringResource(R.string.review_not_in_demo), color = TtTheme.colors.mutedText, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
    if (cancelOpen) {
        ReasonDialog(
            stringResource(R.string.cancel_consultation_title), stringResource(R.string.cancel_sim_body), busy,
            errorText = message?.takeIf { it.error }?.text?.asString(),
            onDismiss = { cancelOpen = false },
        ) { vm.cancel(it) { cancelOpen = false } }
    }
}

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

@Composable
private fun SlotPicker(vm: SlotPickerViewModel, selected: Slot?, onSelect: (Slot) -> Unit) {
    val loadingTimes = stringResource(R.string.loading_schedule)
    val day by vm.day.collectAsStateWithLifecycle()
    val slots by vm.slots.collectAsStateWithLifecycle()
    Text(stringResource(R.string.pick_day), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
    Spacer(Modifier.height(TtSpacing.s2))
    LazyRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
        items(vm.days) { d -> TtChoiceChip(formatDay(d), selected = d == day, onClick = { vm.selectDay(d) }) }
    }
    Spacer(Modifier.height(TtSpacing.s4))
    Text(stringResource(R.string.pick_time_wib), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
    Spacer(Modifier.height(TtSpacing.s2))
    when (val s = slots) {
        UiState.Loading -> Box(Modifier.fillMaxWidth().semantics { contentDescription = loadingTimes }) { SkeletonBlock(Modifier.fillMaxWidth(), height = TtSize.chipHeight) }
        is UiState.Error -> TtBanner(s.message.asString(), BadgeTone.ERROR, actionLabel = stringResource(R.string.action_retry), onAction = vm::load, live = true)
        is UiState.Success -> if (s.data.isEmpty()) {
            TtBanner(stringResource(R.string.no_free_slots_day), BadgeTone.NEUTRAL, live = true)
        } else {
            FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                s.data.forEach { slot ->
                    TtChoiceChip("${formatTime(slot.startAt)}–${formatTime(slot.endAt)}", selected = selected == slot, onClick = { onSelect(slot) })
                }
            }
        }
    }
}

/** Narrow port of the booking calls used by [BookingDetailViewModel] (unit-testable with a fake). */
interface BookingDetailSource {
    suspend fun booking(id: String): Result<Booking>
    suspend fun cancel(id: String, reason: String): Result<*>
    suspend fun reschedule(id: String, startAt: String): Result<*>
    suspend fun review(id: String, rating: Int, comment: String): Result<*>
    /** True when the booking has chat sessions (`GET /bookings/{id}/sessions`); TT-031 review M2. */
    suspend fun hasChatSessions(id: String): Boolean = false
}

/** Chat entry on the booking detail (TT-031): the room for CONFIRMED, read-only history otherwise (review M2). */
enum class ChatEntry { ROOM, HISTORY, NONE }

/** COMPLETED and NO_SHOW always offer the history; any other status only when the booking has sessions. */
fun chatEntry(status: String, hasSessions: Boolean): ChatEntry = when {
    status == "CONFIRMED" -> ChatEntry.ROOM
    status == "COMPLETED" || status == "NO_SHOW" -> ChatEntry.HISTORY
    hasSessions -> ChatEntry.HISTORY
    else -> ChatEntry.NONE
}

class ConsultationBookingSource(
    private val repo: ConsultationRepository,
    private val sessions: ConsultationSessionRepository? = null,
) : BookingDetailSource {
    override suspend fun hasChatSessions(id: String) = sessions?.sessions(id)?.getOrNull()?.isNotEmpty() == true
    override suspend fun booking(id: String) = repo.booking(id)
    override suspend fun cancel(id: String, reason: String) = repo.cancel(id, reason)
    override suspend fun reschedule(id: String, startAt: String) = repo.reschedule(id, startAt)
    override suspend fun review(id: String, rating: Int, comment: String) = repo.review(id, rating, comment)
}

class BookingDetailViewModel(private val source: BookingDetailSource, private val id: String) : ViewModel() {
    /** Result of the last action; [error] decides the banner style (text always carries the meaning). */
    data class Message(val text: UiText, val error: Boolean)

    private val _state = MutableStateFlow<UiState<Booking>>(UiState.Loading)
    val state: StateFlow<UiState<Booking>> = _state
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy
    private val _message = MutableStateFlow<Message?>(null)
    val message: StateFlow<Message?> = _message

    private val _hasChatSessions = MutableStateFlow(false)
    /** The booking has chat sessions (checked only for statuses where it decides the "Riwayat chat" entry). */
    val hasChatSessions: StateFlow<Boolean> = _hasChatSessions

    init { load() }
    fun load() {
        viewModelScope.launch {
            val r = source.booking(id)
            _state.value = r.fold({ UiState.Success(it) }, { it.toErrorState() })
            val status = r.getOrNull()?.status ?: return@launch
            if (chatEntry(status, hasSessions = false) == ChatEntry.NONE && status != "PENDING_PAYMENT" && status != "WAITING_CONFIRMATION") {
                _hasChatSessions.value = source.hasChatSessions(id)
            }
        }
    }
    fun retry() { _state.value = UiState.Loading; load() }

    private fun act(block: suspend () -> Result<*>, ok: UiText, after: () -> Unit) {
        if (_busy.value) return
        _busy.value = true; _message.value = null
        viewModelScope.launch {
            block().fold({ _message.value = Message(ok, false); after(); load() }, { _message.value = Message(it.userMessage, true) })
            _busy.value = false
        }
    }
    fun cancel(reason: String, after: () -> Unit = {}) = act({ source.cancel(id, reason) }, UiText.res(R.string.consultation_cancelled), after)
    fun reschedule(startAt: String, after: () -> Unit = {}) = act({ source.reschedule(id, startAt) }, UiText.res(R.string.booking_changed_dot), after)
    fun review(rating: Int, comment: String, after: () -> Unit = {}) = act({ source.review(id, rating, comment) }, UiText.res(R.string.review_thanks), after)

    /**
     * Called when a cancel / review dialog or the reschedule panel opens: the result of an earlier
     * action must not show up inside the new dialog as if it belonged to it. Ignored while busy.
     */
    fun clearMessage() { if (!_busy.value) _message.value = null }
}

/** UX hint only: the backend enforces the ≥24h rule. */
fun canChangeBooking(b: Booking, now: Instant = Instant.now()): Boolean {
    val start = parseInstant(b.startAt) ?: return false
    return when (b.status) {
        "PENDING_PAYMENT" -> true
        "WAITING_CONFIRMATION", "CONFIRMED" -> ChronoUnit.HOURS.between(now, start) >= 48
        else -> false
    }
}

/**
 * Server booking detail (outside demo mode): pay, in-app consultation chat (TT-031, ADR 0019; never an external
 * link), reschedule, cancel, review.
 */
@Composable
private fun ServerBookingDetailScreen(container: AppContainer, bookingId: String, onBack: () -> Unit, navigate: (String) -> Unit) {
    val vm = viewModel(key = "booking-$bookingId") { BookingDetailViewModel(ConsultationBookingSource(container.consultationRepository, container.consultationSessionRepository), bookingId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val hasChatSessions by vm.hasChatSessions.collectAsStateWithLifecycle()
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    val openDialog: (String) -> Unit = { d -> vm.clearMessage(); dialog = d }

    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(R.string.consult_detail_title), onBack = onBack)
        when (val st = state) {
            UiState.Loading -> SkeletonList(count = 2)
            is UiState.Error -> ErrorView(st.message.asString(), st.offline, vm::retry)
            is UiState.Success -> {
                val b = st.data
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = TtSpacing.s5, vertical = TtSpacing.s2),
                    verticalArrangement = Arrangement.spacedBy(TtSpacing.s3),
                ) {
                    TtCard {
                        Text(b.service?.title ?: stringResource(R.string.order_type_consultation), style = TtTypeA.panelTitle, modifier = Modifier.semantics { heading() })
                        Spacer(Modifier.height(TtSpacing.s2))
                        TtStatusTag(bookingStatusText(b.status).asString(), statusTone(b.status))
                        Spacer(Modifier.height(TtSpacing.s2))
                        DetailLine(stringResource(R.string.kv_teacher), b.teacher?.name.orEmpty())
                        DetailLine(stringResource(R.string.kv_time), "${formatDateTime(b.startAt)} – ${formatTime(b.endAt)}")
                        b.topicNote?.takeIf { it.isNotBlank() }?.let { DetailLine(stringResource(R.string.kv_topic), it) }
                        b.cancelReason?.let { DetailLine(stringResource(R.string.kv_cancel_reason), it) }
                    }
                    if (b.status == "WAITING_CONFIRMATION") {
                        TtBanner(stringResource(R.string.booking_waiting_teacher_note), BadgeTone.WARNING)
                    } else if (b.status == "CONFIRMED") {
                        TtBanner(stringResource(R.string.booking_confirmed_note), BadgeTone.INFO)
                    }
                    if (b.status == "PENDING_PAYMENT") b.holdExpiresAt?.let {
                        TtBanner(stringResource(R.string.pay_before_keep, formatDateTime(it)), BadgeTone.WARNING)
                    }
                    message?.let { if (it.error) ErrorBanner(it.text) else TtBanner(it.text.asString(), BadgeTone.SUCCESS, live = true) }
                    if (b.status == "PENDING_PAYMENT") {
                        TtPrimaryButton(stringResource(R.string.pay), onClick = { navigate(Routes.checkout("CONSULTATION", b.id)) }, modifier = Modifier.fillMaxWidth())
                    }
                    when (chatEntry(b.status, hasChatSessions)) {
                        ChatEntry.ROOM -> {
                            TtCard {
                                Text(stringResource(R.string.chat_title), style = TtTypeA.rowTitle)
                                Spacer(Modifier.height(TtSpacing.s1))
                                Text(stringResource(R.string.chat_detail_note), style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText)
                                Spacer(Modifier.height(TtSpacing.s3))
                                TtPrimaryButton(stringResource(R.string.chat_open), onClick = { navigate(Routes.consultationChat(b.id)) }, modifier = Modifier.fillMaxWidth())
                            }
                        }
                        // Read-only past transcripts (ADR 0019, review M2); the chat screen offers no start here.
                        ChatEntry.HISTORY -> {
                            TtCard {
                                Text(stringResource(R.string.chat_history_entry), style = TtTypeA.rowTitle)
                                Spacer(Modifier.height(TtSpacing.s1))
                                Text(stringResource(R.string.chat_history_card_note), style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText)
                                Spacer(Modifier.height(TtSpacing.s3))
                                TtSecondaryButton(stringResource(R.string.chat_history_entry), onClick = { navigate(Routes.consultationChat(b.id)) }, modifier = Modifier.fillMaxWidth())
                            }
                        }
                        ChatEntry.NONE -> Unit
                    }
                    val notes = b.teacherNotes?.takeIf { it.isNotBlank() }
                    if (notes != null || b.status == "COMPLETED") {
                        TtCard {
                            Text(stringResource(R.string.teacher_notes_title), style = TtTypeA.rowTitle, modifier = Modifier.semantics { heading() })
                            Spacer(Modifier.height(TtSpacing.s1))
                            Text(
                                notes ?: stringResource(R.string.teacher_notes_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (notes != null) MaterialTheme.colorScheme.onSurface else TtTheme.colors.mutedText,
                            )
                        }
                    }
                    if (canChangeBooking(b)) {
                        if (b.status != "PENDING_PAYMENT") TtSecondaryButton(stringResource(R.string.reschedule_cap), onClick = { openDialog("reschedule") }, enabled = !busy, modifier = Modifier.fillMaxWidth())
                        TtButton(stringResource(R.string.cancel_consultation), onClick = { openDialog("cancel") }, variant = TtButtonVariant.TEXT, enabled = !busy, modifier = Modifier.fillMaxWidth())
                    } else if (b.status in setOf("WAITING_CONFIRMATION", "CONFIRMED")) {
                        Text(CHANGE_RULE_TEXT.asString(), color = TtTheme.colors.mutedText, style = MaterialTheme.typography.bodySmall)
                    }
                    if (b.status == "COMPLETED") {
                        val r = b.review
                        if (r != null) {
                            TtCard {
                                Text(stringResource(R.string.your_review), style = MaterialTheme.typography.titleMedium)
                                RatingStars(r.rating, size = TtIconSize.lg)
                                r.comment?.takeIf { it.isNotBlank() }?.let { Text(it) }
                            }
                        } else {
                            TtPrimaryButton(stringResource(R.string.give_review), onClick = { openDialog("review") }, enabled = !busy, modifier = Modifier.fillMaxWidth())
                        }
                    }
                    if (dialog == "reschedule") {
                        val svc = b.service; val t = b.teacher
                        if (svc != null && t != null) {
                            val picker = viewModel(key = "resched-${b.id}") { SlotPickerViewModel(container.catalogRepository, t.id, svc.id) }
                            var slot by remember { mutableStateOf<Slot?>(null) }
                            TtCard {
                                Text(stringResource(R.string.pick_new_time), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                                Spacer(Modifier.height(TtSpacing.s2))
                                SlotPicker(picker, slot) { slot = it }
                                Spacer(Modifier.height(TtSpacing.s3))
                                Row(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                                    TtTextButton(stringResource(R.string.action_cancel), onClick = { dialog = null }, enabled = !busy)
                                    TtPrimaryButton(stringResource(R.string.save_time), onClick = { slot?.let { vm.reschedule(it.startAt) { dialog = null } } }, enabled = slot != null, loading = busy)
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
            stringResource(R.string.cancel_consultation_title), stringResource(R.string.cancel_refund_body), busy,
            errorText = message?.takeIf { it.error }?.text?.asString(),
            onDismiss = { dialog = null },
        ) { vm.cancel(it) { dialog = null } }
        "review" -> ReviewDialog(busy, errorText = message?.takeIf { it.error }?.text?.asString(), onDismiss = { dialog = null }) { rating, comment -> vm.review(rating, comment) { dialog = null } }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Column(Modifier.padding(vertical = TtSpacing.s1).semantics(mergeDescendants = true) { }) {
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
        title = title, body = body, confirmLabel = stringResource(R.string.yes_cancel), dismissLabel = stringResource(R.string.action_back),
        onConfirm = { onConfirm(reason.trim()) }, onDismiss = onDismiss,
        destructive = true, confirmLoading = loading, confirmEnabled = valid,
    ) {
        // Errors are shown inside the dialog: a banner on the screen behind a modal is not visible.
        errorText?.let { ErrorBanner(it) }
        TtTextField(
            reason, { if (it.length <= REASON_MAX_LENGTH) reason = it }, stringResource(R.string.cancel_reason_label), required = true, singleLine = false, minLines = 2,
            helper = stringResource(R.string.cancel_reason_helper, REASON_MIN_LENGTH, reason.trim().length, REASON_MAX_LENGTH),
            imeAction = ImeAction.Done, keyboardActions = KeyboardActions(onDone = { if (valid && !loading) onConfirm(reason.trim()) }),
        )
    }
}

@Composable
private fun ReviewDialog(loading: Boolean, onDismiss: () -> Unit, errorText: String? = null, onSubmit: (Int, String) -> Unit) {
    var rating by rememberSaveable { mutableIntStateOf(5) }
    var comment by rememberSaveable { mutableStateOf("") }
    TtConfirmDialog(
        title = stringResource(R.string.review_title), body = stringResource(R.string.review_body), confirmLabel = stringResource(R.string.review_send),
        onConfirm = { onSubmit(rating, comment) }, onDismiss = onDismiss, confirmLoading = loading, confirmEnabled = rating in 1..5,
    ) {
        errorText?.let { ErrorBanner(it) }
        TtStarRatingInput(rating, { rating = it })
        TtTextField(comment, { comment = it }, stringResource(R.string.review_comment), singleLine = false, minLines = 2, imeAction = ImeAction.Default)
    }
}

private const val REASON_MIN_LENGTH = 3
private const val REASON_MAX_LENGTH = 1000
