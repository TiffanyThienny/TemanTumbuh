package id.temantumbuh.app.ui.account

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import id.temantumbuh.app.AppContainer
import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.ui.common.userMessage
import id.temantumbuh.app.data.demo.SANDBOX_PAYMENT_BANNER
import id.temantumbuh.app.domain.model.Order
import id.temantumbuh.app.domain.model.Plan
import id.temantumbuh.app.domain.model.Subscription
import id.temantumbuh.app.domain.parseInstant
import id.temantumbuh.app.ui.commerce.monthlyPlans
import id.temantumbuh.app.ui.commerce.planPriceLabel
import id.temantumbuh.app.ui.components.*
import id.temantumbuh.app.ui.theme.*
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import androidx.compose.ui.res.stringResource
import id.temantumbuh.app.R
import id.temantumbuh.app.ui.common.UiText
import id.temantumbuh.app.ui.common.asString

/*
 * Premium offer for child profiles (TT-030, ADR 0018 amended in TT-033: adding any child profile needs an ACTIVE
 * subscription; existing profiles are never locked). "Premium" is the existing monthly subscription: plan
 * name, price, period and benefits come only from `GET /subscription-plans`. Paying uses the existing flow
 * (`POST /orders {type:SUBSCRIPTION}` -> Snap Custom Tab -> `refresh-status` on the order screen). Premium counts
 * only when `GET /me/subscription` reports ACTIVE; returning from Snap never counts as paid.
 */

/** Copy of the offer screen, kept together (string resources, TT-030 A2). */
object PremiumCopy {
    val TITLE = R.string.premium_title
    val HEADLINE = R.string.premium_headline
    val INTRO = R.string.premium_intro
    val PLAN_BENEFITS = R.string.premium_plan_benefits
    val SUBSCRIBE = R.string.premium_subscribe
    val CHECK_AGAIN = R.string.premium_check_again
    val LATER = R.string.premium_later
    val NO_PLAN = R.string.premium_no_plan
    val NO_PLAN_BODY = R.string.premium_no_plan_body
    val SERVER_CONFIRMS = R.string.premium_server_confirms
}

/** Message after returning from checkout while the server does not report an ACTIVE subscription (pure). */
fun premiumStatusMessage(order: Order?): UiText = UiText.res(
    when (order?.status) {
        null -> R.string.premium_status_none
        "PAID" -> R.string.premium_status_paid
        "FAILED", "DENIED", "DENY" -> R.string.premium_status_failed
        "EXPIRED" -> R.string.premium_status_expired
        "CANCELLED" -> R.string.premium_status_cancelled
        "REFUNDED" -> R.string.premium_status_refunded
        else -> R.string.premium_status_pending
    },
)

/** Newest SUBSCRIPTION order (pure); orders without a date go last. */
fun latestSubscriptionOrder(orders: List<Order>): Order? =
    orders.filter { it.type == "SUBSCRIPTION" }.maxByOrNull { parseInstant(it.createdAt)?.toEpochMilli() ?: Long.MIN_VALUE }

/** Server reads of the offer (unit-testable with a fake). Never the demo merge: a simulated period is not Premium. */
interface PremiumPort {
    val demoEnabled: Boolean
    suspend fun plans(): Result<List<Plan>>
    suspend fun currentSubscription(): Result<Subscription?>
    suspend fun subscriptionOrders(): Result<List<Order>>
}

class ContainerPremiumPort(private val c: AppContainer) : PremiumPort {
    override val demoEnabled: Boolean get() = c.demo.enabled
    override suspend fun plans() = c.catalogRepository.plans()
    override suspend fun currentSubscription() = c.commerceRepository.currentSubscription()
    override suspend fun subscriptionOrders() = c.commerceRepository.myOrders(type = "SUBSCRIPTION")
}

data class PremiumOfferUi(
    val loading: Boolean = true,
    val error: UiText? = null,
    val offline: Boolean = false,
    /** The single active monthly plan; null when the server lists none. */
    val plan: Plan? = null,
    /** The server reports an ACTIVE subscription. */
    val active: Boolean = false,
    /** "Berlangganan" was tapped in this visit: every return re-checks the server. */
    val checkoutStarted: Boolean = false,
    val checking: Boolean = false,
    /** Status after a return from checkout (not ACTIVE). */
    val status: UiText? = null,
)

class PremiumOfferViewModel(private val port: PremiumPort) : ViewModel() {
    private val _state = MutableStateFlow(PremiumOfferUi())
    val state: StateFlow<PremiumOfferUi> = _state

