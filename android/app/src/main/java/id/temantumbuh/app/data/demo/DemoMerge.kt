package id.temantumbuh.app.data.demo

import id.temantumbuh.app.domain.model.Booking
import id.temantumbuh.app.domain.model.LearningSession
import id.temantumbuh.app.domain.model.LibraryItem
import id.temantumbuh.app.domain.model.Material
import id.temantumbuh.app.domain.model.Order
import id.temantumbuh.app.domain.model.OrderItem
import id.temantumbuh.app.domain.model.PartyRef
import id.temantumbuh.app.domain.model.Plan
import id.temantumbuh.app.domain.model.Service
import id.temantumbuh.app.domain.model.Subscription
import id.temantumbuh.app.domain.model.TeacherSummary

/*
 * Merge rule (ADR 0017): server data wins for anything the server knows. Local simulated records are added on
 * top and never overwrite or hide a server record. Pure functions; unit-tested on the JVM.
 */
object DemoMerge {

    fun orders(server: List<Order>, local: List<SimOrder>): List<MergedOrder> {
        val serverCodes = server.map { it.orderCode }.toSet()
        val serverIds = server.map { it.id }.toSet()
        return server.map { MergedOrder(it, isSimulated = false) } +
            local.filter { it.code !in serverCodes && it.code !in serverIds }
                .map { MergedOrder(it.toOrder(), isSimulated = true) }
    }

    fun library(server: List<LibraryItem>, local: List<SimEntitlement>): List<MergedLibraryItem> {
        val serverIds = server.map { it.material.id }.toSet()
        return server.map { MergedLibraryItem(it, isSimulated = false) } +
            local.filter { it.materialId !in serverIds }
                .distinctBy { it.materialId }
                .map { MergedLibraryItem(it.toLibraryItem(), isSimulated = true) }
    }

    /** Server subscription wins; otherwise the latest simulated monthly period still running at [nowMillis]. */
    fun subscription(server: Subscription?, local: List<SimOrder>, nowMillis: Long): MergedSubscription? {
        if (server != null) return MergedSubscription(server, isSimulated = false)
        val active = activeSimulatedSubscription(local, nowMillis) ?: return null
        return MergedSubscription(active.toSubscription(), isSimulated = true)
    }

    fun activeSimulatedSubscription(local: List<SimOrder>, nowMillis: Long): SimOrder? =
        local.filter {
            it.type == SimOrderType.SUBSCRIPTION &&
                (it.validFromMillis ?: Long.MIN_VALUE) <= nowMillis &&
                (it.validUntilMillis ?: Long.MIN_VALUE) > nowMillis
        }.maxByOrNull { it.validUntilMillis ?: 0L }

    /**
     * Server access wins; a local entitlement or an active simulated subscription only adds access.
     * `owned` = purchased (server or simulated); subscription access alone does not count as owned.
     */
    fun access(
        material: Material,
        entitlements: List<SimEntitlement>,
        orders: List<SimOrder>,
        nowMillis: Long,
    ): MaterialAccessView {
        val server = material.access
        val serverOwned = server?.owned == true
        val serverViaSub = server?.viaSubscription == true
        val localOwned = !serverOwned && entitlements.any { it.materialId == material.id }
        val localViaSub = !serverViaSub && !serverOwned && !localOwned &&
            material.subscriptionEligible && material.status == "APPROVED" &&
            activeSimulatedSubscription(orders, nowMillis) != null
        val serverAccess = serverOwned || serverViaSub
        return MaterialAccessView(
            owned = serverOwned || localOwned,
            viaSubscription = serverViaSub || localViaSub,
            // A simulated purchase or simulated subscription access is always labelled.
            isSimulated = localOwned || localViaSub,
            canDownloadFromServer = serverAccess && server?.canDownload == true,
        )
    }

    /**
     * Server bookings first (an overlay changes what is shown only while the server status is still active),
     * then local bookings. Overlays never remove a server booking.
     */
    fun bookings(
        server: List<Booking>,
        local: List<SimBooking>,
        overlays: List<BookingOverlay>,
    ): List<MergedBooking> {
        val overlayById = overlays.associateBy { it.serverBookingId }
        val serverIds = server.map { it.id }.toSet()
        return server.map { applyOverlay(it, overlayById[it.id]) } +
            local.filter { it.id !in serverIds }.map { it.toMerged() }
    }

