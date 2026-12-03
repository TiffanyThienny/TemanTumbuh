package id.temantumbuh.app.data.api

import id.temantumbuh.app.R
import id.temantumbuh.app.domain.model.ApiErrorBody
import id.temantumbuh.app.ui.common.UiText
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

val AppJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    coerceInputValues = true
    encodeDefaults = true
}

/**
 * Failure shape used by all repositories and ViewModels. [message] is the server (or developer) text;
 * the UI shows `Throwable.userMessage` (ui/common), which prefers the localized [Api.messageRes].
 */
sealed class AppError(message: String) : Exception(message) {
    /** No network / server unreachable. */
    class Offline(cause: Throwable? = null) : AppError("Tidak ada koneksi internet") {
        init { cause?.let { initCause(it) } }
    }

    /** Server responded with the contract error body `{"error":{code,message,details}}`. */
    class Api(
        val httpStatus: Int,
        val code: String,
        message: String,
        val fieldErrors: Map<String, String> = emptyMap(),
        /** Localized app text (TT-030 A2); null = show the server [message] as is (single language). */
        val text: UiText? = null,
        /** Localized field errors produced by the app (demo layer); they win over [fieldErrors]. */
        val fieldTexts: Map<String, UiText> = emptyMap(),
    ) : AppError(message) {
        /** Field errors to show: server texts as is, app texts localized. */
        val fieldMessages: Map<String, UiText> get() = fieldErrors.mapValues { (_, m) -> UiText.raw(m) } + fieldTexts
    }

    class Unknown(cause: Throwable) : AppError(cause.message ?: "Terjadi kesalahan") {
        init { initCause(cause) }
    }
}

fun parseApiError(httpStatus: Int, rawBody: String?): AppError.Api {
    val detail = runCatching { rawBody?.let { AppJson.decodeFromString(ApiErrorBody.serializer(), it).error } }.getOrNull()
    // VALIDATION_ERROR details are {"field":"message"}; ignore any other shape.
    val fields = (detail?.details as? JsonObject)
        ?.mapValues { (_, v) -> runCatching { v.jsonPrimitive.content }.getOrDefault(v.toString()) }
        ?: emptyMap()
    val serverMessage = detail?.message?.takeIf { it.isNotBlank() }
    val message = serverMessage ?: defaultMessageFor(httpStatus)
    return AppError.Api(
        httpStatus, detail?.code ?: "HTTP_$httpStatus", message, fields,
        text = if (serverMessage == null) defaultMessageText(httpStatus) else null,
    )
}

private fun defaultMessageFor(status: Int) = when (status) {
    401 -> "Sesi berakhir. Silakan masuk kembali."
    403 -> "Akses ditolak."
    404 -> "Data tidak ditemukan."
    429 -> "Terlalu banyak percobaan. Coba lagi nanti."
    in 500..599 -> "Server sedang bermasalah. Coba lagi nanti."
    else -> "Terjadi kesalahan ($status)."
}

/** Localized counterpart of [defaultMessageFor]. */
fun defaultMessageText(status: Int): UiText = when (status) {
    401 -> UiText.res(R.string.error_http_401)
    403 -> UiText.res(R.string.error_http_403)
    404 -> UiText.res(R.string.error_http_404)
    429 -> UiText.res(R.string.error_too_many_attempts)
    in 500..599 -> UiText.res(R.string.error_http_5xx)
    else -> UiText.res(R.string.error_http_other, status)
}

fun Throwable.toAppError(): AppError = when (this) {
    is AppError -> this
    is HttpException -> parseApiError(code(), response()?.errorBody()?.string())
    is IOException -> AppError.Offline(this)
    else -> AppError.Unknown(this)
}

/** Runs [block] and converts any failure into [AppError]. Cancellation is rethrown. */
suspend fun <T> apiCall(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    Result.failure(e.toAppError())
}

/** For endpoints that return 204 / no body. */
fun Response<Unit>.requireSuccess() {
    if (!isSuccessful) throw parseApiError(code(), errorBody()?.string())
}
