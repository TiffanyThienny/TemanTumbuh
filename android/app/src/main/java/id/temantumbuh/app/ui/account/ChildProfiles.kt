package id.temantumbuh.app.ui.account

import androidx.lifecycle.ViewModel
import id.temantumbuh.app.domain.model.Subscription
import id.temantumbuh.app.data.myobjects.MyObjectStore
import id.temantumbuh.app.ui.tracing.TracingProgress
import androidx.lifecycle.viewModelScope
import id.temantumbuh.app.AppContainer
import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.ui.common.userMessage
import id.temantumbuh.app.data.demo.ChildErrorCodes
import id.temantumbuh.app.data.demo.ChildProfileRules
import id.temantumbuh.app.data.demo.ChildProfileView
import id.temantumbuh.app.data.demo.DemoClock
import id.temantumbuh.app.data.demo.DemoWriteGuardPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

import id.temantumbuh.app.R
import id.temantumbuh.app.ui.common.UiText

/*
 * Child learning profiles on Akun (ADR 0007 data rules): nickname, birth year and learning needs only. No photo,
 * no full date of birth, never an account or login. The estimated age is only an estimate.
 * - Demo mode (debug, ADR 0017): the local Room store (TT-027 S5).
 * - Demo mode off (TT-030, ADR 0018 as amended in TT-033): the server (`/me/children`). Adding any profile needs
 *   an ACTIVE subscription ("Premium"), decided by the server (402 CHILD_LIMIT_REACHED, limit 0). Existing
 *   profiles are never locked: they stay readable, editable, deletable and usable for learning when the
 *   subscription ends. A `locked` field from an older server is ignored.
 */

/** Narrow port over `AppContainer.demo` (unit-testable with a fake). */
interface ChildProfilePort {
    /** True only in a debug build with demo mode on. */
    val demoEnabled: Boolean
    /** True when profiles come from the server (demo mode off). Default false keeps older fakes local-only. */
    val serverMode: Boolean get() = false
    /** Changes of the profiles (local store, or server writes); the Akun list reloads on every change. */
    val changes: StateFlow<Long>
    fun currentYear(): Int
    suspend fun list(): List<ChildProfileView>
    /** Like [list], but a server failure is reported. */
    suspend fun load(): Result<List<ChildProfileView>> = Result.success(list())
    suspend fun selectedId(): String?
    suspend fun select(id: String?): Result<Unit>
    suspend fun create(nickname: String, birthYear: Int, learningNeeds: List<String>): Result<ChildProfileView>
    suspend fun update(id: String, nickname: String, birthYear: Int, learningNeeds: List<String>): Result<ChildProfileView>
    suspend fun delete(id: String): Result<Unit>
    /** "Reset data demo": clears the local demo store and reseeds the default child profiles. */
    suspend fun reset(): Result<Unit>
    /** Server mode: true when `GET /me/subscription` reports an ACTIVE subscription (never decided locally). */
    suspend fun subscriptionActive(): Result<Boolean> = Result.success(false)
    /** Server mode: the ACTIVE subscription (plan name and end date shown on Akun); null when there is none. */
    suspend fun activeSubscription(): Result<Subscription?> = Result.success(null)
}

class ContainerChildProfilePort(private val c: AppContainer, private val clock: DemoClock = DemoClock()) : ChildProfilePort {
    override val demoEnabled: Boolean get() = c.demo.enabled
    override val serverMode: Boolean get() = c.demo.children.usesServer
    override val changes: StateFlow<Long> get() = c.demo.children.changes
    override fun currentYear() = clock.currentYear()
    override suspend fun list() = c.demo.children.list()
    override suspend fun load() = c.demo.children.load()
    override suspend fun selectedId() = c.demo.children.selectedId()
    override suspend fun select(id: String?) = c.demo.children.select(id)
    override suspend fun create(nickname: String, birthYear: Int, learningNeeds: List<String>) =
        c.demo.children.create(nickname, birthYear, learningNeeds)
    override suspend fun update(id: String, nickname: String, birthYear: Int, learningNeeds: List<String>) =
        c.demo.children.update(id, nickname, birthYear, learningNeeds)
    /** Also deletes the child's local data on this phone (Benda Kesayanganku photos, Menggambar Ajaib progress). */
    override suspend fun delete(id: String) = c.demo.children.delete(id).onSuccess {
        MyObjectStore.deleteChild(c.appContext, id)
        TracingProgress.deleteChild(c.appContext, id)
    }
    override suspend fun reset() = c.demo.reset()
    // Server only: a simulated (demo) subscription never opens a server profile.
    override suspend fun subscriptionActive() = c.commerceRepository.currentSubscription().map { isActiveSubscription(it) }
    override suspend fun activeSubscription() = c.commerceRepository.currentSubscription().map { it?.takeIf(::isActiveSubscription) }
}

