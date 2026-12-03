package id.temantumbuh.app.ui.learning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import id.temantumbuh.app.AppContainer
import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.ui.common.userMessage
import id.temantumbuh.app.data.demo.ChildProfileView
import id.temantumbuh.app.data.demo.DateRange
import id.temantumbuh.app.data.demo.DateSort
import id.temantumbuh.app.data.demo.DemoFilters
import id.temantumbuh.app.data.demo.LearningHistoryEntry
import id.temantumbuh.app.domain.JAKARTA
import id.temantumbuh.app.domain.parseInstant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import id.temantumbuh.app.ui.common.UiText

/*
 * Learning history (A-04, TT-030). Data: demo mode off -> `GET /learning/sessions` (all pages); demo mode -> the
 * same plus the local progress marks. The endpoint has no filter parameters, so category, child, date range and
 * sort are applied on the device by the pure functions below (unit-tested).
 */

/** Filters of the learning history. Null category / child / bound = all. The date range is inclusive. */
data class HistoryFilters(
    val category: String? = null,
    val childId: String? = null,
    val from: LocalDate? = null,
    val to: LocalDate? = null,
    val sort: DateSort = DateSort.NEWEST_FIRST,
) {
    val range: DateRange get() = DateRange(from, to)
    val hasRange: Boolean get() = from != null || to != null
    /** Any filter other than the sort is set. */
    val active: Boolean get() = category != null || childId != null || hasRange

    /** Range from the picker; the bounds are swapped when [a] is after [b]. */
    fun withRange(a: LocalDate?, b: LocalDate?): HistoryFilters =
        if (a != null && b != null && a.isAfter(b)) copy(from = b, to = a) else copy(from = a, to = b)

    fun clearRange(): HistoryFilters = copy(from = null, to = null)

    /** Clears every filter, keeps the sort. */
    fun cleared(): HistoryFilters = HistoryFilters(sort = sort)
}

object LearningHistoryLogic {
    /** Rows on the main Riwayat Belajar screen before "Lihat Semua". */
    const val RECENT_COUNT = 5

    /**
     * Filtered and sorted rows (pure). A child filter matches only entries linked to that child (sessions without
     * a child are not shown for it). Entries without a parseable date are excluded by a date range and go last.
     */
    fun filter(entries: List<LearningHistoryEntry>, f: HistoryFilters, zone: ZoneId = JAKARTA): List<LearningHistoryEntry> {
        val range = f.range
        val rows = entries.filter { e ->
            (f.category == null || f.category in e.categoryCodes) &&
                (f.childId == null || e.childProfileId == f.childId) &&
                range.contains(parseInstant(e.at), zone)
        }
        return DemoFilters.sortByDate(rows, f.sort) { parseInstant(it.at) }
    }

    /** The newest [count] rows matching [f] (its sort is ignored: recent = newest first) (pure). */
    fun recent(entries: List<LearningHistoryEntry>, f: HistoryFilters, count: Int = RECENT_COUNT, zone: ZoneId = JAKARTA) =
        filter(entries, f.copy(sort = DateSort.NEWEST_FIRST), zone).take(count)
}

data class LearningHistoryUi(
    val loading: Boolean = true,
    /** Server history and local progress both unavailable: full error view. */
    val error: UiText? = null,
    val offline: Boolean = false,
    /** The server read failed but local entries are shown (demo mode). */
    val serverFailed: Boolean = false,
    val entries: List<LearningHistoryEntry> = emptyList(),
    val children: List<ChildProfileView> = emptyList(),
    /** Display name per "CATEGORY/key" for local entries. */
    val itemNames: Map<String, String> = emptyMap(),
    val filters: HistoryFilters = HistoryFilters(),
    val demoEnabled: Boolean = false,
)

class LearningHistoryViewModel(private val c: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(LearningHistoryUi(demoEnabled = c.demo.enabled))
    val state: StateFlow<LearningHistoryUi> = _state

    init { load() }

    fun load() {
        _state.update { it.copy(loading = it.entries.isEmpty(), error = null) }
        viewModelScope.launch {
            val history = c.demo.learning.history()
            val children = c.demo.children.list()
            val err = history.serverError
            if (err != null && history.items.isEmpty()) {
                _state.update { it.copy(loading = false, error = err.userMessage, offline = err is AppError.Offline, children = children) }
                return@launch
            }
            // Names for local entries: content of their categories (Room cache-aside).
            val names = mutableMapOf<String, String>()
            history.items.filter { it.contentKey != null }.flatMap { it.categoryCodes }.distinct().forEach { code ->
                c.learningRepository.contents(code).getOrNull()?.data?.forEach { content ->
                    names["$code/${content.key.ifBlank { content.id }}"] = content.wordId ?: content.display
                }
            }
            _state.update {
                it.copy(
                    loading = false, entries = history.items, children = children, itemNames = names,
                    serverFailed = err != null, offline = err is AppError.Offline,
                    // A child that no longer exists is not kept as a filter.
                    filters = it.filters.takeIf { f -> f.childId == null || children.any { ch -> ch.profile.id == f.childId } }
                        ?: it.filters.copy(childId = null),
                )
            }
        }
    }

    fun setCategory(code: String?) = _state.update { it.copy(filters = it.filters.copy(category = code)) }
    fun setChild(id: String?) = _state.update { it.copy(filters = it.filters.copy(childId = id)) }
    fun setRange(from: LocalDate?, to: LocalDate?) = _state.update { it.copy(filters = it.filters.withRange(from, to)) }
    fun clearRange() = _state.update { it.copy(filters = it.filters.clearRange()) }
    fun setSort(sort: DateSort) = _state.update { it.copy(filters = it.filters.copy(sort = sort)) }
    fun clearFilters() = _state.update { it.copy(filters = it.filters.cleared()) }
}
