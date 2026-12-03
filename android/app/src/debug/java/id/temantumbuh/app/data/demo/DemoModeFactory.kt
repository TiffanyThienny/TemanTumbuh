package id.temantumbuh.app.data.demo

import android.content.Context
import androidx.room.Room
import id.temantumbuh.app.BuildConfig
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Debug build: demo mode is enabled (ADR 0017). Same fully qualified name as the release no-op in
 * `src/release/java`, so main code calls `createDemoMode(context)` without referencing debug classes.
 */
fun createDemoMode(context: Context): DemoMode =
    // `temantumbuh.demoMode=false` (local.properties or -P) switches demo mode off in debug, so the real
    // write flows can still be tested against a backend.
    if (BuildConfig.DEMO_MODE) DebugDemoMode(context.applicationContext) else DemoMode.Disabled

private class DebugDemoMode(context: Context) : DemoMode {
    override val enabled: Boolean = true

    override val store: DemoStore by lazy {
        // Separate database; AppDatabase (temantumbuh.db) is untouched.
        val db = Room.databaseBuilder(context, DemoDatabase::class.java, DemoDatabase.NAME)
            .fallbackToDestructiveMigration()
            .build()
        RoomDemoStore(db)
    }

    override val writeGuard: Interceptor =
        DemoWriteGuardInterceptor((BuildConfig.API_BASE_URL.trimEnd('/') + "/api/v1/").toHttpUrl())
}

/**
 * Refuses every non-GET request except `POST` to exactly `<apiRoot>auth/login|refresh|logout` with a local
 * 403 `DEMO_READ_ONLY` error envelope. A refused request never reaches the network (no `chain.proceed`).
 */
class DemoWriteGuardInterceptor(private val apiRoot: HttpUrl) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        return if (DemoWriteGuardPolicy.isAllowed(request.method, request.url, apiRoot)) {
            chain.proceed(request)
        } else {
            DemoWriteGuardPolicy.refusal(request)
        }
    }
}