// ---------------------------------------------------------------- pure helpers (unit-tested)

/**
 * Fixed learning-need chips of the form; stored values outside this list are kept as extra chips. The values
 * are stored as they are (Indonesian data); the chip label follows the app language ([learningNeedLabel]).
 */
val LEARNING_NEED_OPTIONS = listOf("Angka", "Huruf", "Kosakata", "Benda", "Motorik", "Bahasa Inggris")

private val LEARNING_NEED_LABELS = mapOf(
    "angka" to R.string.need_numbers, "huruf" to R.string.need_letters, "kosakata" to R.string.need_vocabulary,
    "benda" to R.string.need_objects, "motorik" to R.string.need_motor, "bahasa inggris" to R.string.need_english,
)

/** Label of a learning need: the fixed options in the app language, free text as entered. */
fun learningNeedLabel(need: String): UiText =
    LEARNING_NEED_LABELS[need.trim().lowercase()]?.let { UiText.res(it) } ?: UiText.raw(need)

private val NEEDS_MAX_ERROR: UiText get() = UiText.res(R.string.child_error_needs_max, ChildProfileRules.NEEDS_MAX)

/** Field keys of `VALIDATION_ERROR` (same as [ChildProfileRules.validate]). */
const val CHILD_FIELD_NICKNAME = "nickname"
const val CHILD_FIELD_BIRTH_YEAR = "birth_year"
const val CHILD_FIELD_NEEDS = "learning_needs"

/** "±5 tahun" (the estimate is never shown as an exact age). */
fun childAgeText(estimatedAge: Int): UiText = UiText.plural(R.plurals.child_age, estimatedAge, estimatedAge)

/** "±5 tahun · perkiraan" for the birth-year field. */
fun childAgeEstimateText(birthYear: Int, currentYear: Int): UiText =
    ChildProfileRules.estimatedAge(birthYear, currentYear).let { UiText.plural(R.plurals.child_age_estimate, it, it) }

/** Notice for an existing profile whose estimated age is 8 or older (kept, ADR 0007). */
val CHILD_AGE_NOTICE: UiText = UiText.res(R.string.child_age_notice)

/**
 * Birth years offered by the picker, newest first: the years with an estimated age 0..7. When editing a
 * profile whose stored year is older (now 8+), that year is kept as an option so it stays unchanged.
 */
fun birthYearOptions(currentYear: Int, existingBirthYear: Int? = null): List<Int> {
    val years = (currentYear downTo currentYear - ChildProfileRules.MAX_NEW_AGE).toMutableList()
    if (existingBirthYear != null && existingBirthYear !in years) years += existingBirthYear
    return years.sortedDescending()
}

/** Options of the needs dropdown: the fixed options plus stored or custom needs that are not among them. */
fun learningNeedChips(selected: List<String>): List<String> =
    LEARNING_NEED_OPTIONS + selected.filter { s -> LEARNING_NEED_OPTIONS.none { it.equals(s, ignoreCase = true) } }

/** Toggles [need] (case-insensitive) keeping the order of the remaining needs. */
fun toggledNeeds(selected: List<String>, need: String): List<String> =
    if (selected.any { it.equals(need, ignoreCase = true) }) selected.filterNot { it.equals(need, ignoreCase = true) }
    else selected + need

/** The needs that are saved: the selected needs plus optional free text (normalised, no duplicates). */
fun needsToSave(selected: List<String>, extra: String = ""): List<String> {
    val all = ChildProfileRules.normalizeNeeds(selected + extra)
    return all.distinctBy { it.lowercase() }
}

