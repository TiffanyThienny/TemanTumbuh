package id.temantumbuh.app.ui.commerce

import androidx.compose.material3.Surface
import androidx.compose.foundation.shape.RoundedCornerShape
import id.temantumbuh.app.domain.model.PlanAccess
import id.temantumbuh.app.domain.model.AccessInfo
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.temantumbuh.app.AppContainer
import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.data.demo.MergedOrder
import id.temantumbuh.app.data.demo.SANDBOX_PAYMENT_BANNER
import id.temantumbuh.app.domain.JAKARTA
import id.temantumbuh.app.domain.formatDate
import id.temantumbuh.app.domain.formatDateTime
import id.temantumbuh.app.domain.formatRupiah
import id.temantumbuh.app.domain.model.CreateOrderRequest
import id.temantumbuh.app.domain.model.Order
import id.temantumbuh.app.domain.model.Plan
import id.temantumbuh.app.domain.model.Subscription
import id.temantumbuh.app.domain.navigation.Routes
import id.temantumbuh.app.domain.payment.PaymentStatusMapper
import id.temantumbuh.app.domain.payment.PaymentStatusUi
import id.temantumbuh.app.ui.common.LoaderViewModel
import id.temantumbuh.app.ui.common.UiState
import id.temantumbuh.app.ui.common.startActivitySafely
import id.temantumbuh.app.ui.components.*
import id.temantumbuh.app.ui.theme.*
import java.time.LocalDate
import androidx.compose.ui.res.stringResource
import id.temantumbuh.app.R
import id.temantumbuh.app.ui.common.UiText
import id.temantumbuh.app.ui.common.asString

/** Outcome of trying to open the Snap page. Says nothing about the payment itself. */
enum class CheckoutLaunch {
    /** [PaymentStatusMapper.canOpenCheckout] was false: nothing was attempted, show nothing. */
    SKIPPED,
    OPENED,
    /** Neither Custom Tabs nor a browser could open the page: show [id.temantumbuh.app.ui.common.NO_APP_FOR_CHECKOUT]. */
    NO_APP,
}

/**
 * Pure launch order for checkout (unit-testable): Custom Tabs first, then the [launchFallback]
 * browser intent. Never throws; neither lambda runs when [canOpen] is false.
 */
fun launchCheckout(canOpen: Boolean, launchCustomTab: () -> Unit, launchFallback: () -> Boolean): CheckoutLaunch {
    if (!canOpen) return CheckoutLaunch.SKIPPED
    try {
        launchCustomTab()
        return CheckoutLaunch.OPENED
    } catch (e: Exception) {
        // No Custom Tabs handler (e.g. ActivityNotFoundException): try a plain browser intent.
    }
    val opened = try { launchFallback() } catch (e: Exception) { false }
    return if (opened) CheckoutLaunch.OPENED else CheckoutLaunch.NO_APP
}

/** Opens the backend-created Midtrans Snap redirect URL in Chrome Custom Tabs (falls back to a browser). */
fun openSnap(context: Context, order: Order): CheckoutLaunch {
    val canOpen = PaymentStatusMapper.canOpenCheckout(order)
    return launchCheckout(
        canOpen,
        launchCustomTab = {
            CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, Uri.parse(order.payment!!.redirectUrl))
        },
        launchFallback = {
            context.startActivitySafely(Intent(Intent.ACTION_VIEW, Uri.parse(order.payment!!.redirectUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        },
    )
}

/** Opens Snap for an order whose status screen was just navigated to; that screen shows the notice on failure. */
private fun openSnapAfterNavigate(context: Context, order: Order) {
    if (openSnap(context, order) == CheckoutLaunch.NO_APP) CheckoutLaunchNotices.markFailed(order.id)
}

/** Kind of purchase shown above the checkout summary (pure). */
fun checkoutTypeLabel(type: String): UiText = when (type) {
    "SUBSCRIPTION" -> UiText.res(R.string.checkout_kind_subscription)
    "CONSULTATION" -> UiText.res(R.string.checkout_kind_consultation)
    else -> UiText.res(R.string.checkout_kind_material)
}

// ================================================================ shared pieces (Design A)

/** Steps "1 Ringkasan · 2 Bayar · 3 Status" of the purchase flow (A-08); [current] is 1-based. */
@Composable
private fun CheckoutSteps(current: Int) {
    val labels = listOf(
        stringResource(R.string.checkout_step_summary), stringResource(R.string.checkout_step_pay), stringResource(R.string.checkout_step_status),
    )
    val a11y = stringResource(R.string.checkout_steps_a11y, current, labels[current - 1])
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = TtSpacing.screen, vertical = TtSpacing.s2)
            .clearAndSetSemantics { contentDescription = a11y },
        horizontalArrangement = Arrangement.spacedBy(TtSpacing.s4),
    ) {
        labels.forEachIndexed { i, label ->
            val on = i + 1 <= current
            val cs = MaterialTheme.colorScheme
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(TtIconSize.lg).background(if (on) cs.primary else TtTheme.colors.neutralContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("${i + 1}", style = MaterialTheme.typography.labelMedium, color = if (on) cs.onPrimary else TtTheme.colors.mutedText)
                }
                Spacer(Modifier.width(TtSpacing.s1))
                Text(label, style = MaterialTheme.typography.labelLarge, color = if (on) cs.onSurface else TtTheme.colors.mutedText)
            }
        }
    }
}

