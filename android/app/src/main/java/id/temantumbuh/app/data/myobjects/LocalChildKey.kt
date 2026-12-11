package id.temantumbuh.app.data.myobjects

/** File-name-safe key for per-child local data (child ids are server UUIDs or `local-<uuid>` in demo mode). */
object LocalChildKey {
    fun of(childId: String): String {
        val safe = childId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(80)
        return safe.ifEmpty { "child" }
    }
}
