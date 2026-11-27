package id.temantumbuh.app.domain.payment

import id.temantumbuh.app.domain.model.Order

/** UI state for the payment status screen. Driven ONLY by server order status, never by the redirect. */
sealed interface PaymentStatusUi {
    data class Pending(val order: Order) : PaymentStatusUi
    data class Paid(val order: Order) : PaymentStatusUi
    data class Failed(val order: Order, val reason: String) : PaymentStatusUi
    data class Refunded(val order: Order) : PaymentStatusUi
}

object PaymentStatusMapper {
    fun map(order: Order): PaymentStatusUi = when (order.status) {
        "PAID" -> PaymentStatusUi.Paid(order)
        "REFUNDED" -> PaymentStatusUi.Refunded(order)
        "FAILED" -> PaymentStatusUi.Failed(order, "Pembayaran gagal.")
        "EXPIRED" -> PaymentStatusUi.Failed(order, "Waktu pembayaran habis.")
        "CANCELLED" -> PaymentStatusUi.Failed(order, "Pembayaran dibatalkan.")
        else -> PaymentStatusUi.Pending(order) // PENDING and any unknown status stay pending
    }

    /** Redirect URL may only be opened while the server says PENDING. */
    fun canOpenCheckout(order: Order): Boolean =
        order.status == "PENDING" && !order.payment?.redirectUrl.isNullOrBlank()
}
