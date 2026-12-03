package id.temantumbuh.app.data.repository

import id.temantumbuh.app.data.api.ChildApi
import id.temantumbuh.app.data.api.apiCall
import id.temantumbuh.app.data.api.requireSuccess
import id.temantumbuh.app.data.demo.ChildProfile
import id.temantumbuh.app.data.demo.ChildProfileRemote
import id.temantumbuh.app.data.demo.ChildProfileView
import id.temantumbuh.app.data.demo.ChildSelectionStore
import id.temantumbuh.app.data.prefs.PreferencesRepository
import id.temantumbuh.app.domain.model.ChildProfileDto
import id.temantumbuh.app.domain.model.ChildProfileRequest
import id.temantumbuh.app.domain.parseInstant
import kotlinx.coroutines.flow.first

/**
 * Child learning profiles on the server (TT-030, ADR 0007, ADR 0018). The age estimate, the 8+ notice and
 * `locked` come from the server response; the app never computes `locked`.
 */
class ChildProfileRepository(private val api: ChildApi) : ChildProfileRemote {
    override suspend fun list() = apiCall { api.list().data.map { it.toView() } }

    override suspend fun create(nickname: String, birthYear: Int, learningNeeds: List<String>) =
        apiCall { api.create(ChildProfileRequest(nickname.trim(), birthYear, learningNeeds)).data.toView() }

    override suspend fun update(id: String, nickname: String, birthYear: Int, learningNeeds: List<String>) =
        apiCall { api.update(id, ChildProfileRequest(nickname.trim(), birthYear, learningNeeds)).data.toView() }

    override suspend fun delete(id: String) = apiCall { api.delete(id).requireSuccess() }
}

/** Server profile -> the view the UI already uses for local profiles (pure). */
fun ChildProfileDto.toView(): ChildProfileView = ChildProfileView(
    profile = ChildProfile(
        id = id,
        nickname = nickname,
        birthYear = birthYear,
        learningNeeds = learningNeeds,
        createdAtMillis = parseInstant(createdAt)?.toEpochMilli() ?: 0L,
    ),
    estimatedAge = estimatedAge,
    ageNotice = ageNotice,
    locked = locked,
)

/** Selected child in DataStore. Validated against the server list on every read (another account never matches). */
class PreferencesChildSelection(private val prefs: PreferencesRepository) : ChildSelectionStore {
    override suspend fun get(): String? = prefs.selectedChildId.first()
    override suspend fun set(id: String?) { prefs.setSelectedChildId(id) }
}
