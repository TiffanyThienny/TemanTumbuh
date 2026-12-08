package id.temantumbuh.app.ui.commerce

import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.inId
import id.temantumbuh.app.data.demo.Hybrid
import id.temantumbuh.app.data.demo.MaterialAccessView
import id.temantumbuh.app.data.demo.MergedLibraryItem
import id.temantumbuh.app.data.demo.MergedOrder
import id.temantumbuh.app.data.demo.MergedSubscription
import id.temantumbuh.app.data.demo.OrderSort
import id.temantumbuh.app.data.demo.OrderStatusGroup
import id.temantumbuh.app.data.demo.SimOrder
import id.temantumbuh.app.domain.model.CreateOrderRequest
import id.temantumbuh.app.domain.model.LibraryItem
import id.temantumbuh.app.domain.model.Material
import id.temantumbuh.app.domain.model.MaterialAccess
import id.temantumbuh.app.domain.model.Order
import id.temantumbuh.app.domain.model.OrderItem
import id.temantumbuh.app.domain.model.Plan
import id.temantumbuh.app.domain.model.Subscription
import id.temantumbuh.app.domain.navigation.Routes
import id.temantumbuh.app.ui.common.UiState
import id.temantumbuh.app.ui.components.DatePreset
import id.temantumbuh.app.ui.components.DateRangeSelection
import id.temantumbuh.app.ui.marketplace.LIBRARY_TAB_BOUGHT
import id.temantumbuh.app.ui.marketplace.LIBRARY_TAB_SUBSCRIPTION
import id.temantumbuh.app.ui.marketplace.LibraryFilters
import id.temantumbuh.app.ui.marketplace.LibrarySort
import id.temantumbuh.app.ui.marketplace.LibraryViewModel
import id.temantumbuh.app.ui.marketplace.MaterialAccessKind
import id.temantumbuh.app.ui.marketplace.MaterialDetailViewModel
import id.temantumbuh.app.ui.marketplace.PurchaseKind
import id.temantumbuh.app.ui.marketplace.accessKind
import id.temantumbuh.app.ui.marketplace.accessTagLabel
import id.temantumbuh.app.ui.marketplace.canDownload
import id.temantumbuh.app.ui.marketplace.isSimulated
import id.temantumbuh.app.ui.marketplace.libraryTab
import id.temantumbuh.app.ui.marketplace.libraryTypes
import id.temantumbuh.app.ui.marketplace.planDisplayName
import id.temantumbuh.app.ui.marketplace.purchaseOptions
import id.temantumbuh.app.ui.marketplace.visibleLibrary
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

/** TT-027 S3: Toko logic (monthly only, access overlay, simulated checkout, history and library filters). */
@OptIn(ExperimentalCoroutinesApi::class)
class StoreTT027Test {
    private val dispatcher = StandardTestDispatcher()
    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private val monthly = Plan(id = "p-m", name = "Bulanan", price = 49_000, durationDays = 30)
    private val annual = Plan(id = "p-y", name = "Tahunan", price = 399_000, durationDays = 365)
    private fun material(price: Long = 18_000, eligible: Boolean = true, access: MaterialAccess? = null) =
        Material(id = "m1", title = "Cerita Rutinitas Pagi", price = price, subscriptionEligible = eligible, access = access)

    private fun order(id: String, type: String, status: String, amount: Long, at: String, sim: Boolean = false) =
        MergedOrder(Order(id, id, type, status, amount, items = listOf(OrderItem(type, "Item $id", amount)), createdAt = at), sim)

    private val noAccess = MaterialAccessView(owned = false, viaSubscription = false, isSimulated = false, canDownloadFromServer = false)