/** Order summary card: small label, item + price, optional subtitle, Total. All prices from the server. */
@Composable
private fun OrderSummaryCard(label: String, title: String, price: Long, subtitle: String?) {
    TtCard {
        Text(label, style = MaterialTheme.typography.labelLarge, color = TtTheme.colors.mutedText)
        Spacer(Modifier.height(TtSpacing.s2))
        Row(verticalAlignment = Alignment.Top) {
            Text(title, style = TtTypeA.rowTitle, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(TtSpacing.s3))
            Text(formatRupiah(price), style = TtTypeA.rowTitle)
        }
        subtitle?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText) }
        HorizontalDivider(Modifier.padding(vertical = TtSpacing.s3), color = MaterialTheme.colorScheme.outlineVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.total_label), style = TtTypeA.tileTitle, modifier = Modifier.weight(1f))
            Text(formatRupiah(price), style = TtTypeA.tileTitle)
        }
    }
}

private enum class ResultTone { PENDING, SUCCESS, FAILED, INFO }

/** Centered status card of the purchase flow (role status: a polite live region). */
@Composable
private fun ResultCard(tone: ResultTone, title: String, body: String?, reducedMotion: Boolean = false) {
    val c = TtTheme.colors
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = when (tone) {
        ResultTone.SUCCESS -> c.successContainer to c.onSuccessContainer
        ResultTone.FAILED -> cs.errorContainer to cs.onErrorContainer
        ResultTone.INFO -> c.infoContainer to c.onInfoContainer
        ResultTone.PENDING -> cs.surface to cs.onSurface
    }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = bg,
        contentColor = fg,
        border = if (tone == ResultTone.PENDING) BorderStroke(TtBorderWidth.hairline, cs.outlineVariant) else null,
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    ) {
        Column(Modifier.padding(TtSpacing.s5), horizontalAlignment = Alignment.CenterHorizontally) {
            when (tone) {
                ResultTone.PENDING -> if (reducedMotion) {
                    Icon(Icons.Filled.DateRange, contentDescription = null, tint = c.warning, modifier = Modifier.size(TtIconSize.xl))
                } else {
                    CircularProgressIndicator(Modifier.size(TtSize.listItemMin), strokeWidth = TtBorderWidth.indicator, color = cs.tertiary, trackColor = cs.tertiaryContainer)
                }
                ResultTone.SUCCESS -> Box(Modifier.size(TtSize.listItemMin).background(c.success, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Check, contentDescription = null, tint = cs.onPrimary, modifier = Modifier.size(TtIconSize.xl))
                }
                ResultTone.FAILED -> Icon(Icons.Filled.Warning, contentDescription = null, tint = cs.error, modifier = Modifier.size(TtIconSize.xl))
                ResultTone.INFO -> Icon(Icons.Filled.Refresh, contentDescription = null, tint = c.info, modifier = Modifier.size(TtIconSize.xl))
            }
            Spacer(Modifier.height(TtSpacing.s3))
            Text(title, style = TtTypeA.panelTitle, textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() })
            if (body != null) {
                Spacer(Modifier.height(TtSpacing.s1))
                Text(body, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Sticky action area at the bottom (above the system navigation bar: the root Scaffold applies insets). */
@Composable
private fun ActionFooter(content: @Composable ColumnScope.() -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, border = BorderStroke(TtBorderWidth.hairline, MaterialTheme.colorScheme.outlineVariant)) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = TtSpacing.screen, vertical = TtSpacing.s3),
            verticalArrangement = Arrangement.spacedBy(TtSpacing.s2),
            content = content,
        )
    }
}

/** Honest demo note under the demo banner (ADR 0017). */
@Composable
private fun DemoLocalNote(text: String = stringResource(R.string.demo_local_order_note)) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
}

/** Status tag of an order row or detail: "Simulasi" for local orders, the server status otherwise. */
@Composable
fun OrderStatusTag(m: MergedOrder) {
    if (m.isSimulated) TtSimulatedTag() else TtStatusTag(statusLabel(m.order.status), statusTone(m.order.status))
}

