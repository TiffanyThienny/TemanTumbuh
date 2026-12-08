package id.temantumbuh.app.ui.commerce

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.ui.common.userMessage
import id.temantumbuh.app.data.demo.MergedOrder
import id.temantumbuh.app.data.demo.MergedSubscription
import id.temantumbuh.app.data.demo.OrderSort
import id.temantumbuh.app.data.demo.OrderStatusGroup
import id.temantumbuh.app.domain.model.CreateOrderRequest
import id.temantumbuh.app.domain.model.Material
import id.temantumbuh.app.domain.model.Order
import id.temantumbuh.app.domain.model.AccessInfo
import id.temantumbuh.app.domain.model.Plan
import id.temantumbuh.app.domain.model.Subscription
import id.temantumbuh.app.domain.payment.PaymentStatusMapper
import id.temantumbuh.app.domain.payment.PaymentStatusUi
import id.temantumbuh.app.ui.common.NO_APP_FOR_CHECKOUT
import id.temantumbuh.app.ui.common.UiState
import id.temantumbuh.app.ui.common.toErrorState
import id.temantumbuh.app.ui.components.DateRangeSelection
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import id.temantumbuh.app.R
import id.temantumbuh.app.ui.common.UiText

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
    val message: UiText? = null,
    /**
     * Shown when the Snap page could not be opened on this device (TT-022 D-B). Kept separate from
     * [message] so the ON_RESUME refresh does not hide it; it never describes the order status.
     */
    val checkoutNotice: UiText? = null,
    /**
     * TT-033: `refresh-status` failed and the screen shows the last server order from `GET /orders/{id}` instead.
     * A small, non-blocking notice; never means paid.
     */
    val refreshNotice: RefreshNotice? = null,
)

/** Notice shown when `refresh-status` failed but the server order could still be read (TT-033). */
data class RefreshNotice(val text: UiText, val canRetry: Boolean)

/**
 * Notice for a failed `POST /orders/{id}/refresh-status` (pure): PAYMENT_NOT_CONFIGURED says payment is not
 * active on the server (checking again does not help); any other failure says the status could not be checked
 * and offers "Periksa lagi".
 */
fun refreshFailureNotice(e: Throwable): RefreshNotice =
    if ((e as? AppError.Api)?.code == "PAYMENT_NOT_CONFIGURED") RefreshNotice(UiText.res(R.string.order_refresh_not_configured), canRetry = false)
    else RefreshNotice(UiText.res(R.string.order_refresh_failed), canRetry = true)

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
 * TT-033: when refresh-status fails for any reason (PAYMENT_NOT_CONFIGURED, provider or network error, ...), the
 * order is read with GET /orders/{id} and shown with a small notice; only when GET fails too is the error state
 * shown. The app never decides that an order is paid.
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
            val refreshed = gateway.refreshStatus(orderId)
            val refreshError = refreshed.exceptionOrNull()
            if (refreshError == null) {
                val o = refreshed.getOrThrow()
                _state.update { it.copy(status = UiState.Success(PaymentStatusMapper.map(o)), refreshing = false, refreshNotice = null) }
                return@launch
            }
            // Still show the last server-side state (GET) rather than guessing or failing the whole page.
            val notice = refreshFailureNotice(refreshError)
            gateway.order(orderId).fold(
                onSuccess = { o ->
                    _state.update { it.copy(status = UiState.Success(PaymentStatusMapper.map(o)), refreshing = false, refreshNotice = notice) }
                },
                onFailure = { e ->
                    _state.update {
                        if (it.status is UiState.Success) it.copy(refreshing = false, refreshNotice = notice)
                        else it.copy(status = e.toErrorState(), refreshing = false, refreshNotice = null)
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

/** [title] / [subtitle]: server texts as [UiText.Raw], app texts as resources. */
data class CheckoutSummary(val title: UiText, val price: Long, val subtitle: UiText? = null)

data class CheckoutState(
    val summary: UiState<CheckoutSummary> = UiState.Loading,
    val paying: Boolean = false,
    val error: UiText? = null,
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
                onFailure = { e -> _state.update { it.copy(paying = false, error = checkoutErrorMessage(e)) } },
            )
        }
    }

    fun navigated() = _state.update { it.copy(paying = false) }
}

/**
 * Message for a failed `POST /orders` (pure). PAYMENT_NOT_CONFIGURED is the backend's honest 503 when no
 * Midtrans Sandbox keys are set on the server (TT-029); nothing is charged and no order is paid.
 */
fun checkoutErrorMessage(e: Throwable): UiText = when ((e as? AppError.Api)?.code) {
    "ALREADY_OWNED" -> UiText.res(R.string.checkout_error_already_owned)
    "PAYMENT_NOT_CONFIGURED" -> UiText.res(R.string.checkout_error_not_configured)
    "PAYMENT_PROVIDER_ERROR" -> UiText.res(R.string.checkout_error_provider)
    "DEMO_READ_ONLY" -> UiText.res(R.string.checkout_error_demo)
    else -> e.userMessage
}

