package id.temantumbuh.app.ui.marketplace

import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.data.repository.Page
import id.temantumbuh.app.domain.model.Category
import id.temantumbuh.app.domain.model.Material
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MarketplaceViewModelTest {

    private data class Call(val query: String, val filters: MarketFilters, val page: Int)

    private class FakeSource : MarketplaceSource {
        val calls = mutableListOf<Call>()
        var total = 2
        var failure: Throwable? = null
        override suspend fun categories() = Result.success(listOf(Category("c1", "MARKETPLACE", name = "Angka")))
        override suspend fun materials(query: String, filters: MarketFilters, page: Int): Result<Page<Material>> {
            calls += Call(query, filters, page)
            failure?.let { return Result.failure(it) }
            val items = if ((page - 1) * 1 < total) listOf(Material(id = "m$page", title = "Materi $page", price = 10_000)) else emptyList()
            return Result.success(Page(items, page, total, pageSize = 1))
        }
    }

    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.newVm(src: FakeSource): MarketplaceViewModel {
        val vm = MarketplaceViewModel(src)
        advanceUntilIdle()
        return vm
    }

    @Test
    fun `initial load requests page 1 with default filters`() = runTest(dispatcher) {
        val src = FakeSource()
        val vm = newVm(src)
        assertEquals(listOf(Call("", MarketFilters(), 1)), src.calls)
        assertEquals(1, vm.state.value.items.size)
        assertEquals(1, vm.state.value.categories.size)
    }

    @Test
    fun `typing is debounced into one request with the last query`() = runTest(dispatcher) {
        val src = FakeSource()
        val vm = newVm(src)
        src.calls.clear()
        listOf("a", "an", "ang", "angk", "angka").forEach { vm.onQuery(it); advanceTimeBy(100) }
        assertTrue("no request while typing", src.calls.isEmpty())
        advanceTimeBy(SEARCH_DEBOUNCE_MS + 1); runCurrent()
        assertEquals(listOf(Call("angka", MarketFilters(), 1)), src.calls)
        assertEquals("angka", vm.state.value.query)
    }

    @Test
    fun `editing the draft sends nothing, Terapkan sends exactly one request`() = runTest(dispatcher) {
        val src = FakeSource()
        val vm = newVm(src)
        src.calls.clear()
        vm.openFilters()
        vm.editDraft { it.copy(categoryId = "c1") }
        vm.editDraft { it.copy(sort = "popular") }
        vm.editDraft { it.copy(minText = "5000", maxText = "50000", subscriptionOnly = true) }
        advanceUntilIdle()
        assertTrue(src.calls.isEmpty())
        vm.applyDraft(); advanceUntilIdle()
        val expected = MarketFilters("c1", "popular", 5_000, 50_000, true)
        assertEquals(listOf(Call("", expected, 1)), src.calls)
        assertNull(vm.state.value.draft)
        assertEquals(4, vm.state.value.filters.activeCount)
    }

    @Test
    fun `closing the sheet discards the draft`() = runTest(dispatcher) {
        val src = FakeSource()
        val vm = newVm(src)
        src.calls.clear()
        vm.openFilters(); vm.editDraft { it.copy(sort = "price_asc") }; vm.closeFilters(); advanceUntilIdle()
        assertEquals(MarketFilters(), vm.state.value.filters)
        assertTrue(src.calls.isEmpty())
    }

    @Test
    fun `invalid price range cannot be applied`() = runTest(dispatcher) {
        val src = FakeSource()
        val vm = newVm(src)
        src.calls.clear()
        vm.openFilters(); vm.editDraft { it.copy(minText = "90000", maxText = "1000") }
        assertNotNull(vm.state.value.draft!!.priceError)
        vm.applyDraft(); advanceUntilIdle()
        assertNotNull("sheet stays open", vm.state.value.draft)
        assertTrue(src.calls.isEmpty())
    }

    @Test
    fun `applying unchanged filters does not request again`() = runTest(dispatcher) {
        val src = FakeSource()
        val vm = newVm(src)
        src.calls.clear()
        vm.openFilters(); vm.applyDraft(); advanceUntilIdle()
        assertTrue(src.calls.isEmpty())
    }

    @Test
    fun `removing a chip refreshes without that filter and reset clears everything`() = runTest(dispatcher) {
        val src = FakeSource()
        val vm = newVm(src)
        vm.openFilters(); vm.editDraft { it.copy(categoryId = "c1", subscriptionOnly = true) }; vm.applyDraft(); advanceUntilIdle()
        src.calls.clear()
        vm.removeFilter(FilterKey.SUBSCRIPTION); advanceUntilIdle()
        assertEquals(listOf(Call("", MarketFilters(categoryId = "c1"), 1)), src.calls)
        vm.onQuery("abc"); advanceUntilIdle()
        src.calls.clear()
        vm.resetAll(); advanceUntilIdle()
        assertEquals(listOf(Call("", MarketFilters(), 1)), src.calls)
        assertEquals("", vm.state.value.query)
    }

    @Test
    fun `filters survive while the ViewModel lives (detail and back)`() = runTest(dispatcher) {
        val src = FakeSource()
        val vm = newVm(src)
        vm.openFilters(); vm.editDraft { it.copy(sort = "price_desc") }; vm.applyDraft(); advanceUntilIdle()
        // Navigating to a detail keeps the back-stack entry and its ViewModel: state is unchanged.
        assertEquals("price_desc", vm.state.value.filters.sort)
        vm.openFilters()
        assertEquals("price_desc", vm.state.value.draft!!.sort)
    }

    @Test
    fun `loadMore pages until the server total and then stops`() = runTest(dispatcher) {
        val src = FakeSource().apply { total = 2 }
        val vm = newVm(src)
        vm.loadMore(); advanceUntilIdle()
        assertEquals(2, vm.state.value.items.size)
        assertFalse(vm.state.value.hasMore)
        val before = src.calls.size
        vm.loadMore(); advanceUntilIdle()
        assertEquals(before, src.calls.size)
    }

    @Test
    fun `error keeps the message, offline flag and allows retry`() = runTest(dispatcher) {
        val src = FakeSource().apply { failure = AppError.Offline(java.io.IOException("x")) }
        val vm = newVm(src)
        assertNotNull(vm.state.value.error)
        assertTrue(vm.state.value.offline)
        src.failure = null
        vm.retry(); advanceUntilIdle()
        assertNull(vm.state.value.error)
        assertEquals(1, vm.state.value.items.size)
    }

    @Test
    fun `empty result with criteria is reported as empty`() = runTest(dispatcher) {
        val src = FakeSource().apply { total = 0 }
        val vm = newVm(src)
        assertTrue(vm.state.value.isEmpty)
        assertFalse(vm.state.value.hasCriteria)
    }

    // ---- A-3 (review 2026-11-22): races between the search debounce, refresh and loadMore ----

    /** Every request suspends until the test answers it; items are tagged "query/page" to detect mixing. */
    private class GatedSource : MarketplaceSource {
        val calls = mutableListOf<Call>()
        val pending = mutableListOf<Pair<Call, CompletableDeferred<Unit>>>()
        var total = 10
        var gated = false
        override suspend fun categories() = Result.success(emptyList<Category>())
        override suspend fun materials(query: String, filters: MarketFilters, page: Int): Result<Page<Material>> {
            val call = Call(query, filters, page)
            calls += call
            if (gated) CompletableDeferred<Unit>().also { pending += call to it }.await()
            return Result.success(Page(listOf(Material(id = "$query/$page", title = "$query/$page", price = 10_000)), page, total, pageSize = 1))
        }
        fun answer(call: Call) {
            val i = pending.indexOfFirst { it.first == call }
            check(i >= 0) { "no pending request $call; pending=${pending.map { it.first }}" }
            pending.removeAt(i).second.complete(Unit)
        }
    }

    private fun TestScope.newVm(src: GatedSource): MarketplaceViewModel {
        val vm = MarketplaceViewModel(src)
        advanceUntilIdle()
        src.calls.clear()
        src.gated = true
        return vm
    }

    private fun MarketplaceViewModel.ids() = state.value.items.map { it.id }

    @Test
    fun `loadMore during the search debounce does not request a page of the half-typed query`() = runTest(dispatcher) {
        val src = GatedSource()
        val vm = newVm(src)
        vm.onQuery("angka")
        vm.loadMore()            // list still shows the old results; nearEnd may fire before the debounce
        runCurrent()
        assertTrue("no page request while the debounce is pending: ${src.calls}", src.calls.isEmpty())
        advanceTimeBy(SEARCH_DEBOUNCE_MS + 1); runCurrent()
        assertEquals(listOf(Call("angka", MarketFilters(), 1)), src.calls)
        src.answer(Call("angka", MarketFilters(), 1)); runCurrent()
        assertEquals(listOf("angka/1"), vm.ids())
        assertEquals(1, vm.state.value.page)
    }

    @Test
    fun `a stale loadMore response that arrives after a reset is dropped`() = runTest(dispatcher) {
        val src = GatedSource()
        val vm = newVm(src)
        vm.loadMore(); runCurrent()                       // page 2 of "" in flight
        assertEquals(listOf(Call("", MarketFilters(), 2)), src.calls)
        vm.removeFilter(FilterKey.SORT)                   // no-op (sort is default): must not disturb anything
        vm.openFilters(); vm.editDraft { it.copy(sort = "popular") }; vm.applyDraft(); runCurrent()
        val popular = MarketFilters(sort = "popular")
        // The old page arrives after the reset, then the new first page.
        if (src.pending.any { it.first.page == 2 }) { src.answer(Call("", MarketFilters(), 2)); runCurrent() }
        src.answer(Call("", popular, 1)); runCurrent()
        assertEquals(listOf("/1"), vm.ids())
        assertEquals(1, vm.state.value.page)
        assertFalse(vm.state.value.loading)
    }

    @Test
    fun `typing again after loadMore leaves exactly one refresh (no orphaned debounce)`() = runTest(dispatcher) {
        val src = GatedSource()
        val vm = newVm(src)
        vm.onQuery("a")
        vm.loadMore()
        vm.onQuery("ab")
        advanceTimeBy(SEARCH_DEBOUNCE_MS * 2); runCurrent()
        assertEquals("one request for the final query", listOf(Call("ab", MarketFilters(), 1)), src.calls)
        src.pending.toList().forEach { src.answer(it.first) }; runCurrent()
        assertEquals(listOf("ab/1"), vm.ids())
    }

    @Test
    fun `debounced refresh racing an in-flight loadMore keeps pages in order`() = runTest(dispatcher) {
        val src = GatedSource()
        val vm = newVm(src)
        vm.loadMore(); runCurrent()                       // page 2 of "" in flight
        vm.onQuery("angka")
        advanceTimeBy(SEARCH_DEBOUNCE_MS + 1); runCurrent()
        // Answer whatever old-page request is still waiting first, then the new first page.
        src.pending.filter { it.first.page == 2 }.forEach { src.answer(it.first) }; runCurrent()
        src.answer(Call("angka", MarketFilters(), 1)); runCurrent()
        assertEquals(listOf("angka/1"), vm.ids())
        assertEquals(1, vm.state.value.page)
        vm.loadMore(); runCurrent()
        assertEquals(Call("angka", MarketFilters(), 2), src.calls.last())
        src.answer(Call("angka", MarketFilters(), 2)); runCurrent()
        assertEquals(listOf("angka/1", "angka/2"), vm.ids())
    }
}