    private class FakePort(
        var materialResult: Result<Material>,
        var planList: List<Plan>,
        var access: MaterialAccessView,
        var orderList: Hybrid<MergedOrder> = Hybrid(emptyList()),
        var libraryList: Hybrid<MergedLibraryItem> = Hybrid(emptyList()),
    ) : CommercePort {
        override val demoEnabled = true
        var purchases = 0
        var subscriptions = 0
        override suspend fun material(id: String) = materialResult
        override suspend fun plans() = Result.success(planList)
        override suspend fun accessFor(material: Material) = access
        override suspend fun accessFor(materials: List<Material>) = materials.associate { it.id to access }
        override suspend fun orders() = orderList
        override suspend fun library() = libraryList
        override suspend fun currentSubscription() = Result.success<MergedSubscription?>(null)
        override suspend fun subscriptionHistory() = Result.success(emptyList<Subscription>())
        override suspend fun simulatePurchase(material: Material): Result<MergedOrder> {
            purchases++
            return Result.success(MergedOrder(Order("SIM-20261129-0001", "SIM-20261129-0001", "MATERIAL", SimOrder.STATUS_SIMULATED_PAID, material.price), true))
        }
        override suspend fun simulateSubscription(plan: Plan): Result<MergedOrder> {
            subscriptions++
            return Result.success(MergedOrder(Order("SIM-20261129-0002", "SIM-20261129-0002", "SUBSCRIPTION", SimOrder.STATUS_SIMULATED_PAID, plan.price), true))
        }
    }

    // ---- C1: monthly only

    @Test
    fun `only monthly plans are offered`() {
        assertEquals(listOf(monthly), monthlyPlans(listOf(annual, monthly)))
        assertFalse(isMonthlyPlan(monthly.copy(isActive = false)))
        assertEquals("Langganan Bulanan", planDisplayName(monthly).inId)
        assertEquals("Langganan Premium", planDisplayName(monthly.copy(name = "Langganan Premium")).inId)
    }

    @Test
    fun `yearly plans are listed separately with a per-month price`() {
        val yearly = annual.copy(durationDays = 365, price = 990_000)
        assertEquals(listOf(yearly), yearlyPlans(listOf(yearly, monthly, annual.copy(durationDays = 90))))
        assertFalse(isYearlyPlan(yearly.copy(isActive = false)))
        assertFalse(isYearlyPlan(monthly))
        assertEquals(82_500L, monthlyEquivalent(yearly))
        assertEquals(monthly.price.toLong(), monthlyEquivalent(monthly))
    }

    @Test
    fun `purchase options are one-time plus the monthly plan only`() {
        val both = purchaseOptions(material(), monthly)
        assertEquals(listOf(PurchaseKind.ONE_TIME, PurchaseKind.MONTHLY), both.map { it.kind })
        assertEquals(Routes.checkout("MATERIAL", "m1"), both[0].route)
        assertEquals(Routes.checkout("SUBSCRIPTION", "p-m"), both[1].route)
        assertEquals(listOf(PurchaseKind.ONE_TIME), purchaseOptions(material(eligible = false), monthly).map { it.kind })
        assertEquals(listOf(PurchaseKind.MONTHLY), purchaseOptions(material(price = 0), monthly).map { it.kind })
        // An annual plan is never offered, even if passed in.
        assertEquals(listOf(PurchaseKind.ONE_TIME), purchaseOptions(material(), annual).map { it.kind })
        assertTrue(purchaseOptions(material(price = 0, eligible = false), monthly).isEmpty())
    }

    // ---- access overlay (server wins)