/** Where "open what I bought" goes for an order (pure). */
fun orderTargetRoute(order: Order): String = when (order.type) {
    ORDER_SUBSCRIPTION -> Routes.SUBSCRIPTION
    ORDER_CONSULTATION -> order.items.firstOrNull()?.bookingId?.let { Routes.booking(it) } ?: Routes.BOOKINGS
    else -> Routes.LIBRARY
}

private fun orderTargetLabel(type: String): Int = when (type) {
    ORDER_SUBSCRIPTION -> R.string.order_target_subscription
    ORDER_CONSULTATION -> R.string.order_target_booking
    else -> R.string.order_target_library
}

// ================================================================ checkout (A-08)

@Composable
fun CheckoutScreen(container: AppContainer, type: String, id: String, onBack: () -> Unit, navigate: (String) -> Unit) {
    // TT-029: every purchase (material, monthly plan, consultation) is a server order paid through Midtrans
    // Sandbox, also in demo mode. The local simulated checkout is no longer used.
    ServerCheckoutScreen(container, type, id, onBack, navigate)
}

/** Real checkout: `POST /orders`, then the backend's Snap redirect URL in a Custom Tab (unchanged flow). */
@Composable
private fun ServerCheckoutScreen(container: AppContainer, type: String, id: String, onBack: () -> Unit, navigate: (String) -> Unit) {
    val request = when (type) {
        "SUBSCRIPTION" -> CreateOrderRequest("SUBSCRIPTION", planId = id)
        "CONSULTATION" -> CreateOrderRequest("CONSULTATION", bookingId = id)
        else -> CreateOrderRequest("MATERIAL", materialId = id)
    }
    val vm = viewModel(key = "checkout-$type-$id") {
        CheckoutViewModel(request, loadSummary = {
            // Prices shown come from the server, never from client state.
            when (type) {
                "SUBSCRIPTION" -> container.catalogRepository.plans().mapCatching { plans ->
                    val p = plans.first { it.id == id }
                    CheckoutSummary(UiText.res(R.string.checkout_subscription_title, p.name), p.price, UiText.res(R.string.checkout_subscription_valid, p.durationDays))
                }
                "CONSULTATION" -> container.consultationRepository.booking(id).map { b ->
                    CheckoutSummary(b.service?.title?.let { UiText.raw(it) } ?: UiText.res(R.string.order_type_consultation), b.service?.price ?: 0, UiText.res(R.string.checkout_consultation_meta, b.teacher?.name.orEmpty(), formatDateTime(b.startAt)))
                }
                else -> container.catalogRepository.material(id).map { m -> CheckoutSummary(UiText.raw(m.title), m.price, m.teacher?.name?.let { UiText.raw(it) }) }
            }
        }, gateway = CommerceOrderGateway(container.commerceRepository))
    }
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        vm.created.collect { order ->
            vm.navigated()
            navigate(Routes.order(order.id))
            openSnapAfterNavigate(context, order)
        }
    }

    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(R.string.checkout_title), onBack = onBack)
        CheckoutSteps(1)
        StateContent(s.summary, onRetry = vm::load, modifier = Modifier.weight(1f)) { sum ->
            Column(Modifier.fillMaxSize()) {
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = TtSpacing.screen, vertical = TtSpacing.s2),
                    verticalArrangement = Arrangement.spacedBy(TtSpacing.s3),
                ) {
                    ContentWidth {
                        OrderSummaryCard(checkoutTypeLabel(type).asString(), sum.title.asString(), sum.price, sum.subtitle?.asString())
                        Spacer(Modifier.height(TtSpacing.s3))
                        if (container.demo.enabled) {
                            TtDemoBanner(text = SANDBOX_PAYMENT_BANNER.asString())
                            Spacer(Modifier.height(TtSpacing.s3))
                        }
                        TtBanner(
                            stringResource(R.string.checkout_midtrans_note),
                            BadgeTone.INFO,
                        )
                        s.error?.let { Spacer(Modifier.height(TtSpacing.s3)); ErrorBanner(it) }
                    }
                }
                ActionFooter {
                    // loading = spinner + "Memproses" and repeat taps ignored (the ViewModel also guards).
                    TtPrimaryButton(stringResource(R.string.checkout_pay_amount, formatRupiah(sum.price)), onClick = vm::pay, loading = s.paying, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

// ================================================================ order status / detail

@Composable
fun OrderStatusScreen(container: AppContainer, orderId: String, onBack: () -> Unit, navigate: (String) -> Unit) {
    if (isSimulatedOrderId(orderId)) {
        SimulatedOrderScreen(ContainerCommercePort(container), orderId, onBack, navigate)
    } else {
        ServerOrderStatusScreen(container, orderId, onBack, navigate)
    }
}

/**
 * Server order. The UI is driven ONLY by the server's order status: every return from Midtrans (ON_RESUME)
 * and "Periksa Status" call `POST /orders/{id}/refresh-status`, which re-checks Midtrans on the backend.
 * Returning from the Snap page never counts as payment. Same flow in demo mode (TT-029, Midtrans Sandbox).
 */
@Composable
private fun ServerOrderStatusScreen(container: AppContainer, orderId: String, onBack: () -> Unit, navigate: (String) -> Unit) {
    val demo = container.demo.enabled
    val vm = viewModel(key = "order-$orderId") {
        val gateway = CommerceOrderGateway(container.commerceRepository)
        OrderStatusViewModel(orderId, gateway)
    }
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val reducedMotion = rememberReducedMotion()
    // Every time the user comes back (e.g. from the Custom Tab), ask the server.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }
    LaunchedEffect(Unit) {
        vm.openCheckout.collect { order -> navigate(Routes.order(order.id)); openSnapAfterNavigate(context, order) }
    }
    // Checkout / retry could not open the Snap page for this order: show the notice here.
    LaunchedEffect(orderId) {
        CheckoutLaunchNotices.failed.collect { ids ->
            if (orderId in ids && CheckoutLaunchNotices.consume(orderId)) vm.checkoutUnavailable()
        }
    }

    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(R.string.order_status_title), onBack = onBack)
        StateContent(s.status, onRetry = vm::refresh, modifier = Modifier.fillMaxSize()) { ui ->
            val order = when (ui) {
                is PaymentStatusUi.Pending -> ui.order
                is PaymentStatusUi.Paid -> ui.order
                is PaymentStatusUi.Failed -> ui.order
                is PaymentStatusUi.Refunded -> ui.order
            }
            CheckoutSteps(if (ui is PaymentStatusUi.Pending) 2 else 3)
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = TtSpacing.screen, vertical = TtSpacing.s2),
            ) {
                ContentWidth {
                    when (ui) {
                        is PaymentStatusUi.Pending -> ResultCard(
                            ResultTone.PENDING, stringResource(R.string.order_pending_title),
                            stringResource(R.string.order_pending_body),
                            reducedMotion,
                        )
                        is PaymentStatusUi.Paid -> ResultCard(ResultTone.SUCCESS, stringResource(R.string.order_paid_title), stringResource(R.string.order_paid_body))
                        is PaymentStatusUi.Failed -> ResultCard(ResultTone.FAILED, ui.reason.asString(), null)
                        is PaymentStatusUi.Refunded -> ResultCard(ResultTone.INFO, stringResource(R.string.order_refunded_title), null)
                    }
                    Spacer(Modifier.height(TtSpacing.s3))
                    OrderDetailCard(MergedOrder(order, isSimulated = false), showExpiry = ui is PaymentStatusUi.Pending)
                    if (demo) {
                        Spacer(Modifier.height(TtSpacing.s3))
                        TtDemoBanner(text = SANDBOX_PAYMENT_BANNER.asString())
                    }
                    s.refreshNotice?.let { n ->
                        Spacer(Modifier.height(TtSpacing.s3))
                        TtBanner(
                            n.text.asString(), BadgeTone.WARNING, live = true,
                            actionLabel = if (n.canRetry) stringResource(R.string.order_check_again) else null,
                            onAction = if (n.canRetry) vm::refresh else null,
                        )
                    }
                    s.message?.let { Spacer(Modifier.height(TtSpacing.s3)); ErrorBanner(it) }
                    if (ui is PaymentStatusUi.Pending) s.checkoutNotice?.let { Spacer(Modifier.height(TtSpacing.s3)); ErrorBanner(it) }
                    Spacer(Modifier.height(TtSpacing.s4))
                    Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                        when (ui) {
                            is PaymentStatusUi.Pending -> {
                                if (PaymentStatusMapper.canOpenCheckout(order)) {
                                    TtPrimaryButton(
                                        stringResource(R.string.order_continue_payment),
                                        onClick = {
                                            when (openSnap(context, order)) {
                                                CheckoutLaunch.NO_APP -> vm.checkoutUnavailable()
                                                CheckoutLaunch.OPENED -> vm.checkoutOpened()
                                                CheckoutLaunch.SKIPPED -> Unit
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                TtSecondaryButton(stringResource(R.string.order_check_status), onClick = vm::refresh, loading = s.refreshing, leadingIcon = Icons.Filled.Refresh, modifier = Modifier.fillMaxWidth())
                            }
                            is PaymentStatusUi.Paid -> TtPrimaryButton(
                                stringResource(when (order.type) { "SUBSCRIPTION" -> R.string.order_target_subscription; "CONSULTATION" -> R.string.order_target_booking; else -> R.string.order_open_material }),
                                onClick = { navigate(orderTargetRoute(order)) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            is PaymentStatusUi.Failed -> if (retryRequestFor(order) != null) {
                                TtPrimaryButton(stringResource(R.string.order_retry_payment), onClick = vm::retryPayment, loading = s.refreshing, modifier = Modifier.fillMaxWidth())
                            }
                            is PaymentStatusUi.Refunded -> Unit
                        }
                        TtTextButton(stringResource(R.string.order_history_link), onClick = { navigate(Routes.ORDERS) }, modifier = Modifier.fillMaxWidth())
                    }
                    Spacer(Modifier.height(TtSpacing.s4))
                }
            }
        }
    }
}

/** Order lines, scope/material explanation, total, date and code in one hairline card. */
@Composable
private fun OrderDetailCard(m: MergedOrder, showExpiry: Boolean = false) {
    val order = m.order
    val scopeNote = when (order.type) {
        "SUBSCRIPTION" -> stringResource(R.string.order_scope_subscription)
        "CONSULTATION" -> stringResource(R.string.order_scope_consultation)
        else -> stringResource(R.string.order_scope_material)
    }
    TtCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.order_detail_title), style = TtTypeA.rowTitle, modifier = Modifier.weight(1f).semantics { heading() })
            OrderStatusTag(m)
        }
        Spacer(Modifier.height(TtSpacing.s2))
        order.items.forEach {
            Column(Modifier.padding(vertical = TtSpacing.s1)) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(it.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.width(TtSpacing.s2))
                    Text(formatRupiah(it.unitPrice), style = TtTypeA.rowTitle)
                }
                Spacer(Modifier.height(TtSpacing.s1 / 2))
                Text(scopeNote, style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
            }
        }
        HorizontalDivider(Modifier.padding(vertical = TtSpacing.s2), color = MaterialTheme.colorScheme.outlineVariant)
        Row {
            Text(stringResource(R.string.total_label), Modifier.weight(1f), style = TtTypeA.tileTitle)
            Text(formatRupiah(order.totalAmount), style = TtTypeA.tileTitle)
        }
        Spacer(Modifier.height(TtSpacing.s3))
        OrderMetaRow(stringResource(R.string.order_meta_type), orderTypeLabel(order.type).asString())
        OrderMetaRow(stringResource(R.string.order_meta_date), formatDateTime(order.createdAt))
        OrderMetaRow(stringResource(R.string.order_meta_code), order.orderCode)
        if (showExpiry) order.expiresAt?.let {
            OrderMetaRow(stringResource(R.string.order_meta_expiry), formatDateTime(it))
        }
    }
}

