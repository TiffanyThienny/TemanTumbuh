package id.temantumbuh.app.ui.common

import android.content.Context
import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/**
 * User-visible text produced outside composables (ViewModels, pure formatters) without a Context (TT-030 A2).
 * Resolved in the UI with the active app language: [asString] in composables, [resolve] with a Context.
 * Arguments may themselves be [UiText]; they are resolved first.
 */
sealed interface UiText {
    /** Text that is shown as is: API data (single language), user input, numbers. */
    data class Raw(val value: String) : UiText

    data class Res(@StringRes val id: Int, val args: List<Any> = emptyList()) : UiText

    data class Plural(@PluralsRes val id: Int, val count: Int, val args: List<Any> = emptyList()) : UiText

    companion object {
        fun res(@StringRes id: Int, vararg args: Any): UiText = Res(id, args.toList())
        fun plural(@PluralsRes id: Int, count: Int, vararg args: Any): UiText = Plural(id, count, args.toList())
        fun raw(value: String): UiText = Raw(value)
    }
}

fun UiText.resolve(resources: Resources): String = when (this) {
    is UiText.Raw -> value
    is UiText.Res -> if (args.isEmpty()) resources.getString(id) else resources.getString(id, *args.map { it.resolveArg(resources) }.toTypedArray())
    is UiText.Plural -> resources.getQuantityString(id, count, *(if (args.isEmpty()) arrayOf<Any>(count) else args.map { it.resolveArg(resources) }.toTypedArray()))
}

fun UiText.resolve(context: Context): String = resolve(context.resources)

private fun Any.resolveArg(resources: Resources): Any = if (this is UiText) resolve(resources) else this

@Composable
fun UiText.asString(): String {
    // LocalContext is the Activity, whose resources carry the app language (AppLanguage).
    return resolve(LocalContext.current.resources)
}
