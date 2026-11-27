package id.temantumbuh.app.domain.payment

import id.temantumbuh.app.domain.model.Order
import id.temantumbuh.app.domain.model.Payment
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentStatusMapperTest {

    private fun order(status: String, redirect: String? = "https://app.sandbox.midtrans.com/snap/v2/vtweb/x") =
        Order(id = "o1", orderCode = "TT-1", type = "MATERIAL", status = status, totalAmount = 10_000,
            payment = Payment(status = status, redirectUrl = redirect))

    @Test
    fun `each server status maps to its UI state`() {
        assertTrue(PaymentStatusMapper.map(order("PENDING")) is PaymentStatusUi.Pending)
        assertTrue(PaymentStatusMapper.map(order("PAID")) is PaymentStatusUi.Paid)
        assertTrue(PaymentStatusMapper.map(order("FAILED")) is PaymentStatusUi.Failed)
        assertTrue(PaymentStatusMapper.map(order("EXPIRED")) is PaymentStatusUi.Failed)
        assertTrue(PaymentStatusMapper.map(order("CANCELLED")) is PaymentStatusUi.Failed)
        assertTrue(PaymentStatusMapper.map(order("REFUNDED")) is PaymentStatusUi.Refunded)
    }

    @Test
    fun `only PAID is ever success`() {
        listOf("PENDING", "FAILED", "EXPIRED", "CANCELLED", "REFUNDED", "SETTLEMENT", "paid", "", "UNKNOWN").forEach {
            assertFalse("status $it must not be success", PaymentStatusMapper.map(order(it)) is PaymentStatusUi.Paid)
        }
    }

    @Test
    fun `unknown status stays pending`() {
        assertTrue(PaymentStatusMapper.map(order("SOMETHING_NEW")) is PaymentStatusUi.Pending)
    }

    @Test
    fun `checkout can open only while pending with a redirect url`() {
        assertTrue(PaymentStatusMapper.canOpenCheckout(order("PENDING")))
        assertFalse(PaymentStatusMapper.canOpenCheckout(order("PENDING", redirect = null)))
        assertFalse(PaymentStatusMapper.canOpenCheckout(order("PENDING", redirect = " ")))
        assertFalse(PaymentStatusMapper.canOpenCheckout(order("PAID")))
        assertFalse(PaymentStatusMapper.canOpenCheckout(order("EXPIRED")))
    }
}