@Composable
private fun OrderMetaRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = TtSpacing.s1 / 2), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
        Spacer(Modifier.width(TtSpacing.s3))
        Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** A `SIM-` order: local detail only. No refresh-status, cancel or refund call exists for it (ADR 0017). */
@Composable
private fun SimulatedOrderScreen(port: CommercePort, orderId: String, onBack: () -> Unit, navigate: (String) -> Unit) {
    val vm = viewModel(key = "sim-order-$orderId") {
        LoaderViewModel {
            val found = port.orders().items.firstOrNull { it.isSimulated && it.order.id == orderId }
            if (found != null) Result.success(found)
            else Result.failure(AppError.Api(httpStatus = 0, code = "NOT_FOUND", message = "NOT_FOUND", text = UiText.res(R.string.sim_order_not_found)))
        }
    }
    val state by vm.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(R.string.order_detail_screen), onBack = onBack)
        StateContent(state, onRetry = { vm.reload() }, modifier = Modifier.fillMaxSize()) { m ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(TtSpacing.screen)) {
                ContentWidth {
                    ResultCard(ResultTone.SUCCESS, stringResource(R.string.sim_order_paid_title), stringResource(R.string.sim_order_paid_body))
                    Spacer(Modifier.height(TtSpacing.s3))
                    OrderDetailCard(m)
                    Spacer(Modifier.height(TtSpacing.s3))
                    TtDemoBanner()
                    Spacer(Modifier.height(TtSpacing.s1))
                    DemoLocalNote(stringResource(R.string.sim_order_note))
                    Spacer(Modifier.height(TtSpacing.s4))
                    TtPrimaryButton(stringResource(orderTargetLabel(m.order.type)), onClick = { navigate(orderTargetRoute(m.order)) }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(TtSpacing.s2))
                    TtTextButton(stringResource(R.string.order_history_link), onClick = { navigate(Routes.ORDERS) }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

// ================================================================ transaction history (A-10)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OrderHistoryScreen(container: AppContainer, onBack: () -> Unit, navigate: (String) -> Unit) {
    val vm = viewModel { OrderHistoryViewModel(ContainerCommercePort(container)) }
    val s by vm.state.collectAsStateWithLifecycle()
    val today = remember { LocalDate.now(JAKARTA) }
    val f = s.filters
    val rows = remember(s.items, f, today) { visibleOrders(s.items, f, today) }
    var first by remember { mutableStateOf(true) }
    // Back from a checkout or a detail: show new simulated orders (no spinner over the list).
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (first) first = false else vm.load() }

    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(R.string.order_history_title), onBack = onBack)
        when {
            s.loading -> SkeletonList()
            s.error != null -> ErrorView(s.error!!.asString(), s.offline, vm::load)
            s.items.isEmpty() -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                EmptyView(
                    stringResource(R.string.order_empty_title),
                    description = stringResource(R.string.order_empty_body),
                    actionLabel = stringResource(R.string.explore_store), onAction = { navigate(Routes.MARKETPLACE) },
                )
            }
            else -> LazyColumn(
                contentPadding = PaddingValues(start = TtSpacing.screen, end = TtSpacing.screen, bottom = TtSpacing.s8),
                verticalArrangement = Arrangement.spacedBy(TtSpacing.s2),
            ) {
                item(key = "filters") {
                    // TT-033: one compact, scrollable filter row (date, status, type, sort) and a short summary.
                    Column(Modifier.padding(top = TtSpacing.s2), verticalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
                        if (s.serverFailed) {
                            TtBanner(
                                stringResource(if (s.offline) R.string.order_offline_simulated else R.string.order_server_failed_simulated),
                                BadgeTone.WARNING, actionLabel = stringResource(R.string.action_retry), onAction = vm::load, live = true,
                            )
                        }
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TtDateFilterButton(selection = f.range, onChange = vm::setRange, today = today)
                            TtSortMenu(optionsOf(ORDER_STATUS_OPTIONS), selected = f.status, onSelect = vm::setStatus, label = stringResource(R.string.order_status_filter))
                            TtSortMenu(optionsOf(ORDER_TYPE_OPTIONS), selected = f.type, onSelect = vm::setType, label = stringResource(R.string.order_type_filter))
                            TtSortMenu(optionsOf(ORDER_SORT_OPTIONS), selected = f.sort, onSelect = vm::setSort)
                            if (s.demoEnabled || s.items.any { it.isSimulated }) {
                                TtFilterChip(stringResource(R.string.filter_simulated_only), selected = f.simulatedOnly, onClick = { vm.setSimulatedOnly(!f.simulatedOnly) })
                            }
                        }
                        Text(
                            orderHistorySummary(rows).asString(),
                            style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
                if (rows.isEmpty()) {
                    item(key = "none") {
                        EmptyView(
                            stringResource(R.string.order_none_title),
                            description = stringResource(R.string.order_none_body),
                            actionLabel = stringResource(R.string.filter_clear), onAction = vm::clearFilters,
                        )
                    }
                } else {
                    itemsIndexed(rows, key = { _, m -> "order-" + m.order.id }) { _, m ->
                        OrderRow(m) { navigate(Routes.order(m.order.id)) }
                    }
                }
            }
        }
    }
}

