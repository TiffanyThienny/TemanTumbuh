package id.temantumbuh.app.ui.access

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import id.temantumbuh.app.AppContainer
import id.temantumbuh.app.R
import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.domain.formatDate
import id.temantumbuh.app.domain.model.AccessInfo
import id.temantumbuh.app.ui.common.resolve
import id.temantumbuh.app.ui.common.userMessage
import id.temantumbuh.app.ui.components.ErrorView
import id.temantumbuh.app.ui.components.LoadingView
import id.temantumbuh.app.ui.components.TtCard
import id.temantumbuh.app.ui.components.TtPrimaryButton
import id.temantumbuh.app.ui.components.TtSecondaryButton
import id.temantumbuh.app.ui.components.TtTopBar
import id.temantumbuh.app.ui.theme.TtSpacing
import id.temantumbuh.app.ui.theme.TtTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Access to the interactive features (TT-040, ADR 0024): Tebak Benda camera, Benda Kesayanganku, Gerak & Joget
 * and Menggambar Ajaib open with a "Main Ajaib" or "Tumbuh Lengkap" plan or the one 3-day trial. The server
 * decides (`GET /me/access`); the features run on the device, so the app applies the answer here.
 */
class PlanAccessRepository(private val container: AppContainer) {
    private val _access = MutableStateFlow<AccessInfo?>(null)
    /** Last answer of the server in this app session; null before the first successful read. */
    val access: StateFlow<AccessInfo?> = _access

    suspend fun refresh(): Result<AccessInfo> = container.commerceRepository.access()
        .map { withSimulated(it) }
        .onSuccess { _access.value = it }

    suspend fun startTrial(): Result<AccessInfo> = container.commerceRepository.startAiTrial()
        .map { withSimulated(it) }
        .onSuccess { _access.value = it }

    /** Demo mode (debug only, ADR 0017): a running simulated plan purchase opens what its plan opens. */
    private suspend fun withSimulated(server: AccessInfo): AccessInfo {
        if (!container.demo.enabled || (server.ai && server.materials)) return server
        val ids = container.demo.commerce.activeSimulatedPlanIds()
        if (ids.isEmpty()) return server
        val plans = container.catalogRepository.plans().getOrDefault(emptyList()).filter { it.id in ids }
        val ai = server.ai || plans.any { it.opensAi }
        return server.copy(
            ai = ai,
            materials = server.materials || plans.any { it.opensMaterials },
            aiSource = server.aiSource ?: if (ai) SOURCE_SUBSCRIPTION else null,
        )
    }

    fun clear() { _access.value = null }

    companion object {
        const val SOURCE_SUBSCRIPTION = "SUBSCRIPTION"
        const val SOURCE_TRIAL = "TRIAL"
        const val TRIAL_USED = "TRIAL_USED"
    }
}

private sealed interface GateState {
    data object Checking : GateState
    data class Locked(val info: AccessInfo) : GateState
    data class Failed(val message: String, val offline: Boolean) : GateState
    data object Open : GateState
}

/**
 * Shows [content] only when the AI features are open. A screen already open stays open for this visit even if a
 * later re-check fails (offline), so a running game is never cut off; a fresh entry needs a server answer.
 */