/** True when [e] is the demo write guard's refusal (a write that never left the device). */
fun isDemoReadOnly(e: Throwable?): Boolean = (e as? AppError.Api)?.code == DemoWriteGuardPolicy.ERROR_CODE

/** True only for a server subscription with status ACTIVE (pure). A redirect back from Snap never counts. */
fun isActiveSubscription(sub: id.temantumbuh.app.domain.model.Subscription?): Boolean = sub?.status == "ACTIVE"

/** What "Tambah anak" opens (TT-030, ADR 0018). */
enum class AddChildGate { FORM, PREMIUM }

/**
 * Server mode (ADR 0018 amended, TT-033): without an ACTIVE subscription the Premium offer opens instead of the
 * form, also for the first profile (pure). [subscriptionActive] null = unknown (the read failed): the form opens
 * and the server decides (402). Demo mode keeps the local behaviour (no limit), so this is only used in server mode.
 */
fun addChildGate(subscriptionActive: Boolean?, existingCount: Int = 1): AddChildGate =
    if (subscriptionActive == false && existingCount >= 1) AddChildGate.PREMIUM else AddChildGate.FORM

/**
 * Compact text of the selected needs for the dropdown field (pure): the first [maxShown] labels, then "+N"
 * for the rest; empty when nothing is selected.
 */
fun compactNeedsText(labels: List<String>, maxShown: Int = 2): String {
    if (labels.isEmpty()) return ""
    val shown = labels.take(maxShown).joinToString(", ")
    val rest = labels.size - maxShown
    return if (rest > 0) "$shown +$rest" else shown
}

/**
 * [text] cut to at most [max] UTF-16 units without splitting a code point (an emoji or other surrogate pair is
 * dropped whole rather than cut in half) (pure; TT-033 review L-5).
 */
fun takeWholeCodePoints(text: String, max: Int): String {
    if (text.length <= max) return text
    var end = 0
    var i = 0
    while (i < text.length) {
        val next = i + Character.charCount(text.codePointAt(i))
        if (next > max) break
        end = next
        i = next
    }
    return text.substring(0, end)
}

/** Result of adding a custom learning need ("Lainnya…", TT-033). */
enum class CustomNeedResult { ADDED, EMPTY, DUPLICATE, TOO_LONG, LIMIT }

/**
 * Adds a custom need (pure): trimmed, at most [ChildProfileRules.NEED_MAX_LENGTH] characters, at most
 * [ChildProfileRules.NEEDS_MAX] needs; a case-insensitive duplicate is not added again.
 */
fun addCustomNeed(selected: List<String>, text: String): Pair<List<String>, CustomNeedResult> {
    val need = text.replace('\n', ' ').replace('\r', ' ').trim()
    return when {
        need.isEmpty() -> selected to CustomNeedResult.EMPTY
        // The server limit counts UTF-16 units (Kotlin length); the input is capped by code points (no split emoji).
        need.length > ChildProfileRules.NEED_MAX_LENGTH -> selected to CustomNeedResult.TOO_LONG
        selected.any { it.equals(need, ignoreCase = true) } -> selected to CustomNeedResult.DUPLICATE
        selected.size >= ChildProfileRules.NEEDS_MAX -> selected to CustomNeedResult.LIMIT
        else -> (selected + need) to CustomNeedResult.ADDED
    }
}

/** True when a save failed because the server's subscriber-only limit refused it (402, limit 0; ADR 0018 amended). */
fun isChildLimitReached(e: Throwable?): Boolean = (e as? AppError.Api)?.code == ChildErrorCodes.LIMIT_REACHED

/** Honest notes for server writes that demo mode does not send (ADR 0017 write guard). */
object DemoWriteNotes {
    val PROFILE: UiText = UiText.res(R.string.demo_note_profile)
    val PASSWORD: UiText = UiText.res(R.string.demo_note_password)
    val NOTIF_PREFS: UiText = UiText.res(R.string.demo_note_notif_prefs)
    val LANGUAGE: UiText = UiText.res(R.string.demo_note_language)
    val NOTIFICATIONS_READ: UiText = UiText.res(R.string.demo_note_notifications_read)
}

// ---------------------------------------------------------------- Akun: children section

