package id.temantumbuh.app.data.demo

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Owner rule of the local demo data (review M-1, ADR 0007, ADR 0017): `temantumbuh_demo.db` belongs to one
 * Parent account. Pure, unit-tested on the JVM.
 */
object DemoOwnership {
    /** The demo data must be cleared and reseeded when it is not already owned by [currentUserId]. */
    fun mustReset(storedOwnerId: String?, currentUserId: String): Boolean = storedOwnerId != currentUserId
}

/**
 * Binds the demo data to the signed-in Parent account. No-op when demo mode is disabled (release build).
 *
 * - [onSignedIn]: called with the Parent's user id after login, registration and `GET /me`. When the stored
 *   owner differs (another Parent, or data from before owners were recorded), every table is cleared, the
 *   default child profiles are reseeded and the new owner is stored.
 * - [onSignedOut]: called on explicit logout and on session expiry; clears the demo data and the owner.
 */
class DemoAccountScope(private val demo: DemoMode) {
    private val lock = Mutex()

    private fun store(): DemoStore? = if (demo.enabled) demo.store else null

    suspend fun onSignedIn(userId: String) {
        val store = store() ?: return
        lock.withLock {
            if (DemoOwnership.mustReset(store.ownerUserId(), userId)) store.resetForOwner(userId)
        }
    }

    suspend fun onSignedOut() {
        val store = store() ?: return
        lock.withLock { store.resetForOwner(null) }
    }
}
