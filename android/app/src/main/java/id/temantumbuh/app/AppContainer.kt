package id.temantumbuh.app

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import id.temantumbuh.app.data.api.*
import id.temantumbuh.app.data.auth.AuthInterceptor
import id.temantumbuh.app.data.auth.HttpTokenRefresher
import id.temantumbuh.app.data.auth.KeystoreTokenStore
import id.temantumbuh.app.data.auth.TokenAuthenticator
import id.temantumbuh.app.data.auth.TokenStore
import id.temantumbuh.app.data.local.AppDatabase
import id.temantumbuh.app.data.prefs.PreferencesRepository
import id.temantumbuh.app.data.push.DeviceRegistrar
import id.temantumbuh.app.data.push.FirebasePushTokenProvider
import id.temantumbuh.app.data.repository.*
import id.temantumbuh.app.domain.simulation.GestureRecognizer
import id.temantumbuh.app.domain.simulation.ObjectRecognizer
import id.temantumbuh.app.domain.simulation.SimulatedGestureRecognizer
import id.temantumbuh.app.domain.simulation.SimulatedObjectRecognizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

private val Context.tokenDataStore by preferencesDataStore(name = "secure_tokens")
private val Context.prefsDataStore by preferencesDataStore(name = "preferences")

/** Manual dependency container (no DI framework). One instance per process, owned by [TemanTumbuhApp]. */
class AppContainer(context: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** API root including the version prefix, e.g. http://10.0.2.2:8080/api/v1/ */
    val apiRoot: String = BuildConfig.API_BASE_URL.trimEnd('/') + "/api/v1/"

    val tokenStore: TokenStore = KeystoreTokenStore(context.tokenDataStore)
    val preferences = PreferencesRepository(context.prefsDataStore)

    private val _sessionExpired = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** Emits when the refresh token is rejected; the UI navigates to Login. */
    val sessionExpired: SharedFlow<Unit> = _sessionExpired

    private val baseClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .apply {
            if (BuildConfig.DEBUG) {
                // BASIC logs method/URL/status only. Never log headers or bodies (tokens, passwords).
                addInterceptor(HttpLoggingInterceptor().setLevel(HttpLoggingInterceptor.Level.BASIC))
            }
        }
        .build()

    private val authedClient: OkHttpClient = baseClient.newBuilder()
        .addInterceptor(AuthInterceptor(tokenStore))
        .authenticator(
            TokenAuthenticator(
                tokenStore = tokenStore,
                refresher = HttpTokenRefresher(baseClient, apiRoot),
                onSessionExpired = { _sessionExpired.tryEmit(Unit) },
            ),
        )
        .build()

    val materialDownloader = MaterialDownloader(context.applicationContext, authedClient, apiRoot)

    private val retrofit: Retrofit = Retrofit.Builder()
        .baseUrl(apiRoot)
        .client(authedClient)
        .addConverterFactory(AppJson.asConverterFactory("application/json".toMediaType()))
        .build()

    private val authApi: AuthApi = retrofit.create(AuthApi::class.java)
    private val accountApi: AccountApi = retrofit.create(AccountApi::class.java)
    private val learningApi: LearningApi = retrofit.create(LearningApi::class.java)
    val simulationApi: SimulationApi = retrofit.create(SimulationApi::class.java)
    private val catalogApi: CatalogApi = retrofit.create(CatalogApi::class.java)
    private val commerceApi: CommerceApi = retrofit.create(CommerceApi::class.java)
    private val consultationApi: ConsultationApi = retrofit.create(ConsultationApi::class.java)
    private val notificationApi: NotificationApi = retrofit.create(NotificationApi::class.java)

    private val database: AppDatabase = Room.databaseBuilder(context, AppDatabase::class.java, "temantumbuh.db")
        .fallbackToDestructiveMigration()
        .build()

    val deviceRegistrar = DeviceRegistrar(notificationApi, FirebasePushTokenProvider(context), preferences)
    val authRepository: AuthRepository = DefaultAuthRepository(authApi, accountApi, tokenStore, deviceRegistrar)
    val accountRepository = AccountRepository(accountApi)
    val learningRepository = LearningRepository(learningApi, database.learningDao())
    val catalogRepository = CatalogRepository(catalogApi)
    val commerceRepository = CommerceRepository(commerceApi)
    val consultationRepository = ConsultationRepository(consultationApi)
    val notificationRepository = NotificationRepository(notificationApi)

    val gestureRecognizer: GestureRecognizer = SimulatedGestureRecognizer(simulationApi)
    val objectRecognizer: ObjectRecognizer = SimulatedObjectRecognizer(simulationApi)
}