    @Test
    fun `server access wins and simulated access is labelled and never downloadable`() {
        val simOwned = MaterialAccessView(owned = true, viaSubscription = false, isSimulated = true, canDownloadFromServer = false)
        val simSub = MaterialAccessView(owned = false, viaSubscription = true, isSimulated = true, canDownloadFromServer = false)
        assertEquals(MaterialAccessKind.SERVER_OWNED, accessKind(material(access = MaterialAccess(owned = true, canDownload = true)), simOwned))
        assertEquals(MaterialAccessKind.SIMULATED_OWNED, accessKind(material(), simOwned))
        assertEquals(MaterialAccessKind.SIMULATED_SUBSCRIPTION, accessKind(material(), simSub))
        assertEquals(MaterialAccessKind.NONE, accessKind(material(), noAccess))
        assertEquals(MaterialAccessKind.NONE, accessKind(material(), null))
        assertTrue(MaterialAccessKind.SIMULATED_OWNED.isSimulated)
        assertFalse(MaterialAccessKind.SIMULATED_OWNED.canDownload)
        assertTrue(MaterialAccessKind.SERVER_SUBSCRIPTION.canDownload)
        assertEquals("Dimiliki", accessTagLabel(MaterialAccessKind.SIMULATED_OWNED)?.inId)
        assertNull(accessTagLabel(MaterialAccessKind.NONE)?.inId)
    }

    // ---- transaction history

    @Test
    fun `history filters by type, status group, simulated and date, and sorts by amount`() {
        val items = listOf(
            order("o1", "MATERIAL", "PAID", 15_000, "2026-11-12T03:00:00Z"),
            order("o2", "CONSULTATION", "REFUNDED", 60_000, "2026-11-24T03:00:00Z"),
            order("o3", "MATERIAL", "EXPIRED", 22_000, "2026-11-23T03:00:00Z"),
            order("SIM-20261129-0001", "MATERIAL", SimOrder.STATUS_SIMULATED_PAID, 18_000, "2026-11-29T03:00:00Z", sim = true),
            order("o4", "SUBSCRIPTION", "PAID", 49_000, "2026-10-11T03:00:00Z"),
        )
        val today = LocalDate.of(2026, 11, 29)
        assertEquals(listOf("SIM-20261129-0001", "o2", "o3", "o1", "o4"), visibleOrders(items, OrderHistoryFilters(), today).map { it.order.id })
        assertEquals(listOf("SIM-20261129-0001", "o3", "o1"), visibleOrders(items, OrderHistoryFilters(type = "MATERIAL"), today).map { it.order.id })
        assertEquals(listOf("SIM-20261129-0001", "o1", "o4"), visibleOrders(items, OrderHistoryFilters(status = OrderStatusGroup.SUCCESS), today).map { it.order.id })
        assertEquals(listOf("SIM-20261129-0001"), visibleOrders(items, OrderHistoryFilters(simulatedOnly = true), today).map { it.order.id })
        assertEquals(listOf("o3"), visibleOrders(items, OrderHistoryFilters(status = OrderStatusGroup.FAILED), today).map { it.order.id })
        assertEquals(4, visibleOrders(items, OrderHistoryFilters(range = DateRangeSelection(DatePreset.LAST_30)), today).size)
        assertEquals(listOf("o2", "o4"), visibleOrders(items, OrderHistoryFilters(sort = OrderSort.AMOUNT_HIGH_FIRST), today).map { it.order.id }.take(2))
        assertEquals("o1", visibleOrders(items, OrderHistoryFilters(sort = OrderSort.AMOUNT_LOW_FIRST), today).first().order.id)
        assertFalse(OrderHistoryFilters(sort = OrderSort.OLDEST_FIRST).active)
        assertTrue(OrderHistoryFilters(simulatedOnly = true).active)
    }

    @Test
    fun `simulated orders never count as lunas`() {
        val rows = listOf(
            order("o1", "MATERIAL", "PAID", 15_000, "2026-11-12T03:00:00Z"),
            order("SIM-1", "MATERIAL", SimOrder.STATUS_SIMULATED_PAID, 18_000, "2026-11-29T03:00:00Z", sim = true),
        )
        assertEquals("2 transaksi · lunas Rp 15.000 · simulasi Rp 18.000", orderHistorySummary(rows).inId)
        assertEquals("1 transaksi · lunas Rp 15.000", orderHistorySummary(rows.take(1)).inId)
        assertTrue(isSimulatedOrderId("SIM-20261129-0001"))
        assertFalse(isSimulatedOrderId("TT-1"))
        assertEquals("Konsultasi", orderTypeLabel("CONSULTATION").inId)
        assertEquals(Routes.LIBRARY, orderTargetRoute(rows[1].order))
    }

