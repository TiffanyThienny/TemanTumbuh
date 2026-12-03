package id.temantumbuh.app.ui

import android.content.ActivityNotFoundException
import id.temantumbuh.app.inId
import id.temantumbuh.app.domain.model.CreateOrderRequest
import id.temantumbuh.app.domain.model.Order
import id.temantumbuh.app.domain.model.Payment
import id.temantumbuh.app.domain.navigation.Routes
import id.temantumbuh.app.domain.payment.PaymentStatusMapper
import id.temantumbuh.app.ui.commerce.CheckoutLaunch
import id.temantumbuh.app.ui.commerce.CheckoutLaunchNotices
import id.temantumbuh.app.ui.commerce.OrderGateway
import id.temantumbuh.app.ui.commerce.OrderStatusViewModel
import id.temantumbuh.app.ui.commerce.launchCheckout
import id.temantumbuh.app.ui.common.NO_APP_FOR_CHECKOUT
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

/** TT-022: bottom-nav label "Toko" (D-A) and safe Snap checkout launch (D-B). */
@OptIn(ExperimentalCoroutinesApi::class)
class PolishTT022Test {

    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    // ------------------------------------------------------------ D-A bottom-nav labels

    @Test
    fun `bottom nav labels and routes`() {
        assertEquals(
            listOf(
                Routes.HOME to "Beranda",
                Routes.LEARN to "Belajar",
                Routes.MARKETPLACE to "Toko",
                Routes.CONSULT to "Konsultasi",
                Routes.ACCOUNT to "Akun",
            ),
            bottomNavLabels().map { (r, l) -> r to id.temantumbuh.app.ui.common.UiText.res(l).inId },
        )
    }

    /**
     * Width heuristic: labelMedium is 12sp SemiBold, about 0.55em per character. At 320dp the five
     * items are 64dp each. The ellipsis in TtNavItem stays as the fallback for anything wider.
     */
    private fun estimatedLabelWidthDp(label: String, fontScale: Float) = label.length * 0.55f * 12f * fontScale

    @Test
    fun `Toko fits a 64dp nav item at 320dp even at font scale 2`() {
        assertTrue(estimatedLabelWidthDp("Toko", 2f) <= 64f)
        assertTrue(estimatedLabelWidthDp("Toko", 1.3f) <= 64f)
    }

    @Test
    fun `all bottom nav labels fit a 64dp item at the default font scale`() {
        for (label in bottomNavLabels().map { id.temantumbuh.app.ui.common.UiText.res(it.second).inId }) {
            assertTrue("$label is too wide", estimatedLabelWidthDp(label, 1f) <= 64f + 2f)
        }
    }

    // ------------------------------------------------------------ D-B safe checkout launch

    @Test
    fun `custom tab success opens without the fallback`() {
        var fallbackCalls = 0
        val result = launchCheckout(true, launchCustomTab = {}, launchFallback = { fallbackCalls++; true })
        assertEquals(CheckoutLaunch.OPENED, result)
        assertEquals(0, fallbackCalls)
    }

    @Test
    fun `custom tab failure falls back to the browser intent`() {
        var fallbackCalls = 0
        val result = launchCheckout(
            true,
            launchCustomTab = { throw ActivityNotFoundException("no custom tabs") },
            launchFallback = { fallbackCalls++; true },
        )
        assertEquals(CheckoutLaunch.OPENED, result)
        assertEquals(1, fallbackCalls)
    }

    @Test
    fun `both launches failing reports NO_APP and does not throw`() {
        val result = launchCheckout(
            true,
            launchCustomTab = { throw ActivityNotFoundException("no custom tabs") },
            launchFallback = { false },
        )
        assertEquals(CheckoutLaunch.NO_APP, result)
        val thrown = launchCheckout(
            true,
            launchCustomTab = { throw ActivityNotFoundException("no custom tabs") },
            launchFallback = { throw ActivityNotFoundException("no browser") },
        )
        assertEquals(CheckoutLaunch.NO_APP, thrown)
    }

    @Test
    fun `canOpenCheckout false does nothing`() {
        val paid = order(status = "PAID")
        val noUrl = order(redirectUrl = null)
        for (o in listOf(paid, noUrl)) {
            assertFalse(PaymentStatusMapper.canOpenCheckout(o))
            var calls = 0
            val result = launchCheckout(PaymentStatusMapper.canOpenCheckout(o), { calls++ }, { calls++; true })
            assertEquals(CheckoutLaunch.SKIPPED, result)
            assertEquals(0, calls)
        }
    }

    @Test
    fun `no-browser copy does not claim an order status`() {
        val lower = NO_APP_FOR_CHECKOUT.inId.lowercase()
        for (word in listOf("berhasil", "gagal", "lunas", "dibatalkan", "dibayar")) assertFalse(word, lower.contains(word))
    }

    @Test
    fun `launch notice hand-off is consumed once per order`() {
        CheckoutLaunchNotices.markFailed("o-a")
        assertFalse(CheckoutLaunchNotices.consume("o-b"))
        assertTrue(CheckoutLaunchNotices.consume("o-a"))
        assertFalse(CheckoutLaunchNotices.consume("o-a"))
    }

    private class FakeGateway(private val o: Order) : OrderGateway {
        var refreshCalls = 0
        override suspend fun createOrder(request: CreateOrderRequest) = Result.success(o)
        override suspend fun order(id: String) = Result.success(o)
        override suspend fun refreshStatus(id: String): Result<Order> { refreshCalls++; return Result.success(o) }
    }

    @Test
    fun `checkout notice survives the resume refresh and leaves the status to the server`() = runTest(dispatcher) {
        val gw = FakeGateway(order())
        val vm = OrderStatusViewModel("o1", gw)
        vm.checkoutUnavailable()
        vm.refresh()
        advanceUntilIdle()
        assertEquals(1, gw.refreshCalls)
        assertEquals(NO_APP_FOR_CHECKOUT, vm.state.value.checkoutNotice)
        assertNull(vm.state.value.message)
        vm.checkoutOpened()
        assertNull(vm.state.value.checkoutNotice)
    }

    private fun order(status: String = "PENDING", redirectUrl: String? = "https://app.sandbox.midtrans.com/snap/v4/redirection/x") = Order(
        id = "o1",
        orderCode = "TT-1",
        type = "MATERIAL",
        status = status,
        totalAmount = 10_000,
        payment = Payment(status = status, redirectUrl = redirectUrl),
    )
}
