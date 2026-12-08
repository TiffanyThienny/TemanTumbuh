package id.temantumbuh.app.ui.commerce

import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.ui.common.userMessage
import androidx.compose.runtime.Composable
import id.temantumbuh.app.data.demo.DemoCommerce
import id.temantumbuh.app.data.demo.DemoFilters
import id.temantumbuh.app.data.demo.MergedOrder
import id.temantumbuh.app.data.demo.OrderFilter
import id.temantumbuh.app.data.demo.OrderSort
import id.temantumbuh.app.data.demo.OrderStatusGroup
import id.temantumbuh.app.data.demo.SimOrderCodes
import id.temantumbuh.app.domain.JAKARTA
import id.temantumbuh.app.domain.formatRupiah
import id.temantumbuh.app.domain.model.Plan
import id.temantumbuh.app.ui.components.DatePreset
import id.temantumbuh.app.ui.components.DateRangeSelection
import id.temantumbuh.app.ui.components.TtOption
import java.time.LocalDate
import java.time.ZoneId
import androidx.compose.ui.res.stringResource
import id.temantumbuh.app.R
import id.temantumbuh.app.ui.common.UiText

// Pure presentation helpers of the Toko commerce screens (TT-027 S3, unit-tested). They never decide a
// price, an entitlement or a payment status: those come from the server, or from the local simulation
// (ADR 0017) which is always labelled "Simulasi".

/** Order types as the server names them (`docs/api/api.md`). */
const val ORDER_MATERIAL = "MATERIAL"
const val ORDER_SUBSCRIPTION = "SUBSCRIPTION"
const val ORDER_CONSULTATION = "CONSULTATION"

/** A monthly plan (about 30 days). Same window as the demo layer. */
fun isMonthlyPlan(p: Plan): Boolean = p.isActive && p.durationDays in DemoCommerce.MONTHLY_DAYS

/** TT-042 (ADR 0024 amended): yearly plans (about 365 days) are offered next to the monthly ones. */
fun isYearlyPlan(p: Plan): Boolean = p.isActive && p.durationDays in DemoCommerce.YEARLY_DAYS

/** Monthly plans in server order. */
fun monthlyPlans(plans: List<Plan>): List<Plan> = plans.filter(::isMonthlyPlan)

/** Yearly plans in server order; other durations stay hidden. */
fun yearlyPlans(plans: List<Plan>): List<Plan> = plans.filter(::isYearlyPlan)

/** Price per month of a plan, rounded to whole rupiah ("setara Rp49.167 / bulan"). */
fun monthlyEquivalent(p: Plan): Long {
    val months = Math.round(p.durationDays / 30.4).coerceAtLeast(1)
    return Math.round(p.price.toDouble() / months)
}

/** Short type label of a transaction row ("Materi · 29 Nov 2026"). */
fun orderTypeLabel(type: String): UiText = when (type) {
    ORDER_SUBSCRIPTION -> UiText.res(R.string.order_type_subscription)
    ORDER_CONSULTATION -> UiText.res(R.string.order_type_consultation)
    ORDER_MATERIAL -> UiText.res(R.string.order_type_material)
    else -> UiText.raw(type.lowercase().replaceFirstChar { it.uppercase() })
}

/** True for an order code / id that only exists on this device (`SIM-…`). */
fun isSimulatedOrderId(id: String?): Boolean = SimOrderCodes.isSimulated(id)

/** Filters of the transaction history (A-10). Null type / status = all. */
data class OrderHistoryFilters(
    val type: String? = null,
    val status: OrderStatusGroup? = null,
    val simulatedOnly: Boolean = false,
    val range: DateRangeSelection = DateRangeSelection(DatePreset.ALL),
    val sort: OrderSort = OrderSort.NEWEST_FIRST,
) {
    /** Sort is not a filter: "Hapus filter" keeps it. */
    val active: Boolean get() = type != null || status != null || simulatedOnly || range.preset != DatePreset.ALL
}

/** Filtered and sorted rows (client-side: `GET /me/orders` has no such parameters). */
fun visibleOrders(items: List<MergedOrder>, f: OrderHistoryFilters, today: LocalDate, zone: ZoneId = JAKARTA): List<MergedOrder> =
    DemoFilters.orders(
        items,
        OrderFilter(
            types = setOfNotNull(f.type),
            statusGroups = setOfNotNull(f.status),
            simulated = if (f.simulatedOnly) true else null,
            range = f.range.resolve(today),
            sort = f.sort,
        ),
        zone,
    )

/** Type filter options (value, label resource). */
val ORDER_TYPE_OPTIONS: List<Pair<String?, Int>> = listOf(
    null to R.string.order_type_all,
    ORDER_MATERIAL to R.string.order_type_material,
    ORDER_SUBSCRIPTION to R.string.order_type_subscription,
    ORDER_CONSULTATION to R.string.order_type_consultation,
)

val ORDER_SORT_OPTIONS: List<Pair<OrderSort, Int>> = listOf(
    OrderSort.NEWEST_FIRST to R.string.sort_newest,
    OrderSort.OLDEST_FIRST to R.string.sort_oldest,
    OrderSort.AMOUNT_HIGH_FIRST to R.string.sort_amount_high,
    OrderSort.AMOUNT_LOW_FIRST to R.string.sort_amount_low,
)

/** Status dropdown options in display order (null = all; TT-033: a dropdown instead of chips). */
val ORDER_STATUS_OPTIONS: List<Pair<OrderStatusGroup?, Int>> = listOf(
    null to R.string.order_status_all,
    OrderStatusGroup.SUCCESS to R.string.order_group_success,
    OrderStatusGroup.PENDING to R.string.order_group_pending,
    OrderStatusGroup.FAILED to R.string.order_group_failed,
    OrderStatusGroup.REFUNDED to R.string.order_group_refunded,
)

/** Resolves (value, label resource) pairs into options for the shared pickers. */
@Composable
fun <T> optionsOf(list: List<Pair<T, Int>>): List<TtOption<T>> = list.map { (v, res) -> TtOption(v, stringResource(res)) }

/**
 * "4 transaksi · lunas Rp 120.000". Only server PAID orders count as "lunas"; a simulated order is never
 * a verified payment, so it is counted separately.
 */
fun orderHistorySummary(rows: List<MergedOrder>): UiText {
    val paid = rows.filter { !it.isSimulated && it.order.status == "PAID" }.sumOf { it.order.totalAmount }
    val simulated = rows.filter { it.isSimulated }.sumOf { it.order.totalAmount }
    val count = UiText.plural(R.plurals.order_count, rows.size, rows.size)
    return if (simulated > 0) UiText.res(R.string.order_summary_simulated, count, formatRupiah(paid), formatRupiah(simulated))
    else UiText.res(R.string.order_summary, count, formatRupiah(paid))
}

/** Demo purchase errors in plain words; other errors keep their server/local message. */
fun demoPurchaseErrorMessage(e: Throwable): UiText = when ((e as? AppError.Api)?.code) {
    "ALREADY_OWNED" -> UiText.res(R.string.purchase_error_already_owned)
    "NOT_PURCHASABLE" -> UiText.res(R.string.purchase_error_not_purchasable)
    "PLAN_NOT_AVAILABLE" -> UiText.res(R.string.purchase_error_plan_not_available)
    "DEMO_DISABLED" -> UiText.res(R.string.demo_disabled)
    else -> e.userMessage
}

/** Error code of a failed demo purchase (null for non-API errors). */
fun demoErrorCode(e: Throwable): String? = (e as? AppError.Api)?.code
