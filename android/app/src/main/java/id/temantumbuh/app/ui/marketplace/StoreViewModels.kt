package id.temantumbuh.app.ui.marketplace

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.ui.common.userMessage
import id.temantumbuh.app.data.demo.MaterialAccessView
import id.temantumbuh.app.data.demo.MergedLibraryItem
import id.temantumbuh.app.data.demo.MergedSubscription
import id.temantumbuh.app.domain.model.PlanAccess
import id.temantumbuh.app.domain.model.Material
import id.temantumbuh.app.domain.model.Plan
import id.temantumbuh.app.ui.commerce.CommercePort
import id.temantumbuh.app.ui.commerce.monthlyPlans
import id.temantumbuh.app.ui.common.UiState
import id.temantumbuh.app.ui.common.toErrorState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

import id.temantumbuh.app.ui.common.UiText

// ViewModels of the Design A Toko screens (TT-027 S3) over [CommercePort]: server reads plus the local
// simulated state of ADR 0017. With demo mode off the port passes the server data through unchanged.

data class MaterialDetailUi(
    val material: UiState<Material> = UiState.Loading,
    /** Effective access (server access wins; local simulated access is added and labelled). */
    val access: MaterialAccessView? = null,
    /** The monthly plan offered next to a one-time purchase (C1); null when the plans failed or none exists. */
    val monthlyPlan: Plan? = null,
    val hasActiveSubscription: Boolean = false,
    val demoEnabled: Boolean = false,
) {
    val kind: MaterialAccessKind
        get() = (material as? UiState.Success)?.data?.let { accessKind(it, access) } ?: MaterialAccessKind.NONE
}

class MaterialDetailViewModel(private val id: String, private val port: CommercePort) : ViewModel() {
    private val _state = MutableStateFlow(MaterialDetailUi(demoEnabled = port.demoEnabled))
    val state: StateFlow<MaterialDetailUi> = _state

    init { load() }

    fun load() {
        _state.update { it.copy(material = UiState.Loading) }
        viewModelScope.launch { fetch(showErrors = true) }
    }

    /** Back on the screen (e.g. after a checkout): re-read the server record and the local access silently. */
    fun refresh() {
        if (_state.value.material !is UiState.Success) return
        viewModelScope.launch { fetch(showErrors = false) }
    }

    private suspend fun fetch(showErrors: Boolean) {
        port.material(id).fold(
            onSuccess = { m ->
                val access = port.accessFor(m)
                // TT-040: subscription materials open with a materials plan (Pustaka Ceria) or the full plan.
                val plan = monthlyPlans(port.plans().getOrDefault(emptyList())).let { ps -> ps.firstOrNull { it.access == PlanAccess.MATERIALS } ?: ps.firstOrNull { it.opensMaterials } }
                val activeSub = port.currentSubscription().getOrNull()?.subscription?.let { it.status == "ACTIVE" && it.plan.opensMaterials } == true
                _state.update { it.copy(material = UiState.Success(m), access = access, monthlyPlan = plan ?: it.monthlyPlan, hasActiveSubscription = activeSub) }
            },
            onFailure = { e -> if (showErrors) _state.update { it.copy(material = e.toErrorState()) } },
        )
    }
}

data class LibraryUi(
    val loading: Boolean = true,
    /** Server failed and nothing local exists: full error view. */
    val error: UiText? = null,
    val offline: Boolean = false,
    /** Server failed, local simulated items are still shown with a banner. */
    val serverFailed: Boolean = false,
    val items: List<MergedLibraryItem> = emptyList(),
    val filters: LibraryFilters = LibraryFilters(),
    val demoEnabled: Boolean = false,
    /**
     * Current subscription for the "Langganan" tab (server wins; otherwise a running simulated monthly
     * period, TT-027 S5). Display only: it adds no library items or entitlements. Null when none or failed.
     */
    val subscription: MergedSubscription? = null,
)

class LibraryViewModel(private val port: CommercePort) : ViewModel() {
    private val _state = MutableStateFlow(LibraryUi(demoEnabled = port.demoEnabled))
    val state: StateFlow<LibraryUi> = _state

    init { load() }

    fun load() {
        _state.update { it.copy(loading = it.items.isEmpty(), error = null) }
        viewModelScope.launch {
            val h = port.library()
            val sub = port.currentSubscription().getOrNull()
            val err = h.serverError
            _state.update {
                if (err != null && h.items.isEmpty()) it.copy(loading = false, error = err.userMessage, offline = err is AppError.Offline, items = emptyList(), subscription = sub)
                else it.copy(loading = false, items = h.items, serverFailed = err != null, offline = err is AppError.Offline, subscription = sub)
            }
        }
    }

    /** Switching tabs clears the type chip (the other tab may not have that type). */
    fun setTab(tab: Int) = _state.update { it.copy(filters = it.filters.copy(tab = tab, type = null)) }
    fun setType(type: String?) = _state.update { it.copy(filters = it.filters.copy(type = type)) }
    fun setSort(sort: LibrarySort) = _state.update { it.copy(filters = it.filters.copy(sort = sort)) }
}
