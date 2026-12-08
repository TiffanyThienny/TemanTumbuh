package id.temantumbuh.app.data.demo

import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.data.repository.CommerceRepository
import id.temantumbuh.app.data.repository.ConsultationRepository
import id.temantumbuh.app.data.repository.LearningRepository
import id.temantumbuh.app.domain.model.Booking
import id.temantumbuh.app.domain.model.LearningSession
import id.temantumbuh.app.domain.model.LibraryItem
import id.temantumbuh.app.domain.model.Material
import id.temantumbuh.app.domain.model.Order
import id.temantumbuh.app.domain.model.PartyRef
import id.temantumbuh.app.domain.model.Plan
import id.temantumbuh.app.domain.model.Service
import id.temantumbuh.app.domain.model.Subscription
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

import id.temantumbuh.app.R
import id.temantumbuh.app.ui.common.UiText

/*
 * Hybrid layer for the UI slices (ADR 0017): server reads through the existing repositories, plus the local
 * simulated state from [DemoMode.store]. With demo mode disabled every read passes the server data through
 * unchanged and every simulate* call fails with DEMO_DISABLED.
 */

/** Wall clock and zone, injectable for tests. */
class DemoClock(val nowMillis: () -> Long = System::currentTimeMillis, val zone: ZoneId = ZoneId.systemDefault()) {
    fun today() = Instant.ofEpochMilli(nowMillis()).atZone(zone).toLocalDate()
    fun currentYear() = today().year
}

/** Server read contract the hybrid classes need (implemented over the existing repositories). */
interface DemoServerReads {
    suspend fun orders(): Result<List<Order>>
    suspend fun library(): Result<List<LibraryItem>>
    suspend fun currentSubscription(): Result<Subscription?>
    suspend fun bookings(scope: String): Result<List<Booking>>
    suspend fun booking(id: String): Result<Booking>
    suspend fun learningSessions(): Result<List<LearningSession>>
}

class RepositoryServerReads(
    private val commerce: CommerceRepository,
    private val consultation: ConsultationRepository,
    private val learning: LearningRepository,
) : DemoServerReads {
    override suspend fun orders() = commerce.myOrders()
    override suspend fun library() = commerce.library()
    override suspend fun currentSubscription() = commerce.currentSubscription()
    override suspend fun bookings(scope: String) = consultation.myBookings(scope)
    override suspend fun booking(id: String) = consultation.booking(id)
    override suspend fun learningSessions() = learning.allSessions()
}

private suspend fun <T> localCall(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: AppError) {
    Result.failure(e)
} catch (e: Throwable) {
    Result.failure(AppError.Unknown(e))
}

private fun DemoMode.activeStore(): DemoStore? = store?.takeIf { enabled }
private fun DemoMode.requireStore(): DemoStore = activeStore() ?: throw demoDisabled()

/** Entry point exposed by [id.temantumbuh.app.AppContainer]. */
class DemoServices(
    private val demo: DemoMode,
    server: DemoServerReads,
    clock: DemoClock = DemoClock(),
    /** Server child profiles used when demo mode is off (TT-030); null keeps profiles unavailable there. */
    childRemote: ChildProfileRemote? = null,
    childSelection: ChildSelectionStore? = null,
) {
    val enabled: Boolean get() = demo.enabled && demo.store != null

    /** Changes of the local store (0 forever when disabled). */
    val changes: StateFlow<Long> = demo.activeStore()?.changes ?: MutableStateFlow(0L)

    private val orderLock = Mutex()

    val commerce = DemoCommerce(demo, server, clock, orderLock)
    val library = DemoLibrary(demo, server)
    val bookings = DemoBookings(demo, server, clock, orderLock)
    val learning = DemoLearning(demo, server, clock)
    val children = ChildProfiles(demo, clock, childRemote, childSelection)

    /** "Reset data demo" (Akun): clears only `temantumbuh_demo.db` and reseeds the child profiles. */
    suspend fun reset(): Result<Unit> = localCall { demo.requireStore().reset() }
}

