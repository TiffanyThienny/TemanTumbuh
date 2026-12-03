package id.temantumbuh.app.data.demo

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Review M-1: local demo data belongs to one Parent account (ADR 0007, ADR 0017). */
class DemoAccountScopeTest {

    /** In-memory store with the same owner contract as the debug RoomDemoStore. */
    private class MemoryStore : DemoStore {
        private val flow = MutableStateFlow(0L)
        override val changes: StateFlow<Long> = flow
        val o = mutableListOf<SimOrder>(); val e = mutableListOf<SimEntitlement>(); val b = mutableListOf<SimBooking>()
        val ov = mutableListOf<BookingOverlay>(); val p = mutableListOf<ProgressMark>(); val c = mutableListOf<ChildProfile>()
        var sel: String? = null
        var owner: String? = null
        var ownerResets = 0
        private fun bump() { flow.value++ }
        private fun clearAndSeed() {
            o.clear(); e.clear(); b.clear(); ov.clear(); p.clear(); c.clear()
            c += DemoSeed.children(1L)
            sel = DemoSeed.DEFAULT_SELECTED_ID
        }
        override suspend fun orders() = o.toList()
        override suspend fun insertOrder(order: SimOrder, entitlement: SimEntitlement?) { o += order; entitlement?.let { e += it }; bump() }
        override suspend fun entitlements() = e.toList()
        override suspend fun bookings() = b.toList()
        override suspend fun upsertBooking(booking: SimBooking, order: SimOrder?) { b += booking; order?.let { o += it }; bump() }
        override suspend fun overlays() = ov.toList()
        override suspend fun upsertOverlay(overlay: BookingOverlay) { ov += overlay; bump() }
        override suspend fun progress() = p.toList()
        override suspend fun upsertProgress(mark: ProgressMark) { p += mark; bump() }
        override suspend fun children() = c.toList()
        override suspend fun upsertChild(child: ChildProfile) { c.removeAll { it.id == child.id }; c += child; bump() }
        override suspend fun deleteChild(id: String) { c.removeAll { it.id == id }; bump() }
        override suspend fun selectedChildId() = sel
        override suspend fun setSelectedChildId(id: String?) { sel = id; bump() }
        override suspend fun reset() { clearAndSeed(); bump() }
        override suspend fun ownerUserId() = owner
        override suspend fun resetForOwner(userId: String?) { clearAndSeed(); owner = userId; ownerResets++; bump() }
    }

    private fun enabled(store: DemoStore) = object : DemoMode {
        override val enabled = true
        override val store: DemoStore = store
        override val writeGuard: Interceptor? = null
    }

    private val childOfA = ChildProfile("child-a", "Anak A", 2022, listOf("Mengenal huruf"), 5)
    private val orderOfA = SimOrder(
        code = "SIM-20261130-0001", type = SimOrderType.MATERIAL, itemId = "m1", itemTitle = "Huruf",
        amount = 25_000, status = "PAID", createdAtMillis = 5,
    )

    @Test
    fun ownershipRuleResetsUnlessTheStoredOwnerIsTheCurrentUser() {
        assertFalse(DemoOwnership.mustReset("parent-a", "parent-a"))
        assertTrue(DemoOwnership.mustReset("parent-a", "parent-b"))
        // Unowned data (signed out, or from before owners were recorded) is never handed to a new account.
        assertTrue(DemoOwnership.mustReset(null, "parent-a"))
    }

    @Test
    fun firstSignInClaimsTheStoreAndSameUserKeepsData() = runBlocking {
        val store = MemoryStore()
        val scope = DemoAccountScope(enabled(store))
        scope.onSignedIn("parent-a")
        assertEquals("parent-a", store.owner)
        store.upsertChild(childOfA)
        store.insertOrder(orderOfA)

        scope.onSignedIn("parent-a") // e.g. GET /me on app start
        assertEquals(1, store.ownerResets)
        assertTrue(store.c.any { it.id == "child-a" })
        assertEquals(listOf(orderOfA), store.o)
    }

    @Test
    fun anotherParentSigningInNeverSeesThePreviousParentsData() = runBlocking {
        val store = MemoryStore()
        val scope = DemoAccountScope(enabled(store))
        scope.onSignedIn("parent-a")
        store.upsertChild(childOfA)
        store.insertOrder(orderOfA)

        scope.onSignedIn("parent-b")
        assertEquals("parent-b", store.owner)
        assertFalse(store.c.any { it.id == "child-a" })
        assertTrue(store.o.isEmpty())
        // Default child profiles are reseeded for the new owner.
        assertEquals(DemoSeed.children(1L).map { it.id }, store.c.map { it.id })
        assertEquals(DemoSeed.DEFAULT_SELECTED_ID, store.sel)
    }

    @Test
    fun signOutClearsDataAndOwner() = runBlocking {
        val store = MemoryStore()
        val scope = DemoAccountScope(enabled(store))
        scope.onSignedIn("parent-a")
        store.upsertChild(childOfA)
        store.insertOrder(orderOfA)

        scope.onSignedOut()
        assertNull(store.owner)
        assertFalse(store.c.any { it.id == "child-a" })
        assertTrue(store.o.isEmpty())

        // Even the same Parent signing in again starts from fresh demo data after a logout.
        scope.onSignedIn("parent-a")
        assertEquals("parent-a", store.owner)
        assertFalse(store.c.any { it.id == "child-a" })
    }

    @Test
    fun disabledDemoModeIsANoOp() = runBlocking {
        val scope = DemoAccountScope(DemoMode.Disabled)
        scope.onSignedIn("parent-a")
        scope.onSignedOut()

        // A store that is present but not enabled is never touched either.
        val store = MemoryStore()
        val notEnabled = object : DemoMode {
            override val enabled = false
            override val store: DemoStore = store
            override val writeGuard: Interceptor? = null
        }
        DemoAccountScope(notEnabled).onSignedIn("parent-a")
        DemoAccountScope(notEnabled).onSignedOut()
        assertEquals(0, store.ownerResets)
        assertNull(store.owner)
    }
}
