package id.temantumbuh.app.ui.marketplace

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.data.api.userMessage
import id.temantumbuh.app.data.repository.CatalogRepository
import id.temantumbuh.app.data.repository.Page
import id.temantumbuh.app.domain.formatRupiah
import id.temantumbuh.app.domain.model.Category
import id.temantumbuh.app.domain.model.Material
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// Marketplace list state. Only filters that GET /materials supports (docs/api/api.md):
// category_id, sort (newest | popular | price_asc | price_desc), min_price, max_price,
// subscription_eligible. The server filters, sorts and prices; nothing is computed here.

const val SORT_NEWEST = "newest"
const val SEARCH_DEBOUNCE_MS = 400L
/** Prices are integer rupiah; the backend caps material prices at 10,000,000 (9 digits is enough). */
const val PRICE_MAX_DIGITS = 9

data class SortOption(val value: String, val label: String)

val SORT_OPTIONS = listOf(
    SortOption(SORT_NEWEST, "Terbaru"),
    SortOption("popular", "Terpopuler"),
    SortOption("price_asc", "Harga terendah"),
    SortOption("price_desc", "Harga tertinggi"),
)

fun sortLabel(value: String): String = SORT_OPTIONS.firstOrNull { it.value == value }?.label ?: value

enum class FilterKey { CATEGORY, SORT, PRICE, SUBSCRIPTION }

/** Applied filters (kept in the ViewModel so they survive opening a detail and coming back). */
data class MarketFilters(
    val categoryId: String? = null,
    val sort: String = SORT_NEWEST,
    val minPrice: Long? = null,
    val maxPrice: Long? = null,
    val subscriptionOnly: Boolean = false,
) {
    /** Number of active filter groups, shown on the "Filter" button. */
    val activeCount: Int
        get() = listOf(categoryId != null, sort != SORT_NEWEST, minPrice != null || maxPrice != null, subscriptionOnly).count { it }

    fun without(key: FilterKey): MarketFilters = when (key) {
        FilterKey.CATEGORY -> copy(categoryId = null)
        FilterKey.SORT -> copy(sort = SORT_NEWEST)
        FilterKey.PRICE -> copy(minPrice = null, maxPrice = null)
        FilterKey.SUBSCRIPTION -> copy(subscriptionOnly = false)
    }
}

/** One removable chip under the search field. */
data class ActiveFilterChip(val key: FilterKey, val label: String)

fun priceRangeLabel(min: Long?, max: Long?): String? = when {
    min != null && max != null -> "${formatRupiah(min)} – ${formatRupiah(max)}"
    min != null -> "Mulai ${formatRupiah(min)}"
    max != null -> "Sampai ${formatRupiah(max)}"
    else -> null
}

/** Chips for the applied filters, in a stable order (pure, unit-tested). */
fun activeFilterChips(f: MarketFilters, categories: List<Category>): List<ActiveFilterChip> = buildList {
    f.categoryId?.let { id -> add(ActiveFilterChip(FilterKey.CATEGORY, categories.firstOrNull { it.id == id }?.name ?: "Kategori")) }
    if (f.sort != SORT_NEWEST) add(ActiveFilterChip(FilterKey.SORT, sortLabel(f.sort)))
    priceRangeLabel(f.minPrice, f.maxPrice)?.let { add(ActiveFilterChip(FilterKey.PRICE, it)) }
    if (f.subscriptionOnly) add(ActiveFilterChip(FilterKey.SUBSCRIPTION, "Bisa dengan langganan"))
}

/** Keeps digits only, at most [PRICE_MAX_DIGITS]. */
fun sanitizePriceInput(text: String): String = text.filter { it.isDigit() }.take(PRICE_MAX_DIGITS)

/** Empty or 0 means "no bound" (the server treats 0 the same way). */
fun parsePrice(text: String): Long? = sanitizePriceInput(text).toLongOrNull()?.takeIf { it > 0 }

/** Editable copy of the filters inside the bottom sheet; nothing is requested until "Terapkan". */
data class FilterDraft(
    val categoryId: String? = null,
    val sort: String = SORT_NEWEST,
    val minText: String = "",
    val maxText: String = "",
    val subscriptionOnly: Boolean = false,
) {
    val priceError: String?
        get() {
            val min = parsePrice(minText) ?: return null
            val max = parsePrice(maxText) ?: return null
            return if (min > max) "Harga maksimum harus sama dengan atau lebih besar dari harga minimum." else null
        }

    /** null while the draft is invalid. */
    fun toFilters(): MarketFilters? = if (priceError != null) null else
        MarketFilters(categoryId, sort, parsePrice(minText), parsePrice(maxText), subscriptionOnly)

    val activeCount: Int get() = (toFilters() ?: MarketFilters(categoryId, sort, null, null, subscriptionOnly)).activeCount

    companion object {
        fun from(f: MarketFilters) = FilterDraft(
            f.categoryId, f.sort, f.minPrice?.toString().orEmpty(), f.maxPrice?.toString().orEmpty(), f.subscriptionOnly,
        )
    }
}

data class MarketState(
    val query: String = "",
    val filters: MarketFilters = MarketFilters(),
    /** Non-null while the filter sheet is open. */
    val draft: FilterDraft? = null,
    val categories: List<Category> = emptyList(),
    val categoriesFailed: Boolean = false,
    val items: List<Material> = emptyList(),
    val page: Int = 0,
    val hasMore: Boolean = true,
    val loading: Boolean = false,
    val error: String? = null,
    val offline: Boolean = false,
) {
    val isEmpty: Boolean get() = items.isEmpty() && !loading && error == null && !hasMore
    val hasCriteria: Boolean get() = query.isNotBlank() || filters.activeCount > 0
}