class DemoCommerce internal constructor(
    private val demo: DemoMode,
    private val server: DemoServerReads,
    private val clock: DemoClock,
    private val orderLock: Mutex,
) {
    /** `GET /me/orders` + simulated orders (tagged). */
    suspend fun orders(): Hybrid<MergedOrder> {
        val remote = server.orders()
        val local = demo.activeStore()?.orders().orEmpty()
        return Hybrid(DemoMerge.orders(remote.getOrDefault(emptyList()), local), remote.exceptionOrNull())
    }

    /** Server subscription wins; otherwise a running simulated monthly period. */
    suspend fun currentSubscription(): Result<MergedSubscription?> {
        val remote = server.currentSubscription()
        val local = demo.activeStore()?.orders().orEmpty()
        val merged = DemoMerge.subscription(remote.getOrNull(), local, clock.nowMillis())
        return if (merged == null && remote.isFailure) Result.failure(remote.exceptionOrNull()!!) else Result.success(merged)
    }

    /** Plan ids of the running simulated subscriptions (TT-040: the plan decides what they open). */
    suspend fun activeSimulatedPlanIds(): Set<String> {
        val now = clock.nowMillis()
        return demo.activeStore()?.orders().orEmpty().filter {
            it.type == SimOrderType.SUBSCRIPTION && (it.validFromMillis ?: Long.MIN_VALUE) <= now && (it.validUntilMillis ?: Long.MIN_VALUE) > now
        }.map { it.itemId }.toSet()
    }

    /** Access for a material loaded from `GET /materials/{id}` (server `access` wins). */
    suspend fun accessFor(material: Material): MaterialAccessView {
        val store = demo.activeStore()
        return DemoMerge.access(
            material,
            store?.entitlements().orEmpty(),
            store?.orders().orEmpty(),
            clock.nowMillis(),
        )
    }

    /**
     * [accessFor] for a whole list (marketplace overlay, TT-027 S3): one read of the local store instead of
     * one per material. Server `access` still wins per material.
     */
    suspend fun accessFor(materials: List<Material>): Map<String, MaterialAccessView> {
        val store = demo.activeStore()
        val entitlements = store?.entitlements().orEmpty()
        val orders = store?.orders().orEmpty()
        val now = clock.nowMillis()
        return materials.associate { it.id to DemoMerge.access(it, entitlements, orders, now) }
    }

    /** Local simulated purchase of one material: SIM order + local entitlement. Never contacts the server. */
    suspend fun simulatePurchase(material: Material): Result<MergedOrder> = localCall {
        val store = demo.requireStore()
        if (material.price <= 0) throw demoError("NOT_PURCHASABLE", UiText.res(R.string.demo_error_not_purchasable))
        orderLock.withLock {
            // Server `owned` means purchased (subscription access alone still allows a permanent purchase).
            if (material.access?.owned == true || store.entitlements().any { it.materialId == material.id }) {
                throw demoError("ALREADY_OWNED", UiText.res(R.string.demo_error_already_owned))
            }
            val now = clock.nowMillis()
            val order = SimOrder(
                code = SimOrderCodes.next(clock.today(), store.orders().map { it.code }),
                type = SimOrderType.MATERIAL,
                itemId = material.id,
                itemTitle = material.title,
                amount = material.price,
                createdAtMillis = now,
            )
            val entitlement = SimEntitlement(
                materialId = material.id,
                orderCode = order.code,
                title = material.title,
                teacherId = material.teacher?.id,
                teacherName = material.teacher?.name,
                coverUrl = material.coverUrl,
                materialType = material.materialType,
                grantedAtMillis = now,
            )
            store.insertOrder(order, entitlement)
            MergedOrder(order.toOrder(), isSimulated = true)
        }
    }

    /**
     * Local simulated monthly or yearly subscription (ADR 0024 amended by TT-042; manual renewal by repurchase). A
     * repurchase while a simulated period runs starts the new period when the current one ends.
     */
    suspend fun simulateSubscription(plan: Plan): Result<MergedOrder> = localCall {
        val store = demo.requireStore()
        if (plan.durationDays !in MONTHLY_DAYS && plan.durationDays !in YEARLY_DAYS) throw demoError("PLAN_NOT_AVAILABLE", UiText.res(R.string.demo_error_monthly_only))
        if (plan.price <= 0) throw demoError("PLAN_NOT_AVAILABLE", UiText.res(R.string.demo_error_plan_not_buyable))
        orderLock.withLock {
            val now = clock.nowMillis()
            val orders = store.orders()
            // TT-040: a renewal of the same plan stacks; another plan (other access) starts now.
            val start = maxOf(now, DemoMerge.activeSimulatedSubscription(orders.filter { it.itemId == plan.id }, now)?.validUntilMillis ?: now)
            val order = SimOrder(
                code = SimOrderCodes.next(clock.today(), orders.map { it.code }),
                type = SimOrderType.SUBSCRIPTION,
                itemId = plan.id,
                itemTitle = plan.name,
                amount = plan.price,
                createdAtMillis = now,
                validFromMillis = start,
                validUntilMillis = start + plan.durationDays * DAY_MILLIS,
            )
            store.insertOrder(order)
            MergedOrder(order.toOrder(), isSimulated = true)
        }
    }

    companion object {
        val MONTHLY_DAYS = 28..31
        /** TT-042: yearly plans are offered too (ADR 0024 amended). */
        val YEARLY_DAYS = 360..370
        const val DAY_MILLIS = 24L * 60 * 60 * 1000
    }
}