    init { load() }

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            val result = runCatching {
                coroutineScope {
                    val plans = async { port.plans() }
                    val sub = async { port.currentSubscription() }
                    monthlyPlans(plans.await().getOrThrow()).firstOrNull() to isActiveSubscription(sub.await().getOrNull())
                }
            }
            result.fold(
                onSuccess = { (plan, active) -> _state.update { it.copy(loading = false, plan = plan, active = active) } },
                onFailure = { e -> _state.update { it.copy(loading = false, error = e.userMessage, offline = e is AppError.Offline) } },
            )
        }
    }

    /** "Berlangganan": the screen opens the existing checkout for the plan. */
    fun checkoutStarted() = _state.update { it.copy(checkoutStarted = true, status = null) }

    /** Back on the screen (ON_RESUME) after a checkout was started: ask the server again. */
    fun onResume() { if (_state.value.checkoutStarted) check() }

    /** Asks the server: ACTIVE subscription, otherwise the status of the newest subscription order. */
    fun check() {
        if (_state.value.checking) return
        _state.update { it.copy(checking = true) }
        viewModelScope.launch {
            val sub = port.currentSubscription()
            if (isActiveSubscription(sub.getOrNull())) {
                _state.update { it.copy(checking = false, active = true, status = null) }
                return@launch
            }
            val message = sub.exceptionOrNull()?.userMessage
                ?: port.subscriptionOrders().fold({ premiumStatusMessage(latestSubscriptionOrder(it)) }, { it.userMessage })
            _state.update { it.copy(checking = false, status = message) }
        }
    }
}