/** Narrow port so the ViewModel is unit-testable without Retrofit. */
interface MarketplaceSource {
    suspend fun categories(): Result<List<Category>>
    suspend fun materials(query: String, filters: MarketFilters, page: Int): Result<Page<Material>>
}

class CatalogMarketplaceSource(private val repo: CatalogRepository) : MarketplaceSource {
    override suspend fun categories() = repo.marketplaceCategories()
    override suspend fun materials(query: String, filters: MarketFilters, page: Int) = repo.materials(
        q = query, categoryId = filters.categoryId, sort = filters.sort, page = page,
        subscriptionEligible = filters.subscriptionOnly, minPrice = filters.minPrice, maxPrice = filters.maxPrice,
    )
}

class MarketplaceViewModel(private val source: MarketplaceSource) : ViewModel() {
    constructor(repo: CatalogRepository) : this(CatalogMarketplaceSource(repo))

    private val _state = MutableStateFlow(MarketState())
    val state: StateFlow<MarketState> = _state
    /**
     * Debounced search or refresh (resets the list). While it is pending or running, no further page is
     * requested: the visible list still belongs to the previous query or filters (review A-3).
     */
    private var searchJob: Job? = null
    /** loadMore / retry of the next page of the current list. */
    private var pageJob: Job? = null
    /** Bumped on every reset; a page response from an older generation is dropped instead of appended. */
    private var generation = 0

    init {
        loadCategories()
        refresh()
    }

    fun loadCategories() {
        _state.update { it.copy(categoriesFailed = false) }
        viewModelScope.launch {
            source.categories().fold(
                onSuccess = { c -> _state.update { it.copy(categories = c, categoriesFailed = false) } },
                onFailure = { _state.update { it.copy(categoriesFailed = true) } },
            )
        }
    }

    /** Search is debounced: only the last value after [SEARCH_DEBOUNCE_MS] is requested. */
    fun onQuery(q: String) {
        _state.update { it.copy(query = q) }
        cancelLoads()
        searchJob = viewModelScope.launch { delay(SEARCH_DEBOUNCE_MS); refreshNow() }
    }

    /** Keyboard "Cari": search now instead of waiting for the debounce. */
    fun searchNow() = refresh()

    // ---- filter sheet (draft) ----
    fun openFilters() = _state.update { it.copy(draft = FilterDraft.from(it.filters)) }
    fun closeFilters() = _state.update { it.copy(draft = null) }
    fun editDraft(change: (FilterDraft) -> FilterDraft) = _state.update { s -> s.draft?.let { s.copy(draft = change(it)) } ?: s }
    fun resetDraft() = editDraft { FilterDraft() }

    /** "Terapkan": one request, only when the draft is valid and differs from the applied filters. */
    fun applyDraft() {
        val s = _state.value
        val next = s.draft?.toFilters() ?: return
        _state.update { it.copy(draft = null, filters = next) }
        if (next != s.filters) refresh()
    }

    fun removeFilter(key: FilterKey) {
        val s = _state.value
        val next = s.filters.without(key)
        if (next == s.filters) return
        _state.update { it.copy(filters = next) }
        refresh()
    }

    /** "Reset filter" (empty state): clears search and all filters. */
    fun resetAll() {
        val s = _state.value
        if (s.query.isEmpty() && s.filters == MarketFilters()) return
        _state.update { it.copy(query = "", filters = MarketFilters()) }
        refresh()
    }

    fun refresh() { cancelLoads(); searchJob = viewModelScope.launch { refreshNow() } }

    private fun cancelLoads() {
        searchJob?.cancel()
        pageJob?.cancel()
        generation++
        // `loading` may stay true from a cancelled page: every caller starts a new searchJob right away,
        // whose loadPage ends it (and the skeleton/spinner stays visible until then).
    }

    private suspend fun refreshNow() {
        _state.update { it.copy(items = emptyList(), page = 0, hasMore = true, error = null) }
        loadPage(generation)
    }

    fun loadMore() {
        val s = _state.value
        if (searchJob?.isActive == true || pageJob?.isActive == true) return
        if (s.loading || !s.hasMore || s.error != null || s.items.isEmpty()) return
        val gen = generation
        pageJob = viewModelScope.launch { loadPage(gen) }
    }

    private suspend fun loadPage(gen: Int) {
        val s = _state.value
        _state.update { it.copy(loading = true) }
        val result = source.materials(s.query, s.filters, s.page + 1)
        if (gen != generation) return // the list was reset meanwhile: this page belongs to the old one
        result.fold(
            onSuccess = { p ->
                _state.update {
                    it.copy(items = it.items + p.items, page = p.page, hasMore = p.hasMore && p.items.isNotEmpty(), loading = false, offline = false)
                }
            },
            onFailure = { e -> _state.update { it.copy(loading = false, error = e.userMessage, offline = e is AppError.Offline) } },
        )
    }

    fun retry() {
        if (_state.value.loading || searchJob?.isActive == true || pageJob?.isActive == true) return
        _state.update { it.copy(error = null) }
        val gen = generation
        pageJob = viewModelScope.launch { loadPage(gen) }
    }
}