class DemoLibrary internal constructor(
    private val demo: DemoMode,
    private val server: DemoServerReads,
) {
    /** `GET /me/library` + materials owned through a simulated purchase (no server download). */
    suspend fun items(): Hybrid<MergedLibraryItem> {
        val remote = server.library()
        val local = demo.activeStore()?.entitlements().orEmpty()
        return Hybrid(DemoMerge.library(remote.getOrDefault(emptyList()), local), remote.exceptionOrNull())
    }
}

class DemoBookings internal constructor(
    private val demo: DemoMode,
    private val server: DemoServerReads,
    private val clock: DemoClock,
    private val orderLock: Mutex,
) {
    /** `GET /me/bookings?scope=upcoming|past` + local bookings in the same scope (by end time). */
    suspend fun bookings(scope: String): Hybrid<MergedBooking> {
        val remote = server.bookings(scope)
        val store = demo.activeStore()
        val now = clock.nowMillis()
        val local = store?.bookings().orEmpty().filter { b ->
            val upcoming = (parseInstant(b.endAt)?.toEpochMilli() ?: 0L) >= now
            if (scope == SCOPE_PAST) !upcoming else upcoming
        }
        val merged = DemoMerge.bookings(remote.getOrDefault(emptyList()), local, store?.overlays().orEmpty())
        return Hybrid(merged, remote.exceptionOrNull())
    }

    /** A local booking (id starts with `SIM-`) or a server booking with its local overlay. */
    suspend fun booking(id: String): Result<MergedBooking> {
        val store = demo.activeStore()
        if (isSimulatedBookingId(id)) {
            val local = store?.bookings()?.firstOrNull { it.id == id }
                ?: return Result.failure(demoError("NOT_FOUND", UiText.res(R.string.demo_error_booking_not_found)))
            return Result.success(local.toMerged())
        }
        return server.booking(id).map { b ->
            DemoMerge.applyOverlay(b, store?.overlays()?.firstOrNull { it.serverBookingId == id })
        }
    }

    /** Local simulated booking with a simulated CONSULTATION order; status WAITING_CONFIRMATION. */
    suspend fun simulateBooking(
        teacher: PartyRef,
        service: Service,
        startAt: Instant,
        note: String?,
        childProfileId: String?,
    ): Result<MergedBooking> = localCall {
        val store = demo.requireStore()
        val now = clock.nowMillis()
        if (startAt.toEpochMilli() <= now) throw demoError("SLOT_UNAVAILABLE", UiText.res(R.string.demo_error_slot_past))
        if (service.durationMinutes <= 0) throw demoError("VALIDATION_ERROR", UiText.res(R.string.demo_error_duration_invalid))
        val trimmedNote = note?.trim()?.takeIf { it.isNotEmpty() }
        if ((trimmedNote?.length ?: 0) > NOTE_MAX) {
            throw demoError("VALIDATION_ERROR", UiText.res(R.string.demo_error_note_max, NOTE_MAX), mapOf("topic_note" to UiText.res(R.string.error_max_chars, NOTE_MAX)))
        }
        val endAt = startAt.plusSeconds(service.durationMinutes * 60L)
        orderLock.withLock {
            val overlapping = store.bookings().any { b ->
                b.teacherId == teacher.id && DemoBookingRules.isActive(b.status) &&
                    overlaps(parseInstant(b.startAt), parseInstant(b.endAt), startAt, endAt)
            }
            if (overlapping) throw demoError("SLOT_UNAVAILABLE", UiText.res(R.string.demo_error_slot_overlap))
            val bookingId = SIM_BOOKING_PREFIX + UUID.randomUUID().toString().take(8)
            val order = SimOrder(
                code = SimOrderCodes.next(clock.today(), store.orders().map { it.code }),
                type = SimOrderType.BOOKING,
                itemId = bookingId,
                itemTitle = service.title,
                amount = service.price,
                createdAtMillis = now,
            )
            val booking = SimBooking(
                id = bookingId,
                teacherId = teacher.id,
                teacherName = teacher.name,
                teacherPhotoUrl = teacher.photoUrl,
                serviceId = service.id,
                serviceTitle = service.title,
                durationMinutes = service.durationMinutes,
                price = service.price,
                startAt = startAt.toString(),
                endAt = endAt.toString(),
                note = trimmedNote,
                childProfileId = childProfileId,
                orderCode = order.code,
                createdAtMillis = now,
            )
            store.upsertBooking(booking, order)
            booking.toMerged()
        }
    }

    /** Simulated cancel (local booking, or a local overlay on a server booking). Server rules mirrored. */
    suspend fun simulateCancel(booking: MergedBooking, reason: String): Result<MergedBooking> = localCall {
        val store = demo.requireStore()
        val now = clock.nowMillis()
        val reasonText = reason.trim()
        if (reasonText.isEmpty()) throw demoError("VALIDATION_ERROR", UiText.res(R.string.error_reason_required), mapOf("reason" to UiText.res(R.string.error_reason_required)))
        val shown = booking.booking
        if (!DemoBookingRules.canCancel(shown.status, shown.startAt, now)) {
            throw demoError("CANCEL_NOT_ALLOWED", UiText.res(R.string.demo_error_cancel_window))
        }
        if (booking.isSimulated) {
            val local = store.bookings().firstOrNull { it.id == shown.id }
                ?: throw demoError("NOT_FOUND", UiText.res(R.string.demo_error_booking_not_found))
            val updated = local.copy(status = SimBookingStatus.CANCELLED, cancelReason = reasonText)
            store.upsertBooking(updated)
            updated.toMerged()
        } else {
            val serverBooking = booking.server ?: shown
            val existing = store.overlays().firstOrNull { it.serverBookingId == serverBooking.id }
            val overlay = (existing ?: BookingOverlay(serverBookingId = serverBooking.id, updatedAtMillis = now))
                .copy(cancelled = true, reason = reasonText, updatedAtMillis = now)
            store.upsertOverlay(overlay)
            DemoMerge.applyOverlay(serverBooking, overlay)
        }
    }

    /** Simulated reschedule; keeps the duration. Server rules mirrored (24 h notice). */
    suspend fun simulateReschedule(booking: MergedBooking, newStart: Instant): Result<MergedBooking> = localCall {
        val store = demo.requireStore()
        val now = clock.nowMillis()
        val shown = booking.booking
        if (!DemoBookingRules.canReschedule(shown.status, shown.startAt, newStart.toEpochMilli(), now)) {
            throw demoError("RESCHEDULE_NOT_ALLOWED", UiText.res(R.string.demo_error_reschedule_window))
        }
        val oldStart = parseInstant(shown.startAt) ?: throw demoError("VALIDATION_ERROR", UiText.res(R.string.demo_error_time_invalid))
        val oldEnd = parseInstant(shown.endAt) ?: oldStart
        val newEnd = newStart.plusMillis(oldEnd.toEpochMilli() - oldStart.toEpochMilli())
        if (booking.isSimulated) {
            val local = store.bookings().firstOrNull { it.id == shown.id }
                ?: throw demoError("NOT_FOUND", UiText.res(R.string.demo_error_booking_not_found))
            val updated = local.copy(startAt = newStart.toString(), endAt = newEnd.toString(), rescheduledFrom = local.startAt)
            store.upsertBooking(updated)
            updated.toMerged()
        } else {
            val serverBooking = booking.server ?: shown
            val existing = store.overlays().firstOrNull { it.serverBookingId == serverBooking.id }
            val overlay = (existing ?: BookingOverlay(serverBookingId = serverBooking.id, updatedAtMillis = now)).copy(
                startAt = newStart.toString(),
                endAt = newEnd.toString(),
                rescheduledFrom = shown.startAt,
                updatedAtMillis = now,
            )
            store.upsertOverlay(overlay)
            DemoMerge.applyOverlay(serverBooking, overlay)
        }
    }

    private fun overlaps(aStart: Instant?, aEnd: Instant?, bStart: Instant, bEnd: Instant): Boolean {
        if (aStart == null || aEnd == null) return false
        return aStart.isBefore(bEnd) && bStart.isBefore(aEnd)
    }

    companion object {
        const val SCOPE_UPCOMING = "upcoming"
        const val SCOPE_PAST = "past"
        const val SIM_BOOKING_PREFIX = "SIM-BK-"
        const val NOTE_MAX = 500
        fun isSimulatedBookingId(id: String) = id.startsWith(SimOrderCodes.PREFIX)
    }
}