/**
 * Transaction card: title (max 2 lines), type and date in a small muted line, the amount and status pill.
 */
@Composable
private fun OrderRow(m: MergedOrder, onClick: () -> Unit) {
    val o = m.order
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(TtBorderWidth.hairline, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
    ) {
        Row(
            Modifier.padding(TtSpacing.s4),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                Text(o.items.firstOrNull()?.title ?: o.orderCode, style = TtTypeA.rowTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    stringResource(R.string.order_type_date, orderTypeLabel(o.type).asString(), formatDate(o.createdAt)),
                    style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(TtSpacing.s3))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                Text(formatRupiah(o.totalAmount), style = TtTypeA.rowTitle)
                OrderStatusTag(m)
            }
        }
    }
}

// ================================================================ subscription

/** Kept for callers that build subscription data themselves. */
data class SubscriptionData(val current: Subscription?, val plans: List<Plan>, val history: List<Subscription>)

/** "Rp 49.000 / 30 hari": always the server's price and duration (pure). */
fun planPriceLabel(p: Plan): UiText = UiText.res(R.string.plan_price_period, formatRupiah(p.price), p.durationDays)

@Composable
fun SubscriptionScreen(container: AppContainer, onBack: () -> Unit, navigate: (String) -> Unit) {
    val vm = viewModel { SubscriptionViewModel(ContainerCommercePort(container)) }
    val state by vm.state.collectAsStateWithLifecycle()
    var first by remember { mutableStateOf(true) }
    var yearly by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    // Back from a (simulated) checkout: show the new period.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (first) first = false else vm.load(showLoading = false) }

    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(R.string.subscription_title), onBack = onBack)
        when (val st = state) {
            UiState.Loading -> SkeletonList()
            is UiState.Error -> ErrorView(st.message.asString(), st.offline, { vm.load() })
            is UiState.Success -> {
                val d = st.data
                val shown = if (yearly && d.yearly.isNotEmpty()) d.yearly else d.plans
                LazyColumn(
                    contentPadding = PaddingValues(start = TtSpacing.screen, end = TtSpacing.screen, top = TtSpacing.s2, bottom = TtSpacing.s8),
                    verticalArrangement = Arrangement.spacedBy(TtSpacing.cardGap),
                ) {
                    if (vm.demoEnabled) item(key = "demo") { TtDemoBanner(text = SANDBOX_PAYMENT_BANNER.asString()) }
                    item(key = "hero") { SubscriptionHero(d) }
                    if (d.yearly.isNotEmpty()) item(key = "period") { PeriodToggle(yearly) { yearly = it } }
                    if (shown.isEmpty()) {
                        item(key = "no-plans") {
                            EmptyView(stringResource(R.string.plans_monthly_empty), description = stringResource(R.string.plans_monthly_empty_body))
                        }
                    }
                    items(shown, key = { it.id }) { p ->
                        val monthlyTwin = if (isYearlyPlan(p)) d.plans.firstOrNull { it.access == p.access } else null
                        PlanCard(p, monthlyTwin, recommended = p.access == PlanAccess.ALL && shown.count { it.access != PlanAccess.ALL } >= 2) {
                            navigate(Routes.checkout("SUBSCRIPTION", p.id))
                        }
                    }
                    item(key = "renew-note") {
                        Text(
                            stringResource(R.string.subscription_manual_note), style = MaterialTheme.typography.bodySmall,
                            color = TtTheme.colors.mutedText, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (d.history.isNotEmpty()) {
                        item(key = "history-label") { TtSectionLabel(stringResource(R.string.subscription_history)) }
                        item(key = "history") {
                            TtRowGroup {
                                d.history.forEachIndexed { i, h ->
                                    if (i > 0) TtListDivider()
                                    TtCompactRow(
                                        title = h.plan.name,
                                        meta = stringResource(R.string.date_span, formatDate(h.startsAt), formatDate(h.endsAt)),
                                        onClick = null,
                                        trailing = { TtStatusTag(statusLabel(h.status), statusTone(h.status)) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** TT-042: one card for "what you have now": the current plan (or none) and what is open (materials, AI). */
@Composable
private fun SubscriptionHero(d: SubscriptionUi) {
    val cs = MaterialTheme.colorScheme
    val cur = d.current
    Surface(shape = MaterialTheme.shapes.extraLarge, color = cs.primaryContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(TtSpacing.s4), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(if (cur != null) R.string.subscription_current_title else R.string.subscription_hero_title),
                    style = MaterialTheme.typography.labelLarge, color = cs.onPrimaryContainer, modifier = Modifier.weight(1f),
                )
                if (cur != null) {
                    if (cur.isSimulated) TtSimulatedTag() else TtStatusTag(statusLabel(cur.subscription.status), statusTone(cur.subscription.status))
                }
            }
            if (cur != null) {
                Text(cur.subscription.plan.name, style = TtTypeA.pageTitle, color = cs.onPrimaryContainer, modifier = Modifier.semantics { heading() })
                Text(stringResource(R.string.subscription_valid_until, formatDate(cur.subscription.endsAt)), style = MaterialTheme.typography.bodyMedium, color = cs.onPrimaryContainer)
            } else {
                Text(stringResource(R.string.subscription_hero_headline), style = TtTypeA.pageTitle, color = cs.onPrimaryContainer, modifier = Modifier.semantics { heading() })
                Text(stringResource(R.string.subscription_hero_body), style = MaterialTheme.typography.bodyMedium, color = cs.onPrimaryContainer)
            }
            d.access?.let { a ->
                Row(horizontalArrangement = Arrangement.spacedBy(TtSpacing.s2), modifier = Modifier.padding(top = TtSpacing.s1)) {
                    AccessChip(stringResource(R.string.access_chip_materials), a.materials, Modifier.weight(1f))
                    AccessChip(
                        if (a.aiSource == "TRIAL") stringResource(R.string.access_chip_ai_trial, formatDate(a.aiTrialEndsAt)) else stringResource(R.string.access_chip_ai),
                        a.ai, Modifier.weight(1f),
                    )
                }
                if (!a.ai && a.aiTrialAvailable) {
                    Text(stringResource(R.string.access_trial_available), style = MaterialTheme.typography.bodySmall, color = cs.onPrimaryContainer)
                }
            }
        }
    }
}

@Composable
private fun AccessChip(label: String, open: Boolean, modifier: Modifier) {
    val state = stringResource(if (open) R.string.access_open else R.string.access_closed)
    Surface(
        shape = MaterialTheme.shapes.large,
        color = if (open) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
        modifier = modifier.semantics(mergeDescendants = true) { stateDescription = state },
    ) {
        Row(Modifier.padding(horizontal = TtSpacing.s3, vertical = TtSpacing.s2), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (open) Icons.Filled.CheckCircle else Icons.Filled.Lock, contentDescription = null,
                tint = if (open) TtTheme.colors.success else TtTheme.colors.mutedText, modifier = Modifier.size(TtIconSize.md),
            )
            Spacer(Modifier.width(TtSpacing.s2))
            Column {
                Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 2)
                Text(state, style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
            }
        }
    }
}

/** Monthly / yearly switch (two big segments, the yearly one says how much is saved). */
@Composable
private fun PeriodToggle(yearly: Boolean, onChange: (Boolean) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.extraLarge, color = cs.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(TtSpacing.s1).selectableGroup()) {
            listOf(false to R.string.plans_period_monthly, true to R.string.plans_period_yearly).forEach { (isYear, label) ->
                val selected = yearly == isYear
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = if (selected) cs.primary else Color.Transparent,
                    contentColor = if (selected) cs.onPrimary else cs.onSurface,
                    modifier = Modifier.weight(1f).heightIn(min = TtSize.minTouch)
                        .selectable(selected = selected, role = Role.Tab, onClick = { onChange(isYear) }),
                ) {
                    Column(Modifier.padding(vertical = TtSpacing.s2), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stringResource(label), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        if (isYear) Text(stringResource(R.string.plans_yearly_save), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun PlanCard(p: Plan, monthlyTwin: Plan?, recommended: Boolean, onChoose: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val (band, onBand, tag) = when (p.access) {
        PlanAccess.AI -> Triple(TtTheme.colors.accentContainer, TtTheme.colors.onAccentContainer, R.string.plan_access_ai)
        PlanAccess.ALL -> Triple(cs.primaryContainer, cs.onPrimaryContainer, R.string.plan_access_all)
        else -> Triple(TtTheme.colors.infoContainer, TtTheme.colors.onInfoContainer, R.string.plan_access_materials)
    }
    val yearly = isYearlyPlan(p)
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = cs.surface,
        border = BorderStroke(if (recommended) TtBorderWidth.strong else TtBorderWidth.hairline, if (recommended) cs.primary else cs.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Box(Modifier.fillMaxWidth().background(band).padding(horizontal = TtSpacing.s4, vertical = TtSpacing.s3)) {
                Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.s1)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(tag), style = MaterialTheme.typography.labelLarge, color = onBand, modifier = Modifier.weight(1f))
                        if (recommended) TtStatusTag(stringResource(R.string.plan_recommended), BadgeTone.SUCCESS)
                    }
                    Text(p.name, style = TtTypeA.panelTitle, color = onBand, modifier = Modifier.semantics { heading() })
                }
            }
            Column(Modifier.padding(TtSpacing.s4), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(formatRupiah(p.price), style = TtTypeA.pageTitle, color = cs.primary)
                    Spacer(Modifier.width(TtSpacing.s1))
                    Text(
                        when {
                            yearly -> stringResource(R.string.plan_per_year)
                            isMonthlyPlan(p) -> stringResource(R.string.plan_per_month)
                            else -> stringResource(R.string.plan_per_days, p.durationDays)
                        },
                        style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText, modifier = Modifier.padding(bottom = TtSpacing.s1),
                    )
                }
                if (yearly) {
                    val saved = monthlyTwin?.let { it.price * 12 - p.price }?.takeIf { it > 0 }
                    Text(
                        if (saved != null) stringResource(R.string.plan_year_equiv_saved, formatRupiah(monthlyEquivalent(p)), formatRupiah(saved))
                        else stringResource(R.string.plan_year_equiv, formatRupiah(monthlyEquivalent(p))),
                        style = MaterialTheme.typography.labelLarge, color = TtTheme.colors.success,
                    )
                }
                Text(
                    p.description.ifBlank { stringResource(R.string.plan_default_description, p.durationDays) },
                    style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText,
                )
                p.benefits.forEach { b ->
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(Icons.Filled.Check, contentDescription = null, tint = TtTheme.colors.success, modifier = Modifier.size(TtIconSize.md))
                        Spacer(Modifier.width(TtSpacing.s2))
                        Text(b, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Spacer(Modifier.height(TtSpacing.s1))
                if (recommended) TtPrimaryButton(stringResource(R.string.plan_choose_named, p.name), onClick = onChoose, modifier = Modifier.fillMaxWidth())
                else TtSecondaryButton(stringResource(R.string.plan_choose_named, p.name), onClick = onChoose, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