@Composable
fun AiGate(container: AppContainer, onBack: () -> Unit, onPlans: () -> Unit, content: @Composable () -> Unit) {
    val repo = container.planAccess
    val cached by repo.access.collectAsState()
    var state by remember { mutableStateOf<GateState>(if (cached?.ai == true) GateState.Open else GateState.Checking) }
    var trialLoading by remember { mutableStateOf(false) }
    var trialError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val res = androidx.compose.ui.platform.LocalContext.current.resources

    suspend fun check() {
        repo.refresh().fold(
            onSuccess = { a -> state = if (a.ai) GateState.Open else GateState.Locked(a) },
            onFailure = { e ->
                if (state != GateState.Open) {
                    state = GateState.Failed(e.userMessage.resolve(res), e is AppError.Offline)
                }
            },
        )
    }
    LaunchedEffect(Unit) { check() }
    // Back from the plans screen or a checkout: re-check.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (state is GateState.Locked) scope.launch { check() } }

    when (val s = state) {
        GateState.Open -> content()
        GateState.Checking -> Column(Modifier.fillMaxSize()) {
            TtTopBar(stringResource(R.string.ai_gate_title), onBack = onBack)
            LoadingView()
        }
        is GateState.Failed -> Column(Modifier.fillMaxSize()) {
            TtTopBar(stringResource(R.string.ai_gate_title), onBack = onBack)
            ErrorView(s.message, s.offline, { state = GateState.Checking; scope.launch { check() } })
        }
        is GateState.Locked -> AiPaywall(
            info = s.info,
            onBack = onBack,
            onPlans = onPlans,
            trialLoading = trialLoading,
            trialError = trialError,
            onTrial = {
                trialLoading = true
                trialError = null
                scope.launch {
                    repo.startTrial().fold(
                        onSuccess = { a -> state = if (a.ai) GateState.Open else GateState.Locked(a) },
                        onFailure = { e ->
                            val err = e as? AppError
                            if (err is AppError.Api && err.code == PlanAccessRepository.TRIAL_USED) check()
                            trialError = e.userMessage.resolve(res)
                        },
                    )
                    trialLoading = false
                }
            },
        )
    }
}

@Composable
private fun AiPaywall(
    info: AccessInfo,
    onBack: () -> Unit,
    onPlans: () -> Unit,
    trialLoading: Boolean,
    trialError: String?,
    onTrial: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        TtTopBar(stringResource(R.string.ai_gate_title), onBack = onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = TtSpacing.screen, vertical = TtSpacing.s4),
            verticalArrangement = Arrangement.spacedBy(TtSpacing.s4),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(shape = CircleShape, color = TtTheme.colors.accentContainer, modifier = Modifier.size(TtSpacing.s8 * 3)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Star, contentDescription = null, tint = TtTheme.colors.onAccentContainer, modifier = Modifier.size(TtSpacing.s8 * 1.5f))
                }
            }
            Text(
                stringResource(R.string.ai_gate_headline), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(R.string.ai_gate_body), style = MaterialTheme.typography.bodyMedium, color = TtTheme.colors.mutedText,
                textAlign = TextAlign.Center,
            )
            TtCard(Modifier.fillMaxWidth(), color = cs.secondaryContainer) {
                listOf(R.string.ai_feature_objects, R.string.ai_feature_my_objects, R.string.ai_feature_dance, R.string.ai_feature_tracing).forEach { f ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = TtSpacing.s1)) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = TtTheme.colors.success)
                        Spacer(Modifier.width(TtSpacing.s2))
                        Text(stringResource(f), style = MaterialTheme.typography.bodyLarge, color = cs.onSecondaryContainer)
                    }
                }
            }
            if (info.aiTrialAvailable) {
                TtPrimaryButton(
                    stringResource(R.string.ai_gate_trial), onClick = onTrial, loading = trialLoading,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    stringResource(R.string.ai_gate_trial_note), style = MaterialTheme.typography.bodySmall, color = TtTheme.colors.mutedText,
                    textAlign = TextAlign.Center,
                )
                TtSecondaryButton(stringResource(R.string.ai_gate_plans), onClick = onPlans, modifier = Modifier.fillMaxWidth())
            } else {
                Text(
                    info.aiTrialEndsAt?.let { stringResource(R.string.ai_gate_trial_ended, formatDate(it)) }
                        ?: stringResource(R.string.ai_gate_trial_used),
                    style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
                )
                TtPrimaryButton(stringResource(R.string.ai_gate_plans), onClick = onPlans, modifier = Modifier.fillMaxWidth())
            }
            trialError?.let { Text(it, color = cs.error, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center) }
            Spacer(Modifier.height(TtSpacing.s4))
        }
    }
}
