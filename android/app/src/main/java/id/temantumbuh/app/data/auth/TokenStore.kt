package id.temantumbuh.app.data.auth

import id.temantumbuh.app.domain.model.Tokens
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Holds the current access/refresh tokens. [tokens] is an in-memory mirror so OkHttp can read it
 * without suspending; [save]/[clear] also persist.
 */
interface TokenStore {
    val tokens: StateFlow<Tokens?>
    fun current(): Tokens? = tokens.value
    suspend fun load()
    suspend fun save(tokens: Tokens)
    suspend fun clear()
}

/** Non-persistent store, used by tests. */
class InMemoryTokenStore(initial: Tokens? = null) : TokenStore {
    private val state = MutableStateFlow(initial)
    override val tokens: StateFlow<Tokens?> = state
    override suspend fun load() = Unit
    override suspend fun save(tokens: Tokens) { state.value = tokens }
    override suspend fun clear() { state.value = null }
}
