package id.temantumbuh.app.ui.marketplace

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.ui.common.userMessage
import androidx.annotation.StringRes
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

import id.temantumbuh.app.R
import id.temantumbuh.app.ui.common.UiText

// Marketplace list state. Only filters that GET /materials supports (docs/api/api.md):
// category_id, sort (newest | popular | price_asc | price_desc), min_price, max_price,
// subscription_eligible. The server filters, sorts and prices; nothing is computed here.

const val SORT_NEWEST = "newest"
const val SEARCH_DEBOUNCE_MS = 400L
/** Prices are integer rupiah; the backend caps material prices at 10,000,000 (9 digits is enough). */
const val PRICE_MAX_DIGITS = 9

data class SortOption(val value: String, @StringRes val label: Int)

val SORT_OPTIONS = listOf(
    SortOption(SORT_NEWEST, R.string.sort_newest),
    SortOption("popular", R.string.sort_popular),
    SortOption("price_asc", R.string.sort_price_low),
    SortOption("price_desc", R.string.sort_price_high),
)

fun sortLabel(value: String): UiText = SORT_OPTIONS.firstOrNull { it.value == value }?.let { UiText.res(it.label) } ?: UiText.raw(value)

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
data class ActiveFilterChip(val key: FilterKey, val label: UiText)

fun priceRangeLabel(min: Long?, max: Long?): UiText? = when {
    min != null && max != null -> UiText.raw("${formatRupiah(min)} – ${formatRupiah(max)}")
    min != null -> UiText.res(R.string.price_from, formatRupiah(min))
    max != null -> UiText.res(R.string.price_up_to, formatRupiah(max))
    else -> null
}

