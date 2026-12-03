package id.temantumbuh.app.data.demo

import id.temantumbuh.app.domain.model.Booking
import id.temantumbuh.app.domain.model.LibraryItem
import id.temantumbuh.app.domain.model.Order
import id.temantumbuh.app.domain.model.Subscription

import id.temantumbuh.app.R
import id.temantumbuh.app.ui.common.UiText

/*
 * Local simulated records (ADR 0017) and the UI-facing merged models. Every simulated record is labelled
 * "Simulasi" in the UI; it is never sent to a server and never proves a payment.
 */

// UI texts of the demo layer live in string resources (TT-030 A2): the "Simulasi" tag and the demo payment banner
// are the defaults of TtSimulatedTag / TtDemoBanner.

/** Checkout and order status in demo mode (TT-029): the real Midtrans flow in the Sandbox (no real money). */
val SANDBOX_PAYMENT_BANNER: UiText = UiText.res(R.string.sandbox_payment_banner)
/** Shown when a material is owned only through a simulated purchase. */
val DEMO_NO_SERVER_DOWNLOAD: UiText = UiText.res(R.string.demo_no_server_download)

enum class SimOrderType(
    /** Order type as the server names it (`docs/api/api.md`): BOOKING maps to CONSULTATION. */
    val serverType: String,
) { MATERIAL("MATERIAL"), SUBSCRIPTION("SUBSCRIPTION"), BOOKING("CONSULTATION") }

/** A simulated order. [code] has the form `SIM-YYYYMMDD-NNNN`. */
data class SimOrder(
    val code: String,
    val type: SimOrderType,
    val itemId: String,
    val itemTitle: String,
    val amount: Long,
    val status: String = STATUS_SIMULATED_PAID,
    val createdAtMillis: Long,
    /** SUBSCRIPTION only: the simulated monthly period. */
    val validFromMillis: Long? = null,
    val validUntilMillis: Long? = null,
) {
    companion object {
        /** Never `PAID`: a simulated order must not look like a verified payment. */
        const val STATUS_SIMULATED_PAID = "SIMULATED_PAID"
    }
}

/** Material access derived from a simulated MATERIAL order. Snapshot fields are for display only. */
data class SimEntitlement(
    val materialId: String,
    val orderCode: String,
    val title: String,
    val teacherId: String? = null,
    val teacherName: String? = null,
    val coverUrl: String? = null,
    val materialType: String = "PDF",
    val grantedAtMillis: Long,
)

/** Booking statuses used by simulated bookings (server names, `docs/api/api.md`). */
object SimBookingStatus {
    const val WAITING_CONFIRMATION = "WAITING_CONFIRMATION"
    const val CONFIRMED = "CONFIRMED"
    const val CANCELLED = "CANCELLED"
}

/** A booking that exists only on this device. Times are RFC 3339 UTC strings like the server's. */
data class SimBooking(
    val id: String,
    val teacherId: String,
    val teacherName: String,
    val teacherPhotoUrl: String? = null,
    val serviceId: String,
    val serviceTitle: String,
    val durationMinutes: Int,
    val price: Long,
    val startAt: String,
    val endAt: String,
    val status: String = SimBookingStatus.WAITING_CONFIRMATION,
    /** Previous start time when the booking was rescheduled. */
    val rescheduledFrom: String? = null,
    val note: String? = null,
    val cancelReason: String? = null,
    val childProfileId: String? = null,
    val orderCode: String? = null,
    val createdAtMillis: Long,
)

/** A simulated cancel/reschedule of a SERVER booking. Shown on top of the server record, never replacing it. */
data class BookingOverlay(
    val serverBookingId: String,
    val cancelled: Boolean = false,
    val startAt: String? = null,
    val endAt: String? = null,
    val rescheduledFrom: String? = null,
    val reason: String? = null,
    val updatedAtMillis: Long,
)

enum class ProgressStatus { IN_PROGRESS, DONE }

/** Local learning progress for one content item (optionally per child profile). */
data class ProgressMark(
    val childProfileId: String?,
    val categoryCode: String,
    val contentKey: String,
    val status: ProgressStatus,
    val updatedAtMillis: Long,
) {
    fun sameKey(other: ProgressMark) =
        childProfileId == other.childProfileId && categoryCode == other.categoryCode && contentKey == other.contentKey
}

/**
 * Local child learning profile (ADR 0007 data rules): nickname, birth year and learning needs only.
 * No photo, no full date of birth. Not an account; stays on the device.
 */
data class ChildProfile(
    val id: String,
    val nickname: String,
    val birthYear: Int,
    val learningNeeds: List<String> = emptyList(),
    val createdAtMillis: Long,
)

// ---- UI-facing merged models ----

/** A list from the server plus local simulated records. [serverError] is set when the server read failed. */
data class Hybrid<T>(val items: List<T>, val serverError: Throwable? = null) {
    val serverOk: Boolean get() = serverError == null
}

data class MergedOrder(val order: Order, val isSimulated: Boolean)

data class MergedLibraryItem(val item: LibraryItem, val isSimulated: Boolean) {
    /** Simulated items have no server file; show [DEMO_NO_SERVER_DOWNLOAD] instead. */
    val canDownloadFromServer: Boolean get() = !isSimulated
}

data class MergedSubscription(val subscription: Subscription, val isSimulated: Boolean)

/**
 * Effective access to a material. [owned] = purchased on the server or through a simulated purchase;
 * [viaSubscription] = server or simulated subscription access. [isSimulated] = the access exists only locally.
 */
data class MaterialAccessView(
    val owned: Boolean,
    val viaSubscription: Boolean,
    val isSimulated: Boolean,
    val canDownloadFromServer: Boolean,
) {
    val hasAccess: Boolean get() = owned || viaSubscription
}

/**
 * [booking] is what the UI shows. For a server booking with a local overlay, [server] keeps the unchanged
 * server record and [hasSimulatedChange] is true.
 */
data class MergedBooking(
    val booking: Booking,
    val server: Booking?,
    val isSimulated: Boolean,
    val hasSimulatedChange: Boolean = false,
    val rescheduledFrom: String? = null,
    val childProfileId: String? = null,
) {
    /** True when the UI must show the "Simulasi" label. */
    val showSimulationLabel: Boolean get() = isSimulated || hasSimulatedChange
}

/** One learning-history row: a server session or a local progress mark. */
data class LearningHistoryEntry(
    val id: String,
    val categoryCodes: List<String>,
    /** Local marks only. */
    val contentKey: String? = null,
    val status: ProgressStatus? = null,
    val activitiesAttempted: Int = 0,
    val activitiesCompleted: Int = 0,
    /** RFC 3339 UTC. */
    val at: String,
    val durationSeconds: Long? = null,
    val childProfileId: String? = null,
    val isSimulated: Boolean,
)

data class CategoryProgress(val categoryCode: String, val done: Int, val inProgress: Int, val total: Int)

data class ChildProfileView(
    val profile: ChildProfile,
    /** Current year - birth year; only an estimate. */
    val estimatedAge: Int,
    /** True for an existing profile whose estimated age is 8 or older (kept, with a notice). */
    val ageNotice: Boolean,
    /**
     * Server field kept for compatibility (ADR 0018 amended, TT-033): always false and ignored by the app; profiles
     * stay fully usable after the subscription ends.
     */
    val locked: Boolean = false,
)
