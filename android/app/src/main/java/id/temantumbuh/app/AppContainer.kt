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
import id.temantumbuh.app.data.demo.DemoAccountScope
import id.temantumbuh.app.data.demo.DemoMode
import id.temantumbuh.app.data.demo.DemoServices
import id.temantumbuh.app.data.demo.RepositoryServerReads
import id.temantumbuh.app.data.demo.createDemoMode
import id.temantumbuh.app.data.local.AppDatabase
import id.temantumbuh.app.data.prefs.AppLanguage
import id.temantumbuh.app.data.prefs.PreferencesRepository
import id.temantumbuh.app.data.prefs.ServerAddress
import id.temantumbuh.app.data.push.DeviceRegistrar
import id.temantumbuh.app.data.push.FirebasePushTokenProvider
import id.temantumbuh.app.data.repository.*
import id.temantumbuh.app.domain.simulation.GestureRecognizer
import id.temantumbuh.app.domain.simulation.LocalSimulatedObjectRecognizer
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
    /** Application context, for per-child local data (Benda Kesayanganku, Menggambar Ajaib). */
    val appContext: Context = context.applicationContext

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** API root including the version prefix, e.g. http://10.0.2.2:8080/api/v1/ */
    val apiRoot: String = (ServerAddress.read(context) ?: BuildConfig.API_BASE_URL).trimEnd('/') + "/api/v1/"

    val tokenStore: TokenStore = KeystoreTokenStore(context.tokenDataStore)
    val preferences = PreferencesRepository(context.prefsDataStore)
    /** One app language for UI, learning content and TTS (TT-030 A2); initialised by [TemanTumbuhApp]. */
    val appLanguage = AppLanguage(context.applicationContext, preferences, appScope)

    private val _sessionExpired = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** Emits when the refresh token is rejected; the UI navigates to Login. */
    val sessionExpired: SharedFlow<Unit> = _sessionExpired

    /** Debug build: enabled (ADR 0017). Release build: [DemoMode.Disabled] (no simulation code path). */
    val demoMode: DemoMode = createDemoMode(context)

    private val baseClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .apply {
            // Demo write guard first, so a refused request is never logged as sent nor reaches the network.
            // authedClient is built from baseClient and inherits it.
            demoMode.writeGuard?.let { addInterceptor(it) }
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
    /** TT-042: covers and free previews, fetched without credentials. */
    val publicMedia = id.temantumbuh.app.data.repository.PublicMedia(context.applicationContext, baseClient, apiRoot)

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
    private val childApi: ChildApi = retrofit.create(ChildApi::class.java)

    private val database: AppDatabase = Room.databaseBuilder(context, AppDatabase::class.java, "temantumbuh.db")
        .fallbackToDestructiveMigration()
        .build()

    val deviceRegistrar = DeviceRegistrar(notificationApi, FirebasePushTokenProvider(context), preferences)
    /** Binds local demo data to the signed-in Parent account (ADR 0007, ADR 0017); no-op in release. */
    val demoAccount = DemoAccountScope(demoMode)
    val authRepository: AuthRepository = DefaultAuthRepository(
        authApi, accountApi, tokenStore, deviceRegistrar,
        onSignedIn = { demoAccount.onSignedIn(it.id) },
        // TT-030 A2: the account's language wins over the device after a login; a new account gets the language
        // picked on Register (best-effort `PATCH /me`).
        onLoggedIn = { appLanguage.set(it.language) },
        registerLanguage = { appLanguage.current.value },
    )
    val accountRepository = AccountRepository(accountApi)
    val learningRepository = LearningRepository(learningApi, database.learningDao())
    val catalogRepository = CatalogRepository(catalogApi)
    val commerceRepository = CommerceRepository(commerceApi)
    val consultationRepository = ConsultationRepository(consultationApi)
    /** In-app consultation chat (TT-031, ADR 0019). Holds no state: session ids are never persisted. */
    val consultationSessionRepository = ConsultationSessionRepository(retrofit.create(ConsultationSessionApi::class.java))
    /** Session ids this app ended (process memory only, never persisted; TT-031 review L2). */
    val endedConsultationSessions = id.temantumbuh.app.ui.consultation.EndedSessionMemory()
    val notificationRepository = NotificationRepository(notificationApi)
    /** Server child profiles (TT-030, ADR 0018); used only when demo mode is off. */
    val childProfileRepository = ChildProfileRepository(childApi)

    /** Hybrid demo layer: server reads + local simulated state. Passes server data through when disabled. */
    val demo = DemoServices(
        demo = demoMode,
        server = RepositoryServerReads(commerceRepository, consultationRepository, learningRepository),
        // Demo mode off: child profiles come from `/me/children`. In demo mode the local store is used instead
        // (the write guard refuses `/me/children` writes, ADR 0017).
        childRemote = childProfileRepository,
        childSelection = PreferencesChildSelection(preferences),
    )

    /** What the plans and the AI trial open (TT-040, ADR 0024). */
    val planAccess by lazy { id.temantumbuh.app.ui.access.PlanAccessRepository(this) }

    val gestureRecognizer: GestureRecognizer = SimulatedGestureRecognizer(simulationApi)
    /**
     * Demo mode (debug only): the Object Detection simulation runs on the device (no `POST simulation/object`,
     * which the write guard refuses). Still simulated; no model, no frame analysis (ADR 0008, ADR 0017).
     */
    val objectRecognizer: ObjectRecognizer =
        if (demo.enabled) LocalSimulatedObjectRecognizer() else SimulatedObjectRecognizer(simulationApi)
}
