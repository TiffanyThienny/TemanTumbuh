package id.temantumbuh.app.ui.learning

import id.temantumbuh.app.AppContainer
import id.temantumbuh.app.data.demo.ChildProfileView
import id.temantumbuh.app.data.demo.DemoServices
import id.temantumbuh.app.data.demo.ProgressStatus
import id.temantumbuh.app.domain.learning.LocalLearningProgress

import id.temantumbuh.app.R
import id.temantumbuh.app.ui.common.UiText

/** [LocalLearningProgress] over the demo store, for the selected child profile (ADR 0017). */
class DemoLearningProgress(private val demo: DemoServices) : LocalLearningProgress {
    override suspend fun statuses(categoryCode: String): Map<String, ProgressStatus> =
        demo.learning.progress(demo.children.selectedId())
            .filter { it.categoryCode == categoryCode }
            .associate { it.contentKey to it.status }

    override suspend fun mark(categoryCode: String, contentKey: String, status: ProgressStatus): Result<Unit> =
        demo.learning.markProgress(demo.children.selectedId(), categoryCode, contentKey, status).map { }
}

/** Local progress in demo mode; null otherwise (then the server session flow is used unchanged). */
fun AppContainer.localLearningProgress(): LocalLearningProgress? = if (demo.enabled) DemoLearningProgress(demo) else null

/**
 * The selected child profile: the local one in demo mode, the server one otherwise (TT-030: the stored choice,
 * or the first profile). Null when there is none.
 */
suspend fun DemoServices.selectedChild(): ChildProfileView? = if (children.available) children.selected() else null

/** "Nara · ±5 tahun" (the age is only an estimate, ADR 0007). */
fun childChipText(child: ChildProfileView): UiText = UiText.plural(R.plurals.child_chip, child.estimatedAge, child.profile.nickname, child.estimatedAge)
