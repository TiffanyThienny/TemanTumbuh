package id.temantumbuh.app.ui.commerce

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.data.api.userMessage
import id.temantumbuh.app.domain.model.CreateOrderRequest
import id.temantumbuh.app.domain.model.Order
import id.temantumbuh.app.domain.payment.PaymentStatusMapper
import id.temantumbuh.app.domain.payment.PaymentStatusUi
import id.temantumbuh.app.ui.common.NO_APP_FOR_CHECKOUT
import id.temantumbuh.app.ui.common.UiState
import id.temantumbuh.app.ui.common.toErrorState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Narrow port so the ViewModels can be unit-tested with a fake. */
interface OrderGateway {
    suspend fun createOrder(request: CreateOrderRequest): Result<Order>
    suspend fun order(id: String): Result<Order>
    suspend fun refreshStatus(id: String): Result<Order>
}

class CommerceOrderGateway(private val repo: id.temantumbuh.app.data.repository.CommerceRepository) : OrderGateway {
    override suspend fun createOrder(request: CreateOrderRequest) = repo.createOrder(request)
    override suspend fun order(id: String) = repo.order(id)
    override suspend fun refreshStatus(id: String) = repo.refreshStatus(id)
}

/** Rebuilds the order request from an existing order's first item (used for "Coba Bayar Lagi"). */
fun retryRequestFor(order: Order): CreateOrderRequest? {
    val item = order.items.firstOrNull() ?: return null
    return when (order.type) {
        "MATERIAL" -> item.materialId?.let { CreateOrderRequest("MATERIAL", materialId = it) }
        "SUBSCRIPTION" -> item.planId?.let { CreateOrderRequest("SUBSCRIPTION", planId = it) }
        "CONSULTATION" -> item.bookingId?.let { CreateOrderRequest("CONSULTATION", bookingId = it) }
        else -> null
    }
}

data class OrderStatusState(
    val status: UiState<PaymentStatusUi> = UiState.Loading,
    val refreshing: Boolean = false,
    val message: String? = null,
    /**
     * Shown when the Snap page could not be opened on this device (TT-022 D-B). Kept separate from
     * [message] so the ON_RESUME refresh does not hide it; it never describes the order status.
     */
    val checkoutNotice: String? = null,
)

/**
 * One-shot hand-off of "the Snap page could not be opened" for an order whose status screen was
 * just navigated to (checkout and "Coba Bayar Lagi" navigate first, then launch). UI-only state.
 */
object CheckoutLaunchNotices {
    private val _failed = MutableStateFlow<Set<String>>(emptySet())
    val failed: StateFlow<Set<String>> = _failed

    fun markFailed(orderId: String) = _failed.update { it + orderId }

    /** Returns true once if [orderId] was marked, and clears the mark. */
    fun consume(orderId: String): Boolean {
        var hit = false
        _failed.update { set -> hit = orderId in set; set - orderId }
        return hit
    }
}

/**
 * Payment status screen. The UI is driven ONLY by the server's order status:
 * every return from Midtrans (ON_RESUME) and "Periksa Status" call POST /orders/{id}/refresh-status.
 */
class OrderStatusViewModel(private val orderId: String, private val gateway: OrderGateway) : ViewModel() {
    private val _state = MutableStateFlow(OrderStatusState())
    val state: StateFlow<OrderStatusState> = _state

    /** Emits a newly created order whose Snap page should be opened. */
    private val _openCheckout = MutableSharedFlow<Order>(extraBufferCapacity = 1)
    val openCheckout: SharedFlow<Order> = _openCheckout

    fun refresh() {
        if (_state.value.refreshing) return
        _state.update { it.copy(refreshing = true, message = null) }
        viewModelScope.launch {
            val result = gateway.refreshStatus(orderId).recoverCatching { e ->
                // Provider unreachable: still show the last server-side state (GET) rather than guessing.
                if (e is AppError.Api && e.code == "PAYMENT_PROVIDER_ERROR") gateway.order(orderId).getOrThrow() else throw e
            }
            result.fold(
                onSuccess = { o -> _state.update { it.copy(status = UiState.Success(PaymentStatusMapper.map(o)), refreshing = false) } },
                onFailure = { e ->
                    _state.update {
                        if (it.status is UiState.Success) it.copy(refreshing = false, message = e.userMessage)
                        else it.copy(status = e.toErrorState(), refreshing = false)
                    }
                },
            )
        }
    }

    /** The Snap page could not be opened (no browser). Does not touch the order status. */
    fun checkoutUnavailable() = _state.update { it.copy(checkoutNotice = NO_APP_FOR_CHECKOUT) }

    /** The Snap page was opened again; drop an earlier "could not open" notice. */
    fun checkoutOpened() = _state.update { it.copy(checkoutNotice = null) }

    fun retryPayment() {
        val current = (_state.value.status as? UiState.Success)?.data ?: return
        val order = when (current) {
            is PaymentStatusUi.Failed -> current.order
            else -> return
        }
        val req = retryRequestFor(order) ?: return
        if (_state.value.refreshing) return
        _state.update { it.copy(refreshing = true) }
        viewModelScope.launch {
            gateway.createOrder(req).fold(
                onSuccess = { o -> _state.update { it.copy(refreshing = false) }; _openCheckout.tryEmit(o) },
                onFailure = { e -> _state.update { it.copy(refreshing = false, message = e.userMessage) } },
            )
        }
    }
}

data class CheckoutSummary(val title: String, val price: Long, val subtitle: String? = null)

data class CheckoutState(
    val summary: UiState<CheckoutSummary> = UiState.Loading,
    val paying: Boolean = false,
    val error: String? = null,
)

class CheckoutViewModel(
    private val request: CreateOrderRequest,
    private val loadSummary: suspend () -> Result<CheckoutSummary>,
    private val gateway: OrderGateway,
) : ViewModel() {
    private val _state = MutableStateFlow(CheckoutState())
    val state: StateFlow<CheckoutState> = _state
    private val _created = MutableSharedFlow<Order>(extraBufferCapacity = 1)
    val created: SharedFlow<Order> = _created

    init { load() }

    fun load() {
        _state.update { it.copy(summary = UiState.Loading) }
        viewModelScope.launch {
            _state.update { s -> s.copy(summary = loadSummary().fold({ UiState.Success(it) }, { it.toErrorState() })) }
        }
    }

    /** Guarded against double taps: only one create-order call in flight. */
    fun pay() {
        if (_state.value.paying) return
        _state.update { it.copy(paying = true, error = null) }
        viewModelScope.launch {
            gateway.createOrder(request).fold(
                onSuccess = { o -> _created.tryEmit(o) },
                onFailure = { e ->
                    val msg = if (e is AppError.Api && e.code == "ALREADY_OWNED") "Kamu sudah memiliki materi ini." else e.userMessage
                    _state.update { it.copy(paying = false, error = msg) }
                },
            )
        }
    }

    fun navigated() = _state.update { it.copy(paying = false) }
}