/** Chips for the applied filters, in a stable order (pure, unit-tested). */
fun activeFilterChips(f: MarketFilters, categories: List<Category>): List<ActiveFilterChip> = buildList {
    f.categoryId?.let { id -> add(ActiveFilterChip(FilterKey.CATEGORY, categories.firstOrNull { it.id == id }?.name?.let { UiText.raw(it) } ?: UiText.res(R.string.filter_category))) }
    if (f.sort != SORT_NEWEST) add(ActiveFilterChip(FilterKey.SORT, sortLabel(f.sort)))
    priceRangeLabel(f.minPrice, f.maxPrice)?.let { add(ActiveFilterChip(FilterKey.PRICE, it)) }
    if (f.subscriptionOnly) add(ActiveFilterChip(FilterKey.SUBSCRIPTION, UiText.res(R.string.material_with_subscription)))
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
    val priceError: UiText?
        get() {
            val min = parsePrice(minText) ?: return null
            val max = parsePrice(maxText) ?: return null
            return if (min > max) UiText.res(R.string.price_range_error) else null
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

/**
 * What the Parent already has (TT-030): material ids from `GET /me/library` (PURCHASE or SUBSCRIPTION; in demo
 * mode plus local simulated purchases) and whether `GET /me/subscription` is ACTIVE.
 */
data class Ownership(val ownedIds: Set<String> = emptySet(), val subscriptionActive: Boolean = false)

/**
 * True when the store should hide [m] (pure): owned by id, or subscription access (eligible material and an
 * ACTIVE subscription), or the server's own `access` on the record says so. Never by title.
 */
fun isOwnedMaterial(m: Material, o: Ownership): Boolean =
    m.id in o.ownedIds ||
        (o.subscriptionActive && m.subscriptionEligible) ||
        m.access?.owned == true || m.access?.viaSubscription == true

/** The store list without owned materials; [o] null (ownership unknown) shows everything (pure). */
fun visibleStoreItems(items: List<Material>, o: Ownership?): List<Material> =
    if (o == null) items else items.filterNot { isOwnedMaterial(it, o) }

/** Ownership reads for the store (unit-testable with a fake). */
fun interface OwnershipSource {
    suspend fun ownership(): Result<Ownership>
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
    val error: UiText? = null,
    val offline: Boolean = false,
    /** Server total of the current search (`meta.total`); null until the first page arrived. */
    val total: Int? = null,
    /** What the Parent already owns; null until known (then nothing is hidden). */
    val ownership: Ownership? = null,
    val childName: String? = null,
    val childNeeds: List<String> = emptyList(),
) {
    /** The rows shown: loaded materials minus the owned ones, prioritized by selected child's needs. */
    val visibleItems: List<Material>
        get() {
            val base = visibleStoreItems(items, ownership)
            return if (filters.sort == SORT_NEWEST && childNeeds.isNotEmpty()) {
                prioritizeByChildNeeds(base, childNeeds)
            } else {
                base
            }
        }
    /** Loaded materials hidden because they are owned. */
    val hiddenOwned: Int get() = items.size - visibleItems.size
    /** Nothing at all matches (server list empty). */
    val isEmpty: Boolean get() = items.isEmpty() && !loading && error == null && !hasMore
    /** Everything that matches is already owned (friendly empty state with a link to Materi Saya). */
    val allOwned: Boolean get() = items.isNotEmpty() && visibleItems.isEmpty() && !loading && error == null && !hasMore
    val hasCriteria: Boolean get() = query.isNotBlank() || filters.activeCount > 0
    /** Count line: the server total when nothing is hidden, the exact visible count once every page is loaded. */
    val countText: UiText?
        get() = when {
            hiddenOwned == 0 -> materialCountText(total)
            !hasMore -> materialCountText(visibleItems.size)
            else -> materialCountText(total?.let { (it - hiddenOwned).coerceAtLeast(visibleItems.size) } ?: visibleItems.size)
        }
}

/** Keywords for matching a child's learning need against material title, description, or category. */
fun needKeywords(need: String): List<String> {
    val n = need.trim().lowercase()
    if (n.isEmpty()) return emptyList()
    return when {
        "inggris" in n || "english" in n || "bing" in n -> listOf("inggris", "english", "bing")
        else -> n.split(' ', ',', '/').filter { it.length >= 3 }.ifEmpty { listOf(n) }
    }
}

fun matchesChildNeeds(m: Material, needs: List<String>): Boolean {
    if (needs.isEmpty()) return false
    val haystack = listOfNotNull(m.title, m.description, m.category?.name).joinToString(" ").lowercase()
    return needs.any { need -> needKeywords(need).any { kw -> kw in haystack } }
}

fun prioritizeByChildNeeds(items: List<Material>, needs: List<String>): List<Material> {
    if (needs.isEmpty()) return items
    val (matched, rest) = items.partition { matchesChildNeeds(it, needs) }
    return matched + rest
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

class MarketplaceViewModel(
    private val source: MarketplaceSource,
    /** TT-030: owned materials are hidden from the store; null = nothing is hidden. */
    private val ownershipSource: OwnershipSource? = null,
) : ViewModel() {
    constructor(repo: CatalogRepository, ownership: OwnershipSource? = null) : this(CatalogMarketplaceSource(repo), ownership)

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

    private var ownershipJob: Job? = null

    init {
        loadCategories()
        refreshOwnership()
        refresh()
    }

    /**
     * Re-reads what the Parent owns (store opened, back from a checkout or a detail). A failed read keeps the last
     * known ownership; it never hides more than the server reported.
     */
    fun setChildProfile(name: String?, needs: List<String>) {
        _state.update { it.copy(childName = name, childNeeds = needs) }
    }

    fun refreshOwnership() {
        val src = ownershipSource ?: return
        if (ownershipJob?.isActive == true) return
        ownershipJob = viewModelScope.launch {
            src.ownership().onSuccess { o ->
                _state.update { it.copy(ownership = o) }
                fillIfAllHidden()
            }
        }
    }

    /** When every loaded row is owned but more pages exist, load the next one so the list is not blank. */
    private fun fillIfAllHidden() {
        val s = _state.value
        if (s.items.isNotEmpty() && s.visibleItems.isEmpty() && s.hasMore && !s.loading && s.error == null) loadMore()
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

    /** Category chip (Design A, A-06): applied at once, one request. Null = all categories. */
    fun setCategory(id: String?) = applyFilters(_state.value.filters.copy(categoryId = id))

    /** Sort menu (A-06): applied at once, one request. */
    fun setSort(value: String) = applyFilters(_state.value.filters.copy(sort = value))

    private fun applyFilters(next: MarketFilters) {
        if (next == _state.value.filters) return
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
        _state.update { it.copy(items = emptyList(), page = 0, hasMore = true, error = null, total = null) }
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
                    it.copy(items = it.items + p.items, page = p.page, hasMore = p.hasMore && p.items.isNotEmpty(), loading = false, offline = false, total = p.total)
                }
                // Owned rows are hidden: keep loading while a whole page was hidden and more exist.
                val now = _state.value
                if (now.visibleItems.isEmpty() && now.hasMore && gen == generation) loadPage(gen)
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
