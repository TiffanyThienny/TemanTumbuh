package id.temantumbuh.app.data.demo

import kotlinx.coroutines.flow.StateFlow
import okhttp3.Interceptor

/**
 * Debug-only demo mode (ADR 0017).
 *
 * The implementation is provided by `createDemoMode(context)`, a top-level function with the same fully
 * qualified name in `src/debug/java` (real: local Room store + write guard) and `src/release/java`
 * (always [Disabled]). Main code depends only on this interface, so a release build has no code path that
 * stores a simulated payment, entitlement or booking.
 */
interface DemoMode {
    /** True only in the debug build. */
    val enabled: Boolean

    /** Local simulated state (`temantumbuh_demo.db`); null when demo mode is disabled. */
    val store: DemoStore?

    /**
     * OkHttp interceptor that refuses every non-GET request except `POST` to exactly the API's auth/login,
     * auth/refresh and auth/logout, without contacting the network. Null when demo mode is disabled.
     */
    val writeGuard: Interceptor?

    /** No-op demo mode: used by the release build and by tests. */
    object Disabled : DemoMode {
        override val enabled: Boolean = false
        override val store: DemoStore? = null
        override val writeGuard: Interceptor? = null
    }
}

/**
 * Persistent local simulated state. Never sent to a server, never mixed with the learning cache or the token
 * store. Implemented in the debug source set with a separate Room database.
 */
interface DemoStore {
    /** Incremented after every write (including [reset]); UI can observe it to reload. */
    val changes: StateFlow<Long>

    suspend fun orders(): List<SimOrder>
    /** Inserts the order and, when given, the entitlement in one transaction. */
    suspend fun insertOrder(order: SimOrder, entitlement: SimEntitlement? = null)
    suspend fun entitlements(): List<SimEntitlement>

    suspend fun bookings(): List<SimBooking>
    /** Inserts the booking and, when given, its simulated order in one transaction. */
    suspend fun upsertBooking(booking: SimBooking, order: SimOrder? = null)
    suspend fun overlays(): List<BookingOverlay>
    suspend fun upsertOverlay(overlay: BookingOverlay)

    suspend fun progress(): List<ProgressMark>
    suspend fun upsertProgress(mark: ProgressMark)

    suspend fun children(): List<ChildProfile>
    suspend fun upsertChild(child: ChildProfile)
    /** Deletes the profile, its local learning progress, and unlinks it from simulated bookings. */
    suspend fun deleteChild(id: String)
    suspend fun selectedChildId(): String?
    suspend fun setSelectedChildId(id: String?)

    /** Clears every table of the demo database and reseeds the default child profiles. Keeps the owner. */
    suspend fun reset()

    /** Parent user id the local demo data belongs to (M-1, ADR 0007); null when unclaimed or signed out. */
    suspend fun ownerUserId(): String?

    /**
     * Clears every table, reseeds the default child profiles and records [userId] as the new owner, in one
     * transaction. [userId] null means "signed out": the data is cleared and nobody owns it.
     */
    suspend fun resetForOwner(userId: String?)
}