class DemoLearning internal constructor(
    private val demo: DemoMode,
    private val server: DemoServerReads,
    private val clock: DemoClock,
) {
    /** Local progress marks of one child profile (null = not linked to a profile). Empty when disabled. */
    suspend fun progress(childProfileId: String?): List<ProgressMark> =
        demo.activeStore()?.progress().orEmpty().filter { it.childProfileId == childProfileId }

    suspend fun categoryProgress(childProfileId: String?, categoryCode: String, total: Int): CategoryProgress =
        DemoMerge.categoryProgress(demo.activeStore()?.progress().orEmpty(), childProfileId, categoryCode, total)

    /** Stores local progress. DONE is never downgraded to IN_PROGRESS. */
    suspend fun markProgress(
        childProfileId: String?,
        categoryCode: String,
        contentKey: String,
        status: ProgressStatus,
    ): Result<ProgressMark> = localCall {
        val store = demo.requireStore()
        if (categoryCode.isBlank() || contentKey.isBlank()) throw demoError("VALIDATION_ERROR", UiText.res(R.string.demo_error_content_invalid))
        val candidate = ProgressMark(childProfileId, categoryCode, contentKey, status, clock.nowMillis())
        val existing = store.progress().firstOrNull { it.sameKey(candidate) }
        val mark = if (existing?.status == ProgressStatus.DONE && status == ProgressStatus.IN_PROGRESS) {
            existing.copy(updatedAtMillis = candidate.updatedAtMillis)
        } else candidate
        store.upsertProgress(mark)
        mark
    }

    /** `GET /learning/sessions` + local progress marks (unsorted; apply [DemoFilters.learning]). */
    suspend fun history(): Hybrid<LearningHistoryEntry> {
        val remote = server.learningSessions()
        val local = demo.activeStore()?.progress().orEmpty()
        return Hybrid(DemoMerge.learning(remote.getOrDefault(emptyList()), local), remote.exceptionOrNull())
    }
}