data class AccountChildrenUi(
    val demoEnabled: Boolean = false,
    /** Profiles come from the server (demo mode off, TT-030). */
    val serverMode: Boolean = false,
    val loading: Boolean = true,
    /** Server mode: the list could not be loaded. */
    val error: UiText? = null,
    val offline: Boolean = false,
    val children: List<ChildProfileView> = emptyList(),
    val selectedId: String? = null,
    val resetting: Boolean = false,
    val message: UiText? = null,
    val messageIsError: Boolean = false,
    /** Server mode: the server reports an ACTIVE subscription; null = unknown (not read or the read failed). */
    val premium: Boolean? = null,
    /** Server mode: the ACTIVE subscription, for "Paket aktif · <plan>" (display only). */
    val activeSubscription: Subscription? = null,
) {
    /** TT-043: a further profile needs Premium (server mode, one free profile, ADR 0018); shown on "+ Tambah". */
    val addNeedsPremium: Boolean get() = serverMode && premium == false && children.isNotEmpty()

    /** Profiles can be shown and edited (local demo store or server). */
    val available: Boolean get() = demoEnabled || serverMode
    val selected: ChildProfileView? get() = children.firstOrNull { it.profile.id == selectedId }
}

class AccountChildrenViewModel(private val port: ChildProfilePort) : ViewModel() {
    private val available = port.demoEnabled || port.serverMode
    private val _state = MutableStateFlow(
        AccountChildrenUi(demoEnabled = port.demoEnabled, serverMode = port.serverMode, loading = available),
    )
    val state: StateFlow<AccountChildrenUi> = _state

    init {
        if (available) {
            load()
            // Edits on the form screen (and the reset) change the profiles: reload quietly.
            viewModelScope.launch { port.changes.drop(1).collect { reload() } }
        }
    }

    fun load() {
        if (!available) return
        viewModelScope.launch { reload() }
    }

    private suspend fun reload() {
        port.load().fold(
            onSuccess = { list ->
                val sel = port.selectedId()
                // Display only: the server still decides on create (402 CHILD_LIMIT_REACHED).
                val premium = if (port.serverMode) port.subscriptionActive().getOrNull() else null
                val activeSub = if (port.serverMode && premium == true) port.activeSubscription().getOrNull() else null
                _state.update { it.copy(loading = false, error = null, children = list, selectedId = sel, premium = premium, activeSubscription = activeSub) }
            },
            onFailure = { e ->
                _state.update { it.copy(loading = false, error = e.userMessage, offline = e is AppError.Offline) }
            },
        )
    }

    fun select(id: String) {
        if (!available || id == _state.value.selectedId) return
        viewModelScope.launch {
            port.select(id).fold(
                { _state.update { it.copy(selectedId = id, message = null) } },
                { e -> _state.update { it.copy(message = e.userMessage, messageIsError = true) } },
            )
        }
    }

    fun reset() {
        if (!port.demoEnabled || _state.value.resetting) return
        _state.update { it.copy(resetting = true, message = null) }
        viewModelScope.launch {
            val r = port.reset()
            reload()
            _state.update {
                it.copy(
                    resetting = false,
                    message = r.fold({ UiText.res(R.string.demo_reset_done) }, { e -> e.userMessage }),
                    messageIsError = r.isFailure,
                )
            }
        }
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }
}

// ---------------------------------------------------------------- child profile form

data class ChildFormUi(
    val demoEnabled: Boolean = false,
    /** Profiles come from the server (demo mode off, TT-030). */
    val serverMode: Boolean = false,
    val isEdit: Boolean = false,
    val loading: Boolean = false,
    val notFound: Boolean = false,
    /** Server mode: the profile or the gate check could not be loaded (retry). */
    val loadError: UiText? = null,
    val nickname: String = "",
    val birthYear: Int? = null,
    /** Stored birth year when editing (kept even when the child is now 8+). */
    val storedBirthYear: Int? = null,
    val needs: List<String> = emptyList(),
    /** New profile only: select it as the active learning profile after saving. */
    val selectAfterSave: Boolean = true,
    val isSelected: Boolean = false,
    val ageNotice: Boolean = false,
    /** Server's `estimated_age` of the stored profile (review L-6). */
    val estimatedAge: Int? = null,
    /**
     * Server mode, new profile: the Premium offer must open instead of the form (no ACTIVE subscription, or the
     * server answered 402 CHILD_LIMIT_REACHED; TT-033: also for the first profile). The screen navigates once.
     */
    val needsPremium: Boolean = false,
    /** Field errors by `VALIDATION_ERROR` key. Shown after the first save attempt. */
    val errors: Map<String, UiText> = emptyMap(),
    val saving: Boolean = false,
    val deleting: Boolean = false,
    val message: UiText? = null,
    /** Saved or deleted: the screen goes back. */
    val finished: Boolean = false,
) {
    val available: Boolean get() = demoEnabled || serverMode
}