    @Test
    fun `demo purchase errors are plain Indonesian`() {
        fun api(code: String) = AppError.Api(httpStatus = 0, code = code, message = "raw")
        assertTrue(demoPurchaseErrorMessage(api("ALREADY_OWNED")).inId.startsWith("Kamu sudah memiliki"))
        assertTrue(demoPurchaseErrorMessage(api("PLAN_NOT_AVAILABLE")).inId.contains("Langganan Bulanan"))
        assertTrue(demoPurchaseErrorMessage(api("NOT_PURCHASABLE")).inId.contains("tidak dijual satuan"))
        assertEquals("raw", demoPurchaseErrorMessage(api("OTHER")).inId)
    }

    // ---- simulated checkout

    @Test
    fun `simulated material purchase goes review, success with a SIM order, once`() = runTest(dispatcher) {
        val port = FakePort(Result.success(material()), listOf(monthly), noAccess)
        val vm = DemoCheckoutViewModel("MATERIAL", "m1", port)
        advanceUntilIdle()
        assertEquals(DemoCheckoutStep.REVIEW, vm.state.value.step)
        vm.pay(); vm.pay()
        assertEquals(DemoCheckoutStep.WAITING, vm.state.value.step)
        advanceUntilIdle()
        assertEquals(DemoCheckoutStep.SUCCESS, vm.state.value.step)
        assertEquals(1, port.purchases)
        assertTrue(vm.state.value.order!!.isSimulated)
        assertTrue(vm.state.value.order!!.order.orderCode.startsWith("SIM-"))
    }

    @Test
    fun `already owned material is refused before paying`() = runTest(dispatcher) {
        val port = FakePort(Result.success(material()), listOf(monthly), noAccess.copy(owned = true, isSimulated = true))
        val vm = DemoCheckoutViewModel("MATERIAL", "m1", port)
        advanceUntilIdle()
        assertEquals(DemoCheckoutStep.FAILED, vm.state.value.step)
        assertEquals("ALREADY_OWNED", vm.state.value.errorCode)
        assertFalse(vm.state.value.canRetry)
        vm.pay(); advanceUntilIdle()
        assertEquals(0, port.purchases)
    }

    @Test
    fun `annual plan cannot be bought, monthly can`() = runTest(dispatcher) {
        val port = FakePort(Result.success(material()), listOf(monthly, annual), noAccess)
        val yearly = DemoCheckoutViewModel("SUBSCRIPTION", "p-y", port)
        advanceUntilIdle()
        assertEquals("PLAN_NOT_AVAILABLE", yearly.state.value.errorCode)
        yearly.pay(); advanceUntilIdle()
        assertEquals(0, port.subscriptions)

        val month = DemoCheckoutViewModel("SUBSCRIPTION", "p-m", port)
        advanceUntilIdle()
        month.pay(); advanceUntilIdle()
        assertEquals(DemoCheckoutStep.SUCCESS, month.state.value.step)
        assertEquals(1, port.subscriptions)
    }

    @Test
    fun `read-only gateway reads the status with GET and never creates an order`() = runTest(dispatcher) {
        val calls = mutableListOf<String>()
        val o = Order("o1", "TT-1", "MATERIAL", "PENDING", 1)
        val delegate = object : OrderGateway {
            override suspend fun createOrder(request: CreateOrderRequest): Result<Order> { calls += "create"; return Result.success(o) }
            override suspend fun order(id: String): Result<Order> { calls += "get"; return Result.success(o) }
            override suspend fun refreshStatus(id: String): Result<Order> { calls += "refresh"; return Result.success(o) }
        }
        val g = ReadOnlyOrderGateway(delegate)
        g.refreshStatus("o1")
        assertTrue(g.createOrder(CreateOrderRequest("MATERIAL", materialId = "m1")).isFailure)
        assertEquals(listOf("get"), calls)
    }