/**
 * Child learning profiles. Demo mode (debug, ADR 0017): the local Room store, unchanged. Demo mode off (TT-030,
 * ADR 0018 amended in TT-033): the server through [remote], with the selection in DataStore ([selection]). The
 * profile limit is decided by the server only; profiles are never locked.
 */
class ChildProfiles internal constructor(
    private val demo: DemoMode,
    private val clock: DemoClock,
    private val remote: ChildProfileRemote? = null,
    private val selection: ChildSelectionStore? = null,
) {
    private val localStore: DemoStore? get() = demo.activeStore()

    /** True when profiles come from the server (demo mode off and the API is wired). */
    val usesServer: Boolean get() = localStore == null && remote != null

    /** Profiles can be listed and edited (local demo store or server). */
    val available: Boolean get() = localStore != null || remote != null

    private val serverChanges = MutableStateFlow(0L)

    /** Local store changes in demo mode; otherwise bumped after every server write or selection change. */
    val changes: StateFlow<Long> = demo.activeStore()?.changes ?: serverChanges

    private fun bump() = serverChanges.update { it + 1 }

    /** Profiles, oldest first. A server failure is returned as a failure (the UI shows it). */
    suspend fun load(): Result<List<ChildProfileView>> {
        val store = localStore
        return when {
            store != null -> Result.success(store.children().sortedBy { it.createdAtMillis }.map { it.view() })
            remote != null -> remote.list()
            else -> Result.success(emptyList())
        }
    }

    /** [load] with failures as an empty list (for screens where profiles are optional). */
    suspend fun list(): List<ChildProfileView> = load().getOrDefault(emptyList())

    /**
     * Demo: the stored selection. Server: the stored selection when it is in the list, otherwise the first
     * profile (null when there is none).
     */
    suspend fun selectedId(): String? {
        localStore?.let { return it.selectedChildId() }
        if (remote == null) return null
        return pickSessionChild(list(), selection?.get())
    }

    /** The selected profile with its view (one list read). */
    suspend fun selected(): ChildProfileView? {
        localStore?.let { store ->
            val id = store.selectedChildId() ?: return null
            return list().firstOrNull { it.profile.id == id }
        }
        if (remote == null) return null
        val all = list()
        val id = pickSessionChild(all, selection?.get()) ?: return null
        return all.firstOrNull { it.profile.id == id }
    }

    /** `child_id` for `POST /learning/sessions` (server mode only; null in demo mode, where nothing is posted). */
    suspend fun sessionChildId(): String? = if (usesServer) selectedId() else null

    suspend fun select(id: String?): Result<Unit> {
        val store = localStore
        if (store != null) return localCall {
            if (id != null && store.children().none { it.id == id }) throw demoError("NOT_FOUND", UiText.res(R.string.child_error_not_found))
            store.setSelectedChildId(id)
        }
        val r = remote ?: return Result.failure(demoDisabled())
        return localCall {
            if (id != null) {
                r.list().getOrThrow().firstOrNull { it.profile.id == id }
                    ?: throw demoError(ChildErrorCodes.NOT_FOUND, UiText.res(R.string.child_error_not_found))
            }
            selection?.set(id)
            bump()
        }
    }

    /** New profile: estimated age 0..7 only (ADR 0007). No photo, no full date of birth. */
    suspend fun create(nickname: String, birthYear: Int, learningNeeds: List<String>): Result<ChildProfileView> {
        val store = localStore
        if (store == null) {
            val r = remote ?: return Result.failure(demoDisabled())
            return r.create(nickname, birthYear, ChildProfileRules.normalizeNeeds(learningNeeds)).onSuccess { bump() }
        }
        return localCall {
            val errors = ChildProfileRules.validate(nickname, birthYear, learningNeeds, clock.currentYear())
            if (errors.isNotEmpty()) throw demoError("VALIDATION_ERROR", errors.values.first(), errors)
            val profile = ChildProfile(
                id = "local-" + UUID.randomUUID().toString(),
                nickname = nickname.trim(),
                birthYear = birthYear,
                learningNeeds = ChildProfileRules.normalizeNeeds(learningNeeds),
                createdAtMillis = clock.nowMillis(),
            )
            store.upsertChild(profile)
            if (store.selectedChildId() == null) store.setSelectedChildId(profile.id)
            profile.view()
        }
    }

    /** Update; an unchanged birth year is kept even when the child is now 8 or older. */
    suspend fun update(id: String, nickname: String, birthYear: Int, learningNeeds: List<String>): Result<ChildProfileView> {
        val store = localStore
        if (store == null) {
            val r = remote ?: return Result.failure(demoDisabled())
            return r.update(id, nickname, birthYear, ChildProfileRules.normalizeNeeds(learningNeeds)).onSuccess { bump() }
        }
        return localCall {
            val existing = store.children().firstOrNull { it.id == id } ?: throw demoError("NOT_FOUND", UiText.res(R.string.child_error_not_found))
            val errors = ChildProfileRules.validate(nickname, birthYear, learningNeeds, clock.currentYear(), existing.birthYear)
            if (errors.isNotEmpty()) throw demoError("VALIDATION_ERROR", errors.values.first(), errors)
            val updated = existing.copy(
                nickname = nickname.trim(),
                birthYear = birthYear,
                learningNeeds = ChildProfileRules.normalizeNeeds(learningNeeds),
            )
            store.upsertChild(updated)
            updated.view()
        }
    }

    /** Demo: deletes the profile and its local progress. Server: `DELETE /me/children/{id}` (its sessions go too). */
    suspend fun delete(id: String): Result<Unit> {
        val store = localStore
        if (store == null) {
            val r = remote ?: return Result.failure(demoDisabled())
            return r.delete(id).onSuccess {
                if (selection?.get() == id) selection.set(null)
                bump()
            }
        }
        return localCall {
            if (store.children().none { it.id == id }) throw demoError("NOT_FOUND", UiText.res(R.string.child_error_not_found))
            store.deleteChild(id)
        }
    }

    private fun ChildProfile.view(): ChildProfileView {
        val year = clock.currentYear()
        return ChildProfileView(
            profile = this,
            estimatedAge = ChildProfileRules.estimatedAge(birthYear, year),
            ageNotice = ChildProfileRules.needsAgeNotice(birthYear, year),
        )
    }
}
