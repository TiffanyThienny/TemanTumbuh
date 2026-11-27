package id.temantumbuh.app.ui.auth

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver

/**
 * Presentation-only validation timing for forms (no business rules here; rules stay in
 * [AuthValidation] and the ViewModels).
 *
 * - No error is shown before the user interacted with a field.
 * - A field becomes "touched" when it loses focus; from then on its error follows the current value
 *   (re-validated on every change).
 * - A submit attempt marks every field as shown.
 * - Server errors are shown on their field only while the value is still the one that was sent;
 *   editing the field hides the stale server message.
 */
data class FormFeedback(
    val touched: Set<String> = emptySet(),
    val submitted: Boolean = false,
    private val server: Map<String, ServerError> = emptyMap(),
) {
    data class ServerError(val message: String, val value: String)

    fun blurred(field: String): FormFeedback = if (field in touched) this else copy(touched = touched + field)

    fun submitAttempted(): FormFeedback = copy(submitted = true)

    /** Records field errors returned for a submit, with the values that were sent. */
    fun withServerErrors(errors: Map<String, String>, values: Map<String, String>): FormFeedback =
        copy(submitted = true, server = errors.mapValues { (field, msg) -> ServerError(msg, values[field].orEmpty()) })

    fun isShown(field: String): Boolean = submitted || field in touched

    /**
     * Error to display for [field] whose current value is [value]; [localError] is the client
     * validation result for that value (null when valid).
     */
    fun errorFor(field: String, value: String, localError: String?): String? {
        if (!isShown(field)) return null
        if (localError != null) return localError
        val s = server[field] ?: return null
        return if (s.value == value) s.message else null
    }

    /** First field (in [order]) that currently shows an error, for moving focus after submit. */
    fun firstInvalid(order: List<String>, errorOf: (String) -> String?): String? = order.firstOrNull { errorOf(it) != null }

    companion object {
        /**
         * Saver for rememberSaveable (survives rotation / process death). Stored as a flat list of
         * strings: [submitted, touchedCount, touched..., (field, message, value)...].
         */
        val Saver: Saver<FormFeedback, Any> = listSaver(
            save = { fb ->
                buildList {
                    add(fb.submitted.toString())
                    add(fb.touched.size.toString())
                    addAll(fb.touched)
                    fb.server.forEach { (field, e) -> add(field); add(e.message); add(e.value) }
                }
            },
            restore = { list -> restore(list) },
        )

        internal fun restore(list: List<String>): FormFeedback {
            val submitted = list.getOrNull(0) == "true"
            val n = list.getOrNull(1)?.toIntOrNull() ?: 0
            val touched = list.drop(2).take(n).toSet()
            val server = list.drop(2 + n).chunked(3).filter { it.size == 3 }.associate { (f, m, v) -> f to ServerError(m, v) }
            return FormFeedback(touched, submitted, server)
        }
    }
}
