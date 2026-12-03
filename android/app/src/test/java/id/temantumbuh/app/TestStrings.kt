package id.temantumbuh.app

import id.temantumbuh.app.ui.common.UiText
import java.io.File

/**
 * Resolves [UiText] in JVM unit tests from the real string resources (TT-030 A2), so tests can keep asserting the
 * visible text. `lang` "id" reads `res/values`, "en" reads `res/values-en`. Plurals: Indonesian uses "other", English
 * "one" for 1 and "other" otherwise (the app's only two languages).
 */
object TestStrings {
    private val ids: Map<Int, String> by lazy {
        R.string::class.java.fields.associate { it.getInt(null) to it.name } +
            R.plurals::class.java.fields.associate { it.getInt(null) to it.name }
    }
    private val cache = mutableMapOf<String, Map<String, Any>>()

    private fun resources(lang: String): Map<String, Any> = cache.getOrPut(lang) {
        val dir = if (lang == "en") "values-en" else "values"
        val candidates = listOf("src/main/res/$dir/strings.xml", "app/src/main/res/$dir/strings.xml")
        val file = candidates.map(::File).first { it.exists() }
        parse(file.readText())
    }

    private fun parse(xml: String): Map<String, Any> {
        val out = mutableMapOf<String, Any>()
        Regex("""<string name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL).findAll(xml).forEach {
            out[it.groupValues[1]] = unescape(it.groupValues[2])
        }
        Regex("""<plurals name="([^"]+)">(.*?)</plurals>""", RegexOption.DOT_MATCHES_ALL).findAll(xml).forEach { p ->
            out[p.groupValues[1]] = Regex("""<item quantity="([^"]+)">(.*?)</item>""").findAll(p.groupValues[2])
                .associate { it.groupValues[1] to unescape(it.groupValues[2]) }
        }
        return out
    }

    private fun unescape(s: String) = s.replace("\\'", "'").replace("\\\"", "\"").replace("\\n", "\n")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&").let { if (it.startsWith("\\")) it.drop(1) else it }

    fun resolve(t: UiText, lang: String = "id"): String = when (t) {
        is UiText.Raw -> t.value
        is UiText.Res -> {
            val text = resources(lang)[ids.getValue(t.id)] as String
            if (t.args.isEmpty()) text else String.format(text, *t.args.map { arg(it, lang) }.toTypedArray())
        }
        is UiText.Plural -> {
            @Suppress("UNCHECKED_CAST")
            val forms = resources(lang)[ids.getValue(t.id)] as Map<String, String>
            val form = if (lang == "en" && t.count == 1) forms["one"] ?: forms.getValue("other") else forms.getValue("other")
            val args = if (t.args.isEmpty()) arrayOf<Any>(t.count) else t.args.map { arg(it, lang) }.toTypedArray()
            String.format(form, *args)
        }
    }

    private fun arg(a: Any, lang: String): Any = if (a is UiText) resolve(a, lang) else a
}

/** Indonesian text of this [UiText] (default resources). */
val UiText.inId: String get() = TestStrings.resolve(this, "id")

/** English text of this [UiText] (`values-en`). */
val UiText.inEn: String get() = TestStrings.resolve(this, "en")
