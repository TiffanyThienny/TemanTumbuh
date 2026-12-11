package id.temantumbuh.app.ui.access

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Face
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import id.temantumbuh.app.AppContainer
import id.temantumbuh.app.R
import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.ui.common.resolve
import id.temantumbuh.app.ui.common.userMessage
import id.temantumbuh.app.ui.components.ErrorView
import id.temantumbuh.app.ui.components.LoadingView
import id.temantumbuh.app.ui.components.TtPrimaryButton
import id.temantumbuh.app.ui.components.TtTopBar
import id.temantumbuh.app.ui.theme.TtSpacing
import id.temantumbuh.app.ui.theme.TtTheme
import kotlinx.coroutines.launch

private sealed interface ChildGateState {
    data object Checking : ChildGateState
    data object Missing : ChildGateState
    data class Failed(val message: String, val offline: Boolean) : ChildGateState
    /** [childId]: the selected child; per-child local data (Benda Kesayanganku, Menggambar Ajaib) is scoped to it. */
    data class Open(val childId: String) : ChildGateState
}

/** The child the open learning screens belong to (set by [ChildGate]); null outside the gate. */
val LocalActiveChildId = staticCompositionLocalOf<String?> { null }

/**
 * TT-042 (human request 2026-12-08): every learning menu opens only after the parent has filled in at least one
 * child learning profile (ADR 0007: nickname, birth year, learning needs). This shapes the app flow only; the
 * profiles themselves are checked and stored by the server (or the local demo store).
 * A failed re-check (offline) never closes a screen that is already open.
 */
@Composable
fun ChildGate(
    container: AppContainer,
    onAddChild: () -> Unit,
    onBack: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val children = container.demo.children
    val known = ChildGateMemory.childId
    var state by remember { mutableStateOf<ChildGateState>(if (known != null) ChildGateState.Open(known) else ChildGateState.Checking) }
    val scope = rememberCoroutineScope()
    val res = LocalContext.current.resources
    val changes by children.changes.collectAsState()

    suspend fun check() {
        children.load().fold(
            onSuccess = { list ->
                val id = if (list.isEmpty()) null else (children.selectedId()?.takeIf { s -> list.any { it.profile.id == s } } ?: list.first().profile.id)
                ChildGateMemory.childId = id
                state = if (id != null) ChildGateState.Open(id) else ChildGateState.Missing
            },
            onFailure = { e ->
                if (state !is ChildGateState.Open) state = ChildGateState.Failed(e.userMessage.resolve(res), e is AppError.Offline)
            },
        )
    }
    LaunchedEffect(changes) { check() }
    // Back from "Tambah profil anak": check again.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (state !is ChildGateState.Open) scope.launch { check() } }

    when (val s = state) {
        is ChildGateState.Open -> CompositionLocalProvider(LocalActiveChildId provides s.childId) { content() }
        ChildGateState.Checking -> Column(Modifier.fillMaxSize()) {
            if (onBack != null) TtTopBar(stringResource(R.string.child_gate_title), onBack = onBack)
            LoadingView()
        }
        is ChildGateState.Failed -> Column(Modifier.fillMaxSize()) {
            if (onBack != null) TtTopBar(stringResource(R.string.child_gate_title), onBack = onBack)
            ErrorView(s.message, s.offline, { state = ChildGateState.Checking; scope.launch { check() } })
        }
        ChildGateState.Missing -> ChildMissing(onBack, onAddChild)
    }
}

/**
 * Process memory: a parent who already has a profile does not see the check again on every screen. Holds the
 * selected child id; cleared on logout and session expiry so another account never opens with it.
 */
object ChildGateMemory {
    @Volatile var childId: String? = null
    fun clear() { childId = null }
}

@Composable
private fun ChildMissing(onBack: (() -> Unit)?, onAddChild: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        if (onBack != null) TtTopBar(stringResource(R.string.child_gate_title), onBack = onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = TtSpacing.screen, vertical = TtSpacing.s6),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(TtSpacing.s4),
        ) {
            Surface(shape = CircleShape, color = cs.primaryContainer, modifier = Modifier.size(120.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Face, contentDescription = null, tint = cs.onPrimaryContainer, modifier = Modifier.size(64.dp))
                }
            }
            Text(
                stringResource(R.string.child_gate_headline), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center, modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(R.string.child_gate_body), style = MaterialTheme.typography.bodyLarge, color = TtTheme.colors.mutedText,
                textAlign = TextAlign.Center,
            )
            Surface(shape = MaterialTheme.shapes.extraLarge, color = cs.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(TtSpacing.s4), verticalArrangement = Arrangement.spacedBy(TtSpacing.s2)) {
                    listOf(R.string.child_gate_point_1, R.string.child_gate_point_2, R.string.child_gate_point_3).forEach { p ->
                        Row(verticalAlignment = Alignment.Top) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = TtTheme.colors.success, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(TtSpacing.s2))
                            Text(stringResource(p), style = MaterialTheme.typography.bodyMedium, color = cs.onSecondaryContainer)
                        }
                    }
                }
            }
            TtPrimaryButton(stringResource(R.string.child_gate_add), onAddChild, Modifier.fillMaxWidth())
        }
    }
}