class ChildFormViewModel(private val id: String?, private val port: ChildProfilePort) : ViewModel() {
    val currentYear: Int = port.currentYear()
    private val available = port.demoEnabled || port.serverMode
    private val _state = MutableStateFlow(
        ChildFormUi(
            demoEnabled = port.demoEnabled, serverMode = port.serverMode, isEdit = id != null,
            loading = available && (id != null || port.serverMode),
        ),
    )
    val state: StateFlow<ChildFormUi> = _state

    init { if (available) load() }

    /** Loads the profile to edit, or (server mode, new profile) checks whether the Premium offer must open. */
    fun load() {
        if (!available) return
        if (id == null && !port.serverMode) return
        _state.update { it.copy(loading = true, loadError = null) }
        viewModelScope.launch {
            if (id == null) {
                // The server is still the authority: a failed subscription read lets the form open (402 then).
                val subActive = port.subscriptionActive().getOrNull()
                val existingCount = if (subActive == false) port.load().getOrNull()?.size ?: 0 else 0
                val gate = addChildGate(subActive, existingCount)
                _state.update { it.copy(loading = false, needsPremium = gate == AddChildGate.PREMIUM) }
                return@launch
            }
            val list = port.load().getOrElse { e ->
                _state.update { it.copy(loading = false, loadError = e.userMessage) }
                return@launch
            }
            val found = list.firstOrNull { it.profile.id == id }
            val sel = port.selectedId()
            _state.update {
                if (found == null) it.copy(loading = false, notFound = true)
                else it.copy(
                    loading = false,
                    nickname = found.profile.nickname,
                    birthYear = found.profile.birthYear,
                    storedBirthYear = found.profile.birthYear,
                    needs = found.profile.learningNeeds,
                    isSelected = sel == id,
                    ageNotice = found.ageNotice,
                    estimatedAge = found.estimatedAge,
                )
            }
        }
    }

    /**
     * Back on the screen (ON_RESUME): a failed load is read again from the server. An open edit form is not
     * reloaded (that would discard the parent's changes).
     */
    fun refreshOnResume() {
        if (_state.value.loadError != null) load()
    }

    /** The screen opened the Premium offer; do not navigate again. */
    fun premiumShown() = _state.update { it.copy(needsPremium = false) }

    /** Input is capped at the nickname maximum; validation still reports an empty name. */
    fun setNickname(v: String) = _state.update { s ->
        val next = v.take(ChildProfileRules.NICKNAME_MAX)
        s.copy(nickname = next, errors = if (s.errors.isEmpty()) s.errors else validate(s.copy(nickname = next)))
    }

    fun setBirthYear(y: Int) = _state.update { s ->
        s.copy(birthYear = y, errors = if (s.errors.isEmpty()) s.errors else validate(s.copy(birthYear = y)))
    }

    /** Checks or unchecks a need in the dropdown; a new check beyond [ChildProfileRules.NEEDS_MAX] is refused. */
    fun toggleNeed(need: String) = _state.update { s ->
        val adding = s.needs.none { it.equals(need, ignoreCase = true) }
        if (adding && s.needs.size >= ChildProfileRules.NEEDS_MAX) {
            s.copy(errors = s.errors + (CHILD_FIELD_NEEDS to NEEDS_MAX_ERROR))
        } else {
            val next = toggledNeeds(s.needs, need)
            s.copy(needs = next, errors = revalidateNeeds(s, next))
        }
    }

