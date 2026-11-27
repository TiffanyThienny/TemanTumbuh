package id.temantumbuh.app.data.api

import id.temantumbuh.app.domain.model.ApiErrorBody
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

/** Failure shape used by all repositories and ViewModels. */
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
    ) : AppError(message)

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
    val message = detail?.message?.takeIf { it.isNotBlank() } ?: defaultMessageFor(httpStatus)
    return AppError.Api(httpStatus, detail?.code ?: "HTTP_$httpStatus", message, fields)
}

private fun defaultMessageFor(status: Int) = when (status) {
    401 -> "Sesi berakhir. Silakan masuk kembali."
    403 -> "Akses ditolak."
    404 -> "Data tidak ditemukan."
    429 -> "Terlalu banyak percobaan. Coba lagi nanti."
    in 500..599 -> "Server sedang bermasalah. Coba lagi nanti."
    else -> "Terjadi kesalahan ($status)."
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

val Throwable.userMessage: String
    get() = (this as? AppError)?.message ?: toAppError().message ?: "Terjadi kesalahan"