/** @param onActive called once when the server reports an ACTIVE subscription (opens the add-child form). */
@Composable
fun PremiumOfferScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onCheckout: (planId: String) -> Unit,
    onActive: () -> Unit,
) {
    val vm = viewModel(key = "premium") { PremiumOfferViewModel(ContainerPremiumPort(container)) }
    val s by vm.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.onResume() }
    LaunchedEffect(s.active) { if (s.active) onActive() }

    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(PremiumCopy.TITLE), onBack = onBack)
        when {
            s.loading -> LoadingView()
            s.error != null -> ErrorView(s.error!!.asString(), s.offline, vm::load)
            s.plan == null && !s.active -> EmptyView(stringResource(PremiumCopy.NO_PLAN), description = stringResource(PremiumCopy.NO_PLAN_BODY), actionLabel = stringResource(R.string.action_retry), onAction = vm::load)
            else -> Column(Modifier.fillMaxSize()) {
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = TtSpacing.screen, vertical = TtSpacing.s2),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    ContentWidth {
                        Column(verticalArrangement = Arrangement.spacedBy(TtSpacing.s3)) {
                            PremiumIllustration(Modifier.fillMaxWidth().height(PremiumSize.art))
                            Text(
                                stringResource(PremiumCopy.HEADLINE), style = TtTypeA.screenTitle, textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().semantics { heading() },
                            )
                            Text(
                                stringResource(PremiumCopy.INTRO),
                                style = MaterialTheme.typography.bodyLarge, color = TtTheme.colors.mutedText,
                                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                            )
                            s.plan?.let { PremiumPlanCard(it) }
                            if (container.demo.enabled) TtDemoBanner(text = SANDBOX_PAYMENT_BANNER.asString())
                            s.status?.let { msg ->
                                Text(
                                    msg.asString(), style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                )
                            }
                            Text(stringResource(PremiumCopy.SERVER_CONFIRMS), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText)
                        }
                    }
                }
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = TtSpacing.screen, vertical = TtSpacing.s2),
                    verticalArrangement = Arrangement.spacedBy(TtSpacing.s1),
                ) {
                    val plan = s.plan
                    if (plan != null && !s.active) {
                        TtPrimaryButton(
                            stringResource(PremiumCopy.SUBSCRIBE), loading = s.checking,
                            onClick = { vm.checkoutStarted(); onCheckout(plan.id) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (s.checkoutStarted) {
                            TtTextButton(stringResource(PremiumCopy.CHECK_AGAIN), onClick = vm::check, loading = s.checking, leadingIcon = Icons.Filled.Refresh, modifier = Modifier.fillMaxWidth())
                        }
                        TtTextButton(stringResource(PremiumCopy.LATER), onClick = onBack, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

/** Plan name, price/period and benefits exactly as the server lists them. */
@Composable
private fun PremiumPlanCard(p: Plan) {
    TtCard {
        Text(p.name, style = TtTypeA.panelTitle, modifier = Modifier.semantics { heading() })
        Text(planPriceLabel(p).asString(), style = TtTypeA.tileTitle, color = MaterialTheme.colorScheme.primary)
        if (p.description.isNotBlank()) {
            Spacer(Modifier.height(TtSpacing.s1))
            Text(p.description, style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText)
        }
        if (p.benefits.isNotEmpty()) {
            Spacer(Modifier.height(TtSpacing.s2))
            Text(stringResource(PremiumCopy.PLAN_BENEFITS), style = MaterialTheme.typography.labelLarge, color = TtTheme.colors.mutedText)
        }
        p.benefits.forEach { b ->
            Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(vertical = TtSpacing.s1 / 2)) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = TtTheme.colors.success, modifier = Modifier.size(TtIconSize.md))
                Spacer(Modifier.width(TtSpacing.s2))
                Text(b, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** Component-internal size of the offer illustration (not a shared design token). */
private object PremiumSize {
    val art = 168.dp
}

/** Decorative drawing: a parent with two children (theme illustration colours only, no asset). */
@Composable
fun PremiumIllustration(modifier: Modifier = Modifier) {
    val vector = remember { premiumArtVector() }
    Image(rememberVectorPainter(vector), contentDescription = null, modifier = modifier.clearAndSetSemantics { })
}

/** The ImageVector of [PremiumIllustration]; viewport 128 x 112. */
fun premiumArtVector(p: TtIllustrationPalette = TtIllustration): ImageVector {
    val b = ImageVector.Builder(
        name = "tt_art_premium_family", defaultWidth = 128.dp, defaultHeight = 112.dp, viewportWidth = 128f, viewportHeight = 112f,
    )
    fun shape(d: String, fill: androidx.compose.ui.graphics.Color?, stroke: androidx.compose.ui.graphics.Color? = p.ink, width: Float = 2f) {
        b.addPath(
            pathData = addPathNodes(d),
            fill = fill?.let { SolidColor(it) },
            stroke = stroke?.let { SolidColor(it) },
            strokeLineWidth = if (stroke != null) width else 0f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }
    fun circle(cx: Float, cy: Float, r: Float) = "M${cx - r},${cy}a$r,$r 0 1,0 ${2 * r},0a$r,$r 0 1,0 ${-2 * r},0z"
    fun face(cx: Float, cy: Float, r: Float) {
        shape(circle(cx - r * 0.38f, cy - r * 0.1f, r * 0.12f), p.ink, null)
        shape(circle(cx + r * 0.38f, cy - r * 0.1f, r * 0.12f), p.ink, null)
        shape("M${cx - r * 0.35f},${cy + r * 0.3f}q${r * 0.35f},${r * 0.3f} ${r * 0.7f},0", null, p.ink, 1.6f)
    }

    // Ground, background panel and a small heart (terracotta is decoration only).
    shape("M8,104h112", null, p.sand, 3f)
    shape(circle(64f, 60f, 44f), p.sage, null)
    shape("M64,22c-7,-6 -7,-13 -2,-14 1,0 2,1 2,2 0,-1 1,-2 2,-2 5,1 5,8 -2,14z", p.terracotta, p.ink, 1.5f)

    // Parent (centre).
    shape("M48,104l2,-34q14,-10 28,0l2,34z", p.forest)
    shape(circle(64f, 48f, 12f), p.blush)
    shape("M52,46q1,-14 12,-13 11,-1 12,13 -5,-6 -12,-6 -7,0 -12,6z", p.ochre)
    face(64f, 50f, 12f)
    // Arms around the children.
    shape("M52,76q-10,6 -16,14", null, p.ink, 3f)
    shape("M76,76q10,6 16,14", null, p.ink, 3f)

    // Child left.
    shape("M24,104l2,-18q8,-6 16,0l2,18z", p.mustard)
    shape(circle(34f, 74f, 9f), p.blush)
    shape("M25,72q1,-10 9,-10 8,0 9,10 -4,-4 -9,-4 -5,0 -9,4z", p.ink)
    face(34f, 76f, 9f)

    // Child right.
    shape("M84,104l2,-16q8,-6 16,0l2,16z", p.mint)
    shape(circle(94f, 76f, 9f), p.blush)
    shape("M85,74q2,-9 9,-9 7,0 9,9 -3,-3 -9,-3 -6,0 -9,3z", p.ochre)
    face(94f, 78f, 9f)
    return b.build()
}