    fun applyOverlay(server: Booking, overlay: BookingOverlay?): MergedBooking {
        if (overlay == null || !DemoBookingRules.isActive(server.status)) {
            return MergedBooking(server, server, isSimulated = false)
        }
        val shown = server.copy(
            startAt = overlay.startAt ?: server.startAt,
            endAt = overlay.endAt ?: server.endAt,
            status = if (overlay.cancelled) SimBookingStatus.CANCELLED else server.status,
            cancelReason = if (overlay.cancelled) overlay.reason ?: server.cancelReason else server.cancelReason,
        )
        return MergedBooking(
            booking = shown,
            server = server,
            isSimulated = false,
            hasSimulatedChange = true,
            rescheduledFrom = overlay.rescheduledFrom,
        )
    }

    /** Server sessions and local progress marks in one list (unsorted; see [DemoFilters.learning]). */
    fun learning(server: List<LearningSession>, local: List<ProgressMark>): List<LearningHistoryEntry> =
        server.map {
            LearningHistoryEntry(
                id = it.id,
                categoryCodes = it.categoryCodes,
                activitiesAttempted = it.activitiesAttempted,
                activitiesCompleted = it.activitiesCompleted,
                at = it.startedAt,
                durationSeconds = it.durationSeconds,
                childProfileId = it.childId,
                isSimulated = false,
            )
        } + local.map {
            LearningHistoryEntry(
                id = "local:${it.childProfileId.orEmpty()}:${it.categoryCode}:${it.contentKey}",
                categoryCodes = listOf(it.categoryCode),
                contentKey = it.contentKey,
                status = it.status,
                activitiesAttempted = 1,
                activitiesCompleted = if (it.status == ProgressStatus.DONE) 1 else 0,
                at = it.updatedAtMillis.toRfc3339(),
                childProfileId = it.childProfileId,
                isSimulated = true,
            )
        }

    fun categoryProgress(marks: List<ProgressMark>, childProfileId: String?, categoryCode: String, total: Int) =
        marks.filter { it.childProfileId == childProfileId && it.categoryCode == categoryCode }.let { list ->
            CategoryProgress(
                categoryCode = categoryCode,
                done = list.count { it.status == ProgressStatus.DONE },
                inProgress = list.count { it.status == ProgressStatus.IN_PROGRESS },
                total = total,
            )
        }
}

// ---- Conversions to the existing domain models (so UI slices reuse their composables) ----

fun SimOrder.toOrder(): Order = Order(
    id = code,
    orderCode = code,
    type = type.serverType,
    status = status,
    totalAmount = amount,
    items = listOf(
        OrderItem(
            itemType = type.serverType,
            title = itemTitle,
            unitPrice = amount,
            materialId = itemId.takeIf { type == SimOrderType.MATERIAL },
            planId = itemId.takeIf { type == SimOrderType.SUBSCRIPTION },
            bookingId = itemId.takeIf { type == SimOrderType.BOOKING },
        ),
    ),
    payment = null,
    paidAt = createdAtMillis.toRfc3339(),
    createdAt = createdAtMillis.toRfc3339(),
    updatedAt = createdAtMillis.toRfc3339(),
)

fun SimOrder.toSubscription(): Subscription {
    val from = validFromMillis ?: createdAtMillis
    val until = validUntilMillis ?: from
    val days = ((until - from) / (24L * 60 * 60 * 1000)).toInt()
    return Subscription(
        id = code,
        plan = Plan(id = itemId, name = itemTitle, price = amount, durationDays = days),
        status = "ACTIVE",
        startsAt = from.toRfc3339(),
        endsAt = until.toRfc3339(),
        orderId = code,
        createdAt = createdAtMillis.toRfc3339(),
    )
}

fun SimEntitlement.toLibraryItem(): LibraryItem = LibraryItem(
    material = Material(
        id = materialId,
        teacher = teacherName?.let { TeacherSummary(id = teacherId.orEmpty(), name = it) },
        title = title,
        materialType = materialType,
        coverUrl = coverUrl,
    ),
    source = "SIMULATED_PURCHASE",
    grantedAt = grantedAtMillis.toRfc3339(),
)

fun SimBooking.toBooking(): Booking = Booking(
    id = id,
    service = Service(
        id = serviceId,
        teacherId = teacherId,
        title = serviceTitle,
        durationMinutes = durationMinutes,
        price = price,
    ),
    teacher = PartyRef(id = teacherId, name = teacherName, photoUrl = teacherPhotoUrl),
    startAt = startAt,
    endAt = endAt,
    price = price,
    status = status,
    topicNote = note,
    cancelReason = cancelReason,
    orderId = orderCode,
    paymentStatus = orderCode?.let { SimOrder.STATUS_SIMULATED_PAID },
    createdAt = createdAtMillis.toRfc3339(),
)

fun SimBooking.toMerged(): MergedBooking = MergedBooking(
    booking = toBooking(),
    server = null,
    isSimulated = true,
    rescheduledFrom = rescheduledFrom,
    childProfileId = childProfileId,
)