    // ---- history / library view models

    @Test
    fun `history shows local orders with a banner when the server fails`() = runTest(dispatcher) {
        val sim = order("SIM-1", "MATERIAL", SimOrder.STATUS_SIMULATED_PAID, 18_000, "2026-11-29T03:00:00Z", sim = true)
        val port = FakePort(Result.success(material()), emptyList(), noAccess, orderList = Hybrid(listOf(sim), AppError.Offline()))
        val vm = OrderHistoryViewModel(port)
        advanceUntilIdle()
        assertTrue(vm.state.value.serverFailed)
        assertNull(vm.state.value.error)
        assertEquals(1, vm.state.value.items.size)

        port.orderList = Hybrid(emptyList(), AppError.Offline())
        vm.load(); advanceUntilIdle()
        assertTrue(vm.state.value.error != null)
        assertTrue(vm.state.value.offline)
    }

    @Test
    fun `library tabs, type filter and sort`() = runTest(dispatcher) {
        fun lib(id: String, title: String, source: String, type: String, at: String, sim: Boolean = false) =
            MergedLibraryItem(LibraryItem(Material(id = id, title = title, materialType = type), source, at), sim)
        val items = listOf(
            lib("a", "Lembar Angka", "PURCHASE", "PDF", "2026-11-12T03:00:00Z"),
            lib("b", "Cerita Pagi", "SIMULATED_PURCHASE", "PDF", "2026-11-29T03:00:00Z", sim = true),
            lib("c", "Lagu Huruf", "PURCHASE", "AUDIO", "2026-11-16T03:00:00Z"),
            lib("d", "Video Warna", "SUBSCRIPTION", "VIDEO", "2026-11-20T03:00:00Z"),
        )
        assertEquals(LIBRARY_TAB_BOUGHT, libraryTab(items[1]))
        assertEquals(LIBRARY_TAB_SUBSCRIPTION, libraryTab(items[3]))
        assertEquals(listOf("b", "c", "a"), visibleLibrary(items, LibraryFilters()).map { it.item.material.id })
        assertEquals(listOf("b", "c", "a"), visibleLibrary(items, LibraryFilters(sort = LibrarySort.TITLE)).map { it.item.material.id })
        assertEquals(listOf("b", "a"), visibleLibrary(items, LibraryFilters(type = "pdf")).map { it.item.material.id })
        assertEquals(listOf("d"), visibleLibrary(items, LibraryFilters(tab = LIBRARY_TAB_SUBSCRIPTION)).map { it.item.material.id })
        assertEquals(listOf("AUDIO", "PDF"), libraryTypes(items, LIBRARY_TAB_BOUGHT))
        assertFalse(items[1].canDownloadFromServer)

        val port = FakePort(Result.success(material()), emptyList(), noAccess, libraryList = Hybrid(items))
        val vm = LibraryViewModel(port)
        advanceUntilIdle()
        vm.setType("PDF"); vm.setTab(LIBRARY_TAB_SUBSCRIPTION)
        assertNull(vm.state.value.filters.type)
        assertEquals(4, vm.state.value.items.size)
    }

    @Test
    fun `material detail offers the monthly plan only and keeps the server record`() = runTest(dispatcher) {
        val port = FakePort(Result.success(material()), listOf(annual, monthly), noAccess)
        val vm = MaterialDetailViewModel("m1", port)
        advanceUntilIdle()
        assertTrue(vm.state.value.material is UiState.Success)
        assertEquals("p-m", vm.state.value.monthlyPlan?.id)
        assertEquals(MaterialAccessKind.NONE, vm.state.value.kind)

        port.access = MaterialAccessView(owned = true, viaSubscription = false, isSimulated = true, canDownloadFromServer = false)
        vm.refresh(); advanceUntilIdle()
        assertEquals(MaterialAccessKind.SIMULATED_OWNED, vm.state.value.kind)
    }
}