// ================================================================ demo mode (ADR 0017, TT-027 S3)

/**
 * Demo mode: server orders are only READ. `refresh-status` and `POST /orders` are writes the demo write
 * guard refuses, so the status comes from `GET /orders/{id}` and no new order is created. Never used with
 * demo mode off (the real Midtrans flow keeps [CommerceOrderGateway]).
 */
class ReadOnlyOrderGateway(private val delegate: OrderGateway) : OrderGateway {
    override suspend fun createOrder(request: CreateOrderRequest): Result<Order> =
        Result.failure(AppError.Api(httpStatus = 0, code = "DEMO_READ_ONLY", message = "DEMO_READ_ONLY", text = UiText.res(R.string.demo_checkout_no_new_payment)))
    override suspend fun order(id: String) = delegate.order(id)
    override suspend fun refreshStatus(id: String) = delegate.order(id)
}

enum class DemoCheckoutStep { REVIEW, WAITING, SUCCESS, FAILED }

/** What is bought in a simulated checkout; [material] / [plan] are the server records (prices from the server). */
data class DemoCheckoutItem(
    val type: String,
    /** Server title (material) or app text (subscription). */
    val title: UiText,
    val price: Long,
    val subtitle: UiText? = null,
    val material: Material? = null,
    val plan: Plan? = null,
)

data class DemoCheckoutState(
    val summary: UiState<DemoCheckoutItem> = UiState.Loading,
    val step: DemoCheckoutStep = DemoCheckoutStep.REVIEW,
    /** The simulated order (code `SIM-…`) after a successful simulated payment. */
    val order: MergedOrder? = null,
    val errorCode: String? = null,
    val message: UiText? = null,
) {
    /** "Coba bayar lagi" makes sense only for errors that may change (not for ALREADY_OWNED / not offered). */
    val canRetry: Boolean get() = step == DemoCheckoutStep.FAILED && errorCode !in FINAL_ERRORS

    companion object {
        val FINAL_ERRORS = setOf("ALREADY_OWNED", "NOT_PURCHASABLE", "PLAN_NOT_AVAILABLE", "DEMO_DISABLED")
    }
}

/**
 * Simulated purchase (A-08): review -> waiting -> success / failed. Calls only the local demo layer; nothing
 * is sent to a server and the result is labelled "Simulasi" (ADR 0017). Supports MATERIAL and SUBSCRIPTION.
 */
class DemoCheckoutViewModel(private val type: String, private val id: String, private val port: CommercePort) : ViewModel() {
    private val _state = MutableStateFlow(DemoCheckoutState())
    val state: StateFlow<DemoCheckoutState> = _state

    init { load() }

    fun load() {
        _state.value = DemoCheckoutState()
        viewModelScope.launch {
            if (type == ORDER_SUBSCRIPTION) loadPlan() else loadMaterial()
        }
    }

    private suspend fun loadMaterial() {
        port.material(id).fold(
            onSuccess = { m ->
                val item = DemoCheckoutItem(ORDER_MATERIAL, UiText.raw(m.title), m.price, m.teacher?.name?.let { UiText.res(R.string.checkout_buy_single_by, it) } ?: UiText.res(R.string.checkout_buy_single), material = m)
                val access = port.accessFor(m)
                _state.update {
                    when {
                        access.owned -> it.copy(summary = UiState.Success(item), step = DemoCheckoutStep.FAILED, errorCode = "ALREADY_OWNED", message = demoPurchaseErrorMessage(demoApiError("ALREADY_OWNED")))
                        m.price <= 0 -> it.copy(summary = UiState.Success(item), step = DemoCheckoutStep.FAILED, errorCode = "NOT_PURCHASABLE", message = demoPurchaseErrorMessage(demoApiError("NOT_PURCHASABLE")))
                        else -> it.copy(summary = UiState.Success(item))
                    }
                }
            },
            onFailure = { e -> _state.update { it.copy(summary = e.toErrorState()) } },
        )
    }

    private suspend fun loadPlan() {
        port.plans().fold(
            onSuccess = { plans ->
                val p = plans.firstOrNull { it.id == id }
                if (p == null) {
                    _state.update { it.copy(summary = UiState.Error(UiText.res(R.string.plan_not_found), offline = false)) }
                    return
                }
                val item = DemoCheckoutItem(ORDER_SUBSCRIPTION, UiText.res(R.string.checkout_subscription_title, p.name), p.price, UiText.res(R.string.checkout_subscription_subtitle, p.durationDays), plan = p)
                _state.update {
                    if (isMonthlyPlan(p) && p.price > 0) it.copy(summary = UiState.Success(item))
                    else it.copy(summary = UiState.Success(item), step = DemoCheckoutStep.FAILED, errorCode = "PLAN_NOT_AVAILABLE", message = demoPurchaseErrorMessage(demoApiError("PLAN_NOT_AVAILABLE")))
                }
            },
            onFailure = { e -> _state.update { it.copy(summary = e.toErrorState()) } },
        )
    }

