package id.temantumbuh.app.ui.marketplace

import id.temantumbuh.app.data.repository.Page
import id.temantumbuh.app.inId
import id.temantumbuh.app.domain.model.Category
import id.temantumbuh.app.domain.model.Material
import id.temantumbuh.app.domain.model.MaterialAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** TT-030: the store hides materials the Parent already has, by id (never by title). */
@OptIn(ExperimentalCoroutinesApi::class)
class StoreOwnershipTest {
    private fun m(id: String, title: String = "Materi $id", sub: Boolean = false, access: MaterialAccess? = null) =
        Material(id = id, title = title, price = 10_000, subscriptionEligible = sub, access = access)

    @Test
    fun `owned by id hides only that material, not one with the same title`() {
        val items = listOf(m("a", "Kartu Angka"), m("b", "Kartu Angka"), m("c"))
        val o = Ownership(ownedIds = setOf("a"))
        assertEquals(listOf("b", "c"), visibleStoreItems(items, o).map { it.id })
    }

    @Test
    fun `subscription eligible materials are hidden only while the subscription is active`() {
        val items = listOf(m("a", sub = true), m("b"))
        assertEquals(listOf("b"), visibleStoreItems(items, Ownership(subscriptionActive = true)).map { it.id })
        assertEquals(listOf("a", "b"), visibleStoreItems(items, Ownership(subscriptionActive = false)).map { it.id })
    }

    @Test
    fun `server access on the record counts and unknown ownership hides nothing`() {
        val items = listOf(m("a", access = MaterialAccess(owned = true)), m("b", access = MaterialAccess(viaSubscription = true)), m("c"))
        assertEquals(listOf("c"), visibleStoreItems(items, Ownership()).map { it.id })
        assertEquals(listOf("a", "b", "c"), visibleStoreItems(items, null).map { it.id })
        assertTrue(isOwnedMaterial(m("x"), Ownership(ownedIds = setOf("x"))))
        assertFalse(isOwnedMaterial(m("x"), Ownership(ownedIds = setOf("y"))))
    }

    @Test
    fun `state flags all owned only when every page is loaded`() {
        val s = MarketState(items = listOf(m("a")), hasMore = false, ownership = Ownership(setOf("a")))
        assertTrue(s.allOwned)
        assertFalse(s.isEmpty)
        assertEquals(1, s.hiddenOwned)
        assertEquals("0 materi", s.countText?.inId)
        val more = s.copy(hasMore = true)
        assertFalse(more.allOwned)
        assertEquals("0 materi", more.countText?.inId)
        assertEquals("5 materi", MarketState(items = listOf(m("a")), total = 5, ownership = Ownership()).countText?.inId)
    }

    // ---- ViewModel: hidden rows, refresh after a purchase, and filling a page that was all owned

    private class Source(private val pages: List<List<Material>>) : MarketplaceSource {
        val requested = mutableListOf<Int>()
        override suspend fun categories() = Result.success(emptyList<Category>())
        override suspend fun materials(query: String, filters: MarketFilters, page: Int): Result<Page<Material>> {
            requested += page
            val items = pages.getOrElse(page - 1) { emptyList() }
            return Result.success(Page(items, page, pages.sumOf { it.size }, pageSize = 2))
        }
    }

    private val dispatcher = StandardTestDispatcher()
    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `owned materials are hidden and a purchase disappears after the ownership refresh`() = runTest(dispatcher) {
        var owned = Ownership(ownedIds = setOf("a"))
        val vm = MarketplaceViewModel(Source(listOf(listOf(m("a"), m("b")))), OwnershipSource { Result.success(owned) })
        advanceUntilIdle()
        assertEquals(listOf("b"), vm.state.value.visibleItems.map { it.id })
        owned = Ownership(ownedIds = setOf("a", "b")) // verified purchase of "b" (server library)
        vm.refreshOwnership(); advanceUntilIdle()
        assertTrue(vm.state.value.visibleItems.isEmpty())
        assertTrue(vm.state.value.allOwned)
    }

    @Test
    fun `a page where everything is owned loads the next one`() = runTest(dispatcher) {
        val src = Source(listOf(listOf(m("a"), m("b")), listOf(m("c"), m("d"))))
        val vm = MarketplaceViewModel(src, OwnershipSource { Result.success(Ownership(ownedIds = setOf("a", "b"))) })
        advanceUntilIdle()
        assertEquals(listOf("c", "d"), vm.state.value.visibleItems.map { it.id })
        assertTrue(2 in src.requested)
    }

    @Test
    fun `a failed ownership read hides nothing`() = runTest(dispatcher) {
        val vm = MarketplaceViewModel(Source(listOf(listOf(m("a"), m("b")))), OwnershipSource { Result.failure(IllegalStateException("x")) })
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), vm.state.value.visibleItems.map { it.id })
    }
}