    /**
     * "Lainnya…": adds a custom need (max 60 characters, at most 10 needs). Returns the result; the dialog stays
     * open with an inline message for [CustomNeedResult.DUPLICATE] (review L-5).
     */
    fun addCustomNeed(text: String): CustomNeedResult {
        val s = _state.value
        val (next, r) = addCustomNeed(s.needs, text)
        when (r) {
            CustomNeedResult.ADDED -> _state.update { it.copy(needs = next, errors = revalidateNeeds(it, next)) }
            CustomNeedResult.DUPLICATE -> Unit
            CustomNeedResult.LIMIT -> _state.update { it.copy(errors = it.errors + (CHILD_FIELD_NEEDS to NEEDS_MAX_ERROR)) }
            CustomNeedResult.TOO_LONG -> _state.update {
                it.copy(errors = it.errors + (CHILD_FIELD_NEEDS to UiText.res(R.string.child_error_need_length, ChildProfileRules.NEED_MAX_LENGTH)))
            }
            CustomNeedResult.EMPTY -> Unit
        }
        return r
    }

    private fun revalidateNeeds(s: ChildFormUi, next: List<String>): Map<String, UiText> =
        if (s.errors.isEmpty()) s.errors else validate(s.copy(needs = next))

    fun setSelectAfterSave(v: Boolean) = _state.update { it.copy(selectAfterSave = v) }

    private fun validate(s: ChildFormUi): Map<String, UiText> {
        val errors = ChildProfileRules.validate(
            s.nickname, s.birthYear ?: Int.MIN_VALUE, needsToSave(s.needs), currentYear, s.storedBirthYear,
        ).toMutableMap()
        if (s.birthYear == null) errors[CHILD_FIELD_BIRTH_YEAR] = UiText.res(R.string.child_error_birth_year_required)
        return errors
    }

    fun save() {
        val s = _state.value
        if (!available || s.saving || s.deleting || s.loading || s.notFound || s.loadError != null) return
        val errors = validate(s)
        if (errors.isNotEmpty()) { _state.update { it.copy(errors = errors, message = null) }; return }
        _state.update { it.copy(saving = true, errors = emptyMap(), message = null) }
        val needs = needsToSave(s.needs)
        viewModelScope.launch {
            val result = if (id == null) port.create(s.nickname, s.birthYear!!, needs) else port.update(id, s.nickname, s.birthYear!!, needs)
            result.fold(
                onSuccess = { view ->
                    if (id == null && s.selectAfterSave) port.select(view.profile.id)
                    _state.update { it.copy(saving = false, finished = true) }
                },
                onFailure = { e -> _state.update { saveFailed(it, e) } },
            )
        }
    }

    private fun saveFailed(s: ChildFormUi, e: Throwable): ChildFormUi {
        val api = e as? AppError.Api
        return when (api?.code) {
            // The server is the authority on the subscriber-only limit (ADR 0018 amended).
            ChildErrorCodes.LIMIT_REACHED -> s.copy(saving = false, needsPremium = true)
            ChildErrorCodes.AGE_OUT_OF_RANGE -> s.copy(saving = false, errors = mapOf(CHILD_FIELD_BIRTH_YEAR to e.userMessage))
            "VALIDATION_ERROR" -> {
                val fields = api?.fieldMessages.orEmpty()
                s.copy(saving = false, errors = fields, message = if (fields.isEmpty()) e.userMessage else null)
            }
            else -> {
                // Demo store errors carry field errors too (local validation mirror).
                val fields: Map<String, UiText> = if (port.demoEnabled) api?.fieldMessages.orEmpty() else emptyMap()
                s.copy(saving = false, errors = fields, message = if (fields.isEmpty()) e.userMessage else null)
            }
        }
    }

    /** Deletes the profile (demo: with its local progress; server: with its linked sessions). */
    fun delete() {
        val s = _state.value
        if (id == null || !available || s.saving || s.deleting) return
        _state.update { it.copy(deleting = true, message = null) }
        viewModelScope.launch {
            port.delete(id).fold(
                onSuccess = {
                    if (port.demoEnabled && port.selectedId() == null) port.list().firstOrNull()?.let { port.select(it.profile.id) }
                    _state.update { it.copy(deleting = false, finished = true) }
                },
                onFailure = { e -> _state.update { it.copy(deleting = false, message = e.userMessage) } },
            )
        }
    }
}