    /** "Bayar (simulasi)". Guarded against double taps: one local call at a time. */
    fun pay() {
        val s = _state.value
        val item = (s.summary as? UiState.Success)?.data ?: return
        if (s.step != DemoCheckoutStep.REVIEW) return
        _state.update { it.copy(step = DemoCheckoutStep.WAITING, message = null, errorCode = null) }
        viewModelScope.launch {
            val result = when {
                item.plan != null -> port.simulateSubscription(item.plan)
                item.material != null -> port.simulatePurchase(item.material)
                else -> Result.failure(demoApiError("NOT_PURCHASABLE"))
            }
            result.fold(
                onSuccess = { o -> _state.update { it.copy(step = DemoCheckoutStep.SUCCESS, order = o) } },
                onFailure = { e -> _state.update { it.copy(step = DemoCheckoutStep.FAILED, errorCode = demoErrorCode(e), message = demoPurchaseErrorMessage(e)) } },
            )
        }
    }

    fun retry() {
        if (!_state.value.canRetry) return
        _state.update { it.copy(step = DemoCheckoutStep.REVIEW, message = null, errorCode = null) }
    }

    private fun demoApiError(code: String) = AppError.Api(httpStatus = 0, code = code, message = code)
}

/** Transaction history (A-10): `GET /me/orders` + simulated orders, filtered and sorted on the device. */
data class OrderHistoryUi(
    val loading: Boolean = true,
    /** Server failed and there is nothing local either: full error view. */
    val error: UiText? = null,
    val offline: Boolean = false,
    /** Server failed but local simulated orders are shown. */
    val serverFailed: Boolean = false,
    val items: List<MergedOrder> = emptyList(),
    val filters: OrderHistoryFilters = OrderHistoryFilters(),
    val demoEnabled: Boolean = false,
)

class OrderHistoryViewModel(private val port: CommercePort) : ViewModel() {
    private val _state = MutableStateFlow(OrderHistoryUi(demoEnabled = port.demoEnabled))
    val state: StateFlow<OrderHistoryUi> = _state

    init { load() }

    fun load() {
        _state.update { it.copy(loading = it.items.isEmpty(), error = null) }
        viewModelScope.launch {
            val h = port.orders()
            val err = h.serverError
            _state.update {
                if (err != null && h.items.isEmpty()) it.copy(loading = false, error = err.userMessage, offline = err is AppError.Offline, items = emptyList())
                else it.copy(loading = false, items = h.items, serverFailed = err != null, offline = err is AppError.Offline)
            }
        }
    }

    fun setType(type: String?) = _state.update { it.copy(filters = it.filters.copy(type = type)) }
    fun setStatus(group: OrderStatusGroup?) = _state.update { it.copy(filters = it.filters.copy(status = group)) }
    fun setSimulatedOnly(on: Boolean) = _state.update { it.copy(filters = it.filters.copy(simulatedOnly = on)) }
    fun setRange(range: DateRangeSelection) = _state.update { it.copy(filters = it.filters.copy(range = range)) }
    /** "Semua tanggal" (TT-033). */
    fun clearRange() = setRange(DateRangeSelection())
    fun setSort(sort: OrderSort) = _state.update { it.copy(filters = it.filters.copy(sort = sort)) }
    fun clearFilters() = _state.update { it.copy(filters = OrderHistoryFilters(sort = it.filters.sort)) }
}

/** Subscription screen data: server (or simulated) current subscription, monthly plans only, server history. */
data class SubscriptionUi(
    val current: MergedSubscription?,
    val plans: List<Plan>,
    val history: List<Subscription>,
    /** Plans the server lists that are hidden because they are neither monthly nor yearly; a count only. */
    val hiddenPlans: Int = 0,
    /** TT-040: what is open now (materials, AI, trial); null when it could not be read. */
    val access: AccessInfo? = null,
    /** TT-042: yearly plans, shown on the "Tahunan" tab. */
    val yearly: List<Plan> = emptyList(),
)

class SubscriptionViewModel(private val port: CommercePort) : ViewModel() {
    private val _state = MutableStateFlow<UiState<SubscriptionUi>>(UiState.Loading)
    val state: StateFlow<UiState<SubscriptionUi>> = _state
    val demoEnabled: Boolean get() = port.demoEnabled

    init { load() }

    fun load(showLoading: Boolean = true) {
        if (showLoading) _state.value = UiState.Loading
        viewModelScope.launch {
            val result = runCatching {
                coroutineScope {
                    val cur = async { port.currentSubscription() }
                    val plans = async { port.plans() }
                    val hist = async { port.subscriptionHistory() }
                    val access = async { port.access() }
                    val all = plans.await().getOrThrow()
                    val monthly = monthlyPlans(all)
                    val yearly = yearlyPlans(all)
                    SubscriptionUi(
                        cur.await().getOrThrow(), monthly, hist.await().getOrDefault(emptyList()), hiddenPlans = all.size - monthly.size - yearly.size,
                        access = access.await().getOrNull(), yearly = yearly,
                    )
                }
            }
            _state.value = result.fold({ UiState.Success(it) }, { it.toErrorState() })
        }
    }
}
