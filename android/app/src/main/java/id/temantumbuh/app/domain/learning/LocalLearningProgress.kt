package id.temantumbuh.app.domain.learning

import id.temantumbuh.app.data.demo.ProgressStatus
import id.temantumbuh.app.R

/**
 * Local learning progress used instead of server sessions in debug demo mode (ADR 0017): the write guard
 * refuses `POST learning/sessions` and its events, so the learning screens never send them in demo mode.
 * Progress stays on the device, is labelled "Simulasi" and is linked to the selected child profile.
 */
interface LocalLearningProgress {
    /** Status per content key in [categoryCode] (missing key = not started). */
    suspend fun statuses(categoryCode: String): Map<String, ProgressStatus>

    /** Stores the status; DONE is never downgraded to IN_PROGRESS. */
    suspend fun mark(categoryCode: String, contentKey: String, status: ProgressStatus): Result<Unit>
}

/** Path-row status label in the Belajar list ("Tuntas", "Sedang", or none) (pure, unit-tested). */
/** Label resource of a local status (TT-030 A2: string resources). */
fun progressLabel(status: ProgressStatus?): Int? = when (status) {
    ProgressStatus.DONE -> R.string.progress_done
    ProgressStatus.IN_PROGRESS -> R.string.progress_in_progress
    null -> null
}

/**
 * Key of the item "Lanjutkan" should open: the first one not DONE in content order, else the first item;
 * null for an empty list (pure, unit-tested).
 */
fun nextItemKey(keys: List<String>, statuses: Map<String, ProgressStatus>): String? =
    keys.firstOrNull { statuses[it] != ProgressStatus.DONE } ?: keys.firstOrNull()
