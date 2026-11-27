package id.temantumbuh.app.ui.commerce

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import id.temantumbuh.app.ui.theme.*
import id.temantumbuh.app.AppContainer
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
import id.temantumbuh.app.ui.common.startActivitySafely
import id.temantumbuh.app.ui.common.UiState
import id.temantumbuh.app.ui.components.*
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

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

@Composable
fun CheckoutScreen(container: AppContainer, type: String, id: String, onBack: () -> Unit, navigate: (String) -> Unit) {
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
                    CheckoutSummary("Langganan ${p.name}", p.price, "Berlaku ${p.durationDays} hari")
                }
                "CONSULTATION" -> container.consultationRepository.booking(id).map { b ->
                    CheckoutSummary(b.service?.title ?: "Konsultasi", b.service?.price ?: 0, "${b.teacher?.name.orEmpty()} · ${formatDateTime(b.startAt)}")
                }
                else -> container.catalogRepository.material(id).map { m -> CheckoutSummary(m.title, m.price, m.teacher?.name) }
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
        TtTopBar("Checkout", onBack = onBack)
        StateContent(s.summary, onRetry = vm::load, modifier = Modifier.fillMaxSize()) { sum ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(TtSpacing.screen),
                verticalArrangement = Arrangement.spacedBy(TtSpacing.s4),
            ) {
                ContentWidth {
                    TtCard {
                        Text(checkoutTypeLabel(type), style = MaterialTheme.typography.labelLarge, color = TtTheme.colors.mutedText)
                        Spacer(Modifier.height(TtSpacing.s1))
                        Text("Ringkasan pesanan", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                        Spacer(Modifier.height(TtSpacing.s3))
                        Row(verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1f)) {
                                Text(sum.title, style = MaterialTheme.typography.titleMedium)
                                sum.subtitle?.takeIf { it.isNotBlank() }?.let { Text(it, color = TtTheme.colors.mutedText, style = MaterialTheme.typography.bodyMedium) }
                            }
                            Spacer(Modifier.width(TtSpacing.s3))
                            Text(formatRupiah(sum.price), style = MaterialTheme.typography.bodyLarge)
                        }
                        HorizontalDivider(Modifier.padding(vertical = TtSpacing.s3), color = MaterialTheme.colorScheme.outlineVariant)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Total", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Text(formatRupiah(sum.price), style = MaterialTheme.typography.titleLarge)
                        }
                    }
                    Spacer(Modifier.height(TtSpacing.s4))
                    TtBanner(
                        "Kamu akan diarahkan ke halaman pembayaran Midtrans untuk memilih metode bayar. Status akhir selalu dikonfirmasi oleh server.",
                        BadgeTone.INFO,
                    )
                    s.error?.let { Spacer(Modifier.height(TtSpacing.s3)); ErrorBanner(it) }
                    Spacer(Modifier.height(TtSpacing.s4))
                    // loading = spinner + "Memproses" and repeat taps ignored (the ViewModel also guards).
                    TtPrimaryButton("Bayar ${formatRupiah(sum.price)}", onClick = vm::pay, loading = s.paying, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** Kind of purchase shown above the checkout summary (pure). */
fun checkoutTypeLabel(type: String): String = when (type) {
    "SUBSCRIPTION" -> "Paket langganan"
    "CONSULTATION" -> "Konsultasi guru"
    else -> "Materi"
}

@Composable
fun OrderStatusScreen(container: AppContainer, orderId: String, onBack: () -> Unit, navigate: (String) -> Unit) {
    val vm = viewModel(key = "order-$orderId") { OrderStatusViewModel(orderId, CommerceOrderGateway(container.commerceRepository)) }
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
        TtTopBar("Status Pembayaran", onBack = onBack)
        StateContent(s.status, onRetry = vm::refresh, modifier = Modifier.fillMaxSize()) { ui ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(TtSpacing.s6),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(TtSpacing.s3),
            ) {
                val order = when (ui) {
                    is PaymentStatusUi.Pending -> ui.order
                    is PaymentStatusUi.Paid -> ui.order
                    is PaymentStatusUi.Failed -> ui.order
                    is PaymentStatusUi.Refunded -> ui.order
                }
                Column(
                    Modifier.widthIn(max = TtSize.formMaxWidth).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(TtSpacing.s2),
                ) {
                    when (ui) {
                        is PaymentStatusUi.Pending -> {
                            if (reducedMotion) {
                                Icon(Icons.Filled.DateRange, contentDescription = null, tint = TtTheme.colors.warning, modifier = Modifier.size(TtIconSize.illustration))
                            } else {
                                CircularProgressIndicator(Modifier.size(TtIconSize.illustration / 2), strokeWidth = TtBorderWidth.strong)
                            }
                            Text("Menunggu konfirmasi pembayaran", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                            Text(
                                "Selesaikan pembayaran di halaman Midtrans. Kami memeriksa statusnya ke server setiap kali kamu kembali ke aplikasi.",
                                style = MaterialTheme.typography.bodyLarge, color = TtTheme.colors.mutedText, textAlign = TextAlign.Center,
                            )
                        }
                        is PaymentStatusUi.Paid -> {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = TtTheme.colors.success, modifier = Modifier.size(TtIconSize.illustration))
                            Text("Pembayaran berhasil", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                            Text("Terima kasih! Pembayaran sudah dikonfirmasi oleh server.", style = MaterialTheme.typography.bodyLarge, color = TtTheme.colors.mutedText, textAlign = TextAlign.Center)
                        }
                        is PaymentStatusUi.Failed -> {
                            Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(TtIconSize.illustration))
                            Text(ui.reason, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                        }
                        is PaymentStatusUi.Refunded -> {
                            Icon(Icons.Filled.Refresh, contentDescription = null, tint = TtTheme.colors.info, modifier = Modifier.size(TtIconSize.illustration))
                            Text("Dana telah dikembalikan", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                        }
                    }
                }
                StatusBadge(order.status)
                ContentWidth {
                    TtCard {
                        Text("Rincian pesanan", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                        Spacer(Modifier.height(TtSpacing.s2))
                        order.items.forEach {
                            Row(Modifier.padding(vertical = TtSpacing.s1)) {
                                Text(it.title, Modifier.weight(1f))
                                Spacer(Modifier.width(TtSpacing.s2))
                                Text(formatRupiah(it.unitPrice))
                            }
                        }
                        HorizontalDivider(Modifier.padding(vertical = TtSpacing.s2), color = MaterialTheme.colorScheme.outlineVariant)
                        Row { Text("Total", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Text(formatRupiah(order.totalAmount), style = MaterialTheme.typography.titleMedium) }
                        if (ui is PaymentStatusUi.Pending) order.expiresAt?.let {
                            Spacer(Modifier.height(TtSpacing.s2))
                            Text("Bayar sebelum ${formatDateTime(it)}", color = TtTheme.colors.mutedText, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    s.message?.let { Spacer(Modifier.height(TtSpacing.s3)); ErrorBanner(it) }
                    if (ui is PaymentStatusUi.Pending) s.checkoutNotice?.let { Spacer(Modifier.height(TtSpacing.s3)); ErrorBanner(it) }
                    Spacer(Modifier.height(TtSpacing.s4))
                    Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                        when (ui) {
                            is PaymentStatusUi.Pending -> {
                                if (PaymentStatusMapper.canOpenCheckout(order)) {
                                    TtPrimaryButton(
                                        "Lanjutkan Pembayaran",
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
                                TtSecondaryButton("Periksa Status", onClick = vm::refresh, loading = s.refreshing, leadingIcon = Icons.Filled.Refresh, modifier = Modifier.fillMaxWidth())
                            }
                            is PaymentStatusUi.Paid -> TtPrimaryButton(
                                when (order.type) { "SUBSCRIPTION" -> "Lihat Langganan"; "CONSULTATION" -> "Lihat Jadwal"; else -> "Buka Materi" },
                                onClick = {
                                    navigate(
                                        when (order.type) {
                                            "SUBSCRIPTION" -> Routes.SUBSCRIPTION
                                            "CONSULTATION" -> order.items.firstOrNull()?.bookingId?.let { Routes.booking(it) } ?: Routes.BOOKINGS
                                            else -> Routes.LIBRARY
                                        },
                                    )
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            is PaymentStatusUi.Failed -> if (retryRequestFor(order) != null) {
                                TtPrimaryButton("Coba Bayar Lagi", onClick = vm::retryPayment, loading = s.refreshing, modifier = Modifier.fillMaxWidth())
                            }
                            is PaymentStatusUi.Refunded -> Unit
                        }
                        TtTextButton("Lihat riwayat transaksi", onClick = { navigate(Routes.ORDERS) }, modifier = Modifier.fillMaxWidth())
                    }
                    Spacer(Modifier.height(TtSpacing.s2))
                    Text("ID pesanan: ${order.orderCode}", style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
fun OrderHistoryScreen(container: AppContainer, onBack: () -> Unit, navigate: (String) -> Unit) {
    val vm = viewModel { LoaderViewModel { container.commerceRepository.myOrders() } }
    val state by vm.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        TtTopBar("Riwayat Transaksi", onBack = onBack)
        when (val st = state) {
            UiState.Loading -> SkeletonList()
            is UiState.Error -> ErrorView(st.message, st.offline, { vm.reload() })
            is UiState.Success -> if (st.data.isEmpty()) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    EmptyView(
                        "Belum ada transaksi",
                        description = "Pembelian materi, langganan, dan konsultasi akan tercatat di sini.",
                        actionLabel = "Jelajahi Marketplace", onAction = { navigate(Routes.MARKETPLACE) },
                    )
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(TtSpacing.screen), verticalArrangement = Arrangement.spacedBy(TtSpacing.cardGap)) {
                    items(st.data, key = { it.id }) { o ->
                        TtCard(onClick = { navigate(Routes.order(o.id)) }) {
                            Text(checkoutTypeLabel(o.type), style = MaterialTheme.typography.labelMedium, color = TtTheme.colors.mutedText)
                            TtTitleRow(o.items.firstOrNull()?.title ?: o.orderCode) { StatusBadge(o.status) }
                            Text("${formatRupiah(o.totalAmount)} · ${formatDateTime(o.createdAt)}", color = TtTheme.colors.mutedText, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}

data class SubscriptionData(val current: Subscription?, val plans: List<Plan>, val history: List<Subscription>)

/** "Rp 49.000 / 30 hari": always the server's price and duration (pure). */
fun planPriceLabel(p: Plan): String = "${formatRupiah(p.price)} / ${p.durationDays} hari"

@Composable
fun SubscriptionScreen(container: AppContainer, onBack: () -> Unit, navigate: (String) -> Unit) {
    val vm = viewModel {
        LoaderViewModel {
            runCatching {
                coroutineScope {
                    val cur = async { container.commerceRepository.currentSubscription() }
                    val plans = async { container.catalogRepository.plans() }
                    val hist = async { container.commerceRepository.subscriptions() }
                    SubscriptionData(cur.await().getOrThrow(), plans.await().getOrThrow(), hist.await().getOrDefault(emptyList()))
                }
            }
        }
    }
    val state by vm.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        TtTopBar("Langganan", onBack = onBack)
        when (val st = state) {
            UiState.Loading -> SkeletonList()
            is UiState.Error -> ErrorView(st.message, st.offline, { vm.reload() })
            is UiState.Success -> {
                val d = st.data
                LazyColumn(contentPadding = PaddingValues(TtSpacing.screen), verticalArrangement = Arrangement.spacedBy(TtSpacing.cardGap)) {
                    item {
                        val sub = d.current
                        if (sub != null) {
                            TtCard(color = MaterialTheme.colorScheme.primaryContainer) {
                                Text("Langganan aktif", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                TtTitleRow {
                                    Text(
                                        sub.plan.name, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.align(Alignment.CenterVertically).padding(end = TtSpacing.s2),
                                    )
                                    Box(Modifier.align(Alignment.CenterVertically)) { StatusBadge(sub.status) }
                                }
                                Text("Berlaku sampai ${formatDate(sub.endsAt)}", color = MaterialTheme.colorScheme.onPrimaryContainer)
                                Spacer(Modifier.height(TtSpacing.s1))
                                Text(
                                    "Langganan tidak diperpanjang otomatis. Untuk melanjutkan, beli paket lagi sebelum masa berlaku habis.",
                                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        } else {
                            TtBanner("Kamu belum berlangganan. Pilih paket untuk membuka materi yang termasuk langganan.", BadgeTone.INFO)
                        }
                    }
                    item { SectionTitle("Pilih paket") }
                    if (d.plans.isEmpty()) item { EmptyView("Belum ada paket langganan", description = "Paket akan tampil di sini saat tersedia.") }
                    // Plans are listed equally, in server order; no plan is promoted (ADR 0010 / TT-006).
                    items(d.plans, key = { it.id }) { p ->
                        TtCard {
                            Text(p.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                            Text(planPriceLabel(p), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                            if (p.description.isNotBlank()) {
                                Spacer(Modifier.height(TtSpacing.s1))
                                Text(p.description, style = MaterialTheme.typography.bodyMedium)
                            }
                            if (p.benefits.isNotEmpty()) Spacer(Modifier.height(TtSpacing.s2))
                            p.benefits.forEach { b ->
                                Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(vertical = TtSpacing.s1 / 2)) {
                                    Icon(Icons.Filled.Check, contentDescription = null, tint = TtTheme.colors.success, modifier = Modifier.size(TtIconSize.md))
                                    Spacer(Modifier.width(TtSpacing.s2))
                                    Text(b, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            Spacer(Modifier.height(TtSpacing.s3))
                            TtPrimaryButton("Pilih Paket", onClick = { navigate(Routes.checkout("SUBSCRIPTION", p.id)) }, modifier = Modifier.fillMaxWidth())
                        }
                    }
                    if (d.history.isNotEmpty()) {
                        item { SectionTitle("Riwayat langganan") }
                        items(d.history, key = { "h-" + it.id }) { h ->
                            TtCard {
                                TtTitleRow(h.plan.name) { StatusBadge(h.status) }
                                Text("${formatDate(h.startsAt)} – ${formatDate(h.endsAt)}", color = TtTheme.colors.mutedText)
                            }
                        }
                    }
                }
            }
        }
    }
}
