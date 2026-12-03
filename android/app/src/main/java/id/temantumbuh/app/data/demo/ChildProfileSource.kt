package id.temantumbuh.app.data.demo

/*
 * Server side of the child learning profiles (TT-030, ADR 0018). With demo mode off, [ChildProfiles] uses these
 * instead of the local demo store. The limit (TT-033, ADR 0018 amended: adding any profile needs an active
 * subscription) is decided by the backend only. Profiles are never locked; a `locked` field is ignored.
 */

/** `GET/POST /me/children`, `PATCH/DELETE /me/children/{id}` (implemented by `ChildProfileRepository`). */
interface ChildProfileRemote {
    /** Oldest first, as the server returns them. */
    suspend fun list(): Result<List<ChildProfileView>>
    suspend fun create(nickname: String, birthYear: Int, learningNeeds: List<String>): Result<ChildProfileView>
    suspend fun update(id: String, nickname: String, birthYear: Int, learningNeeds: List<String>): Result<ChildProfileView>
    suspend fun delete(id: String): Result<Unit>
}

/** The profile chosen for learning (DataStore preference; never sent to a server as a setting). */
interface ChildSelectionStore {
    suspend fun get(): String?
    suspend fun set(id: String?)
}

/** Error codes of the child-profile contract (ADR 0018). */
object ChildErrorCodes {
    const val LIMIT_REACHED = "CHILD_LIMIT_REACHED"
    const val AGE_OUT_OF_RANGE = "CHILD_AGE_OUT_OF_RANGE"
    const val NOT_FOUND = "CHILD_NOT_FOUND"
}

/**
 * Profile used for a new learning session (pure): the selected one when it exists, otherwise the first profile
 * (oldest first); null when there is none. TT-033: profiles are never locked, so `locked` is not consulted.
 */
fun pickSessionChild(children: List<ChildProfileView>, selectedId: String?): String? =
    children.firstOrNull { it.profile.id == selectedId }?.profile?.id
        ?: children.firstOrNull()?.profile?.id
