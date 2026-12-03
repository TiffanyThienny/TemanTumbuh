package id.temantumbuh.app.ui.consultation

import id.temantumbuh.app.AppContainer
import id.temantumbuh.app.data.demo.ChildProfileView
import id.temantumbuh.app.data.demo.Hybrid
import id.temantumbuh.app.data.demo.MergedBooking
import id.temantumbuh.app.domain.model.Booking
import id.temantumbuh.app.domain.model.PartyRef
import id.temantumbuh.app.domain.model.Review
import id.temantumbuh.app.domain.model.Service
import id.temantumbuh.app.domain.model.Slot
import id.temantumbuh.app.domain.model.TeacherDetail
import id.temantumbuh.app.domain.model.TeacherProfile
import kotlinx.coroutines.flow.StateFlow
import java.time.Instant
import java.time.LocalDate

/**
 * Narrow port of the Konsultasi screens (TT-027 S4) over the existing repositories and the ADR 0017 hybrid
 * layer, so the ViewModels are unit-testable with a fake.
 *
 * - Reads are GETs (teachers, reviews, slots, `GET /me/bookings`, `GET /bookings/{id}`); in demo mode the
 *   booking reads add the local simulated bookings and overlays.
 * - [createBooking], [cancel] and [reschedule] are the real server writes and are used ONLY outside demo mode
 *   (the ViewModels branch on [demoEnabled]; the write guard would refuse them in demo mode anyway).
 * - The simulate* calls stay on the device and fail with DEMO_DISABLED when demo mode is off.
 */
interface ConsultationPort {
    /** True only in a debug build with demo mode on (ADR 0017). */
    val demoEnabled: Boolean
    /** Changes of the local demo store (constant when disabled); screens reload on change. */
    val changes: StateFlow<Long>

    suspend fun teachers(q: String?): Result<List<TeacherProfile>>
    suspend fun teacher(id: String): Result<TeacherDetail>
    suspend fun teacherReviews(id: String): Result<List<Review>>
    /** `GET /teachers/{id}/slots?service_id&from&days` (free slots, Asia/Jakarta, authoritative read). */
    suspend fun slots(teacherId: String, serviceId: String, from: LocalDate, days: Int): Result<List<Slot>>

    suspend fun bookings(scope: String): Hybrid<MergedBooking>
    suspend fun booking(id: String): Result<MergedBooking>

    /** Local child learning profiles (empty when demo mode is off). */
    suspend fun children(): List<ChildProfileView>
    suspend fun selectedChildId(): String?

    // ---- real server writes (non-demo only) ----
    suspend fun createBooking(serviceId: String, startAt: String, note: String?): Result<Booking>
    suspend fun cancel(id: String, reason: String): Result<Booking>
    suspend fun reschedule(id: String, startAt: String): Result<Booking>

    // ---- local simulations (demo only) ----
    suspend fun simulateBooking(teacher: PartyRef, service: Service, startAt: Instant, note: String?, childProfileId: String?): Result<MergedBooking>
    suspend fun simulateCancel(booking: MergedBooking, reason: String): Result<MergedBooking>
    suspend fun simulateReschedule(booking: MergedBooking, newStart: Instant): Result<MergedBooking>
}

class ContainerConsultationPort(private val c: AppContainer) : ConsultationPort {
    override val demoEnabled: Boolean get() = c.demo.enabled
    override val changes: StateFlow<Long> get() = c.demo.changes

    override suspend fun teachers(q: String?) = c.catalogRepository.teachers(q).map { it.items }
    override suspend fun teacher(id: String) = c.catalogRepository.teacher(id)
    override suspend fun teacherReviews(id: String) = c.catalogRepository.teacherReviews(id)
    override suspend fun slots(teacherId: String, serviceId: String, from: LocalDate, days: Int) =
        c.catalogRepository.slots(teacherId, serviceId, from.toString(), days)

    override suspend fun bookings(scope: String) = c.demo.bookings.bookings(scope)
    override suspend fun booking(id: String) = c.demo.bookings.booking(id)

    override suspend fun children() = c.demo.children.list()
    override suspend fun selectedChildId() = c.demo.children.selectedId()

    override suspend fun createBooking(serviceId: String, startAt: String, note: String?) =
        c.consultationRepository.createBooking(serviceId, startAt, note)
    override suspend fun cancel(id: String, reason: String) = c.consultationRepository.cancel(id, reason)
    override suspend fun reschedule(id: String, startAt: String) = c.consultationRepository.reschedule(id, startAt)

    override suspend fun simulateBooking(teacher: PartyRef, service: Service, startAt: Instant, note: String?, childProfileId: String?) =
        c.demo.bookings.simulateBooking(teacher, service, startAt, note, childProfileId)
    override suspend fun simulateCancel(booking: MergedBooking, reason: String) = c.demo.bookings.simulateCancel(booking, reason)
    override suspend fun simulateReschedule(booking: MergedBooking, newStart: Instant) = c.demo.bookings.simulateReschedule(booking, newStart)
}
