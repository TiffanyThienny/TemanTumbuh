package id.temantumbuh.app.ui.auth

import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.data.repository.AuthRepository
import id.temantumbuh.app.data.repository.RegisterResult
import id.temantumbuh.app.domain.model.User
import id.temantumbuh.app.inEn
import id.temantumbuh.app.inId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** TT-034: verify-email screen logic (code entry, 422 attempts, 410 expiry, resend with a 60 s countdown). */
@OptIn(ExperimentalCoroutinesApi::class)
class VerifyEmailViewModelTest {

    private class FakeAuth : AuthRepository {
        var verifyResult: Result<User> = Result.failure(IllegalStateException())
        var resendResult: Result<Int?> = Result.success(null)
        val verifyCalls = mutableListOf<Pair<String, String>>()
        var resendCalls = 0
        override val currentUser: StateFlow<User?> = MutableStateFlow(null)
        override suspend fun login(email: String, password: String): Result<User> = Result.failure(IllegalStateException())
        override suspend fun registerParent(name: String, email: String, password: String, phone: String?): Result<RegisterResult> =
            Result.failure(IllegalStateException())
        var pendingPassword = true
        val sentPasswords = mutableListOf<String?>()
        override suspend fun verifyEmail(email: String, code: String, password: String?): Result<User> {
            verifyCalls += email to code; sentPasswords += password; return verifyResult
        }
        override fun hasPendingPassword(email: String) = pendingPassword
        override suspend fun resendVerification(email: String): Result<Int?> { resendCalls++; return resendResult }
        override suspend fun refreshMe(): Result<User> = Result.failure(IllegalStateException())
        override suspend fun logout() = Unit
        override fun setUser(u: User?) = Unit
    }

    private val scheduler = TestCoroutineScheduler()
    private val parent = User(id = "u1", name = "Ibu", email = "ibu@example.com", role = "PARENT")

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher(scheduler))
    @After fun tearDown() = Dispatchers.resetMain()

    private fun tick(seconds: Int) { scheduler.advanceTimeBy(seconds * 1_000L); scheduler.runCurrent() }

    @Test
    fun `a complete code is submitted and success marks the screen verified`() {
        val auth = FakeAuth().apply { verifyResult = Result.success(parent) }
        val vm = VerifyEmailViewModel(auth, " ibu@example.com ", autoResend = false)
        vm.onCode("12 34-5")
        assertEquals("12345", vm.state.value.code)
        assertTrue(auth.verifyCalls.isEmpty())
        vm.onCode("1234567") // pasted, longer than 6: cut to 6 and submitted once
        assertEquals(listOf("ibu@example.com" to "123456"), auth.verifyCalls)
        assertTrue(vm.state.value.verified)
        assertNull(vm.state.value.error)
    }

    @Test
    fun `an incomplete code is not sent`() {
        val auth = FakeAuth()
        val vm = VerifyEmailViewModel(auth, "ibu@example.com", autoResend = false)
        vm.onCode("123")
        vm.submit()
        assertTrue(auth.verifyCalls.isEmpty())
        assertEquals("Masukkan 6 digit kode", vm.state.value.error?.inId)
    }

    @Test
    fun `422 INVALID_CODE shows the attempts left and clears the code`() {
        val auth = FakeAuth().apply {
            verifyResult = Result.failure(AppError.Api(422, "INVALID_CODE", "x", fieldErrors = mapOf("attempts_left" to "3")))
        }
        val vm = VerifyEmailViewModel(auth, "ibu@example.com", autoResend = false)
        vm.onCode("111111")
        val s = vm.state.value
        assertFalse(s.verified)
        assertEquals(3, s.attemptsLeft)
        assertEquals("", s.code)
        assertEquals("Kode salah. Sisa 3 percobaan.", s.error?.inId)
        assertEquals("Wrong code. 1 attempt left.", vm.let {
            auth.verifyResult = Result.failure(AppError.Api(422, "INVALID_CODE", "x", fieldErrors = mapOf("attempts_left" to "1")))
            it.onCode("222222"); it.state.value.error?.inEn
        })
    }

    @Test
    fun `422 INVALID_CODE without details uses the generic message`() {
        val auth = FakeAuth().apply { verifyResult = Result.failure(AppError.Api(422, "INVALID_CODE", "x")) }
        val vm = VerifyEmailViewModel(auth, "ibu@example.com", autoResend = false)
        vm.onCode("111111")
        assertNull(vm.state.value.attemptsLeft)
        assertEquals("Kode salah. Periksa lagi email Anda.", vm.state.value.error?.inId)
    }

    @Test
    fun `410 CODE_EXPIRED asks for a resend and blocks auto-submit until then`() {
        val auth = FakeAuth().apply { verifyResult = Result.failure(AppError.Api(410, "CODE_EXPIRED", "x")) }
        val vm = VerifyEmailViewModel(auth, "ibu@example.com", autoResend = false)
        vm.onCode("111111")
        assertTrue(vm.state.value.expired)
        assertTrue(vm.state.value.error!!.inId.startsWith("Kode sudah kedaluwarsa"))
        vm.onCode("222222")
        assertEquals(1, auth.verifyCalls.size)

        tick(60)
        vm.resend()
        assertEquals(1, auth.resendCalls)
        assertFalse(vm.state.value.expired)
        assertEquals("", vm.state.value.code)
    }

    @Test
    fun `after registration the resend countdown starts at 60 seconds`() {
        val auth = FakeAuth()
        val vm = VerifyEmailViewModel(auth, "ibu@example.com", autoResend = false)
        assertEquals(0, auth.resendCalls)
        assertEquals(60, vm.state.value.resendSeconds)
        assertFalse(vm.state.value.canResend)
        vm.resend()
        assertEquals(0, auth.resendCalls)

        tick(15)
        assertEquals(45, vm.state.value.resendSeconds)
        assertEquals("Kirim ulang kode (0:45)", resendLabel(vm.state.value.resendSeconds).inId)
        tick(45)
        assertEquals(0, vm.state.value.resendSeconds)
        assertTrue(vm.state.value.canResend)
        assertEquals("Kirim ulang kode", resendLabel(0).inId)

        vm.resend()
        assertEquals(1, auth.resendCalls)
        assertEquals(60, vm.state.value.resendSeconds)
        assertTrue(vm.state.value.info!!.inId.startsWith("Jika email ini belum diverifikasi"))
    }

    @Test
    fun `from login a new code is requested once when the screen opens`() {
        val auth = FakeAuth()
        val vm = VerifyEmailViewModel(auth, "ibu@example.com", autoResend = true)
        assertEquals(1, auth.resendCalls)
        assertEquals(60, vm.state.value.resendSeconds)
        tick(30)
        vm.resend()
        assertEquals(1, auth.resendCalls)
    }

    @Test
    fun `a failed resend shows the error and allows a retry`() {
        val auth = FakeAuth().apply { resendResult = Result.failure(AppError.Offline()) }
        val vm = VerifyEmailViewModel(auth, "ibu@example.com", autoResend = true)
        assertEquals("Tidak ada koneksi internet", vm.state.value.error?.inId)
        assertEquals(0, vm.state.value.resendSeconds)
        assertTrue(vm.state.value.canResend)
    }

    @Test
    fun `email_sent false allows a resend at once`() {
        val auth = FakeAuth()
        val vm = VerifyEmailViewModel(auth, "ibu@example.com", autoResend = false, emailSent = false)
        assertEquals(0, vm.state.value.resendSeconds)
        assertTrue(vm.state.value.canResend)
        assertTrue(vm.state.value.error!!.inId.startsWith("Kode belum terkirim"))
        vm.resend()
        assertEquals(1, auth.resendCalls)
        assertNull(vm.state.value.error)
    }

    @Test
    fun `the server resend_after_seconds sets the countdown`() {
        val auth = FakeAuth().apply { resendResult = Result.success(42) }
        val vm = VerifyEmailViewModel(auth, "ibu@example.com", autoResend = true)
        assertEquals(42, vm.state.value.resendSeconds)
    }

    @Test
    fun `resend without SMTP on the server says so`() {
        val auth = FakeAuth().apply { resendResult = Result.failure(AppError.Api(503, "EMAIL_NOT_CONFIGURED", "x")) }
        val vm = VerifyEmailViewModel(auth, "ibu@example.com", autoResend = true)
        assertTrue(vm.state.value.error!!.inId.startsWith("Pengiriman email verifikasi belum tersedia"))
    }

    @Test
    fun `422 VALIDATION_ERROR on the code and 403 suspended are shown`() {
        val auth = FakeAuth().apply {
            verifyResult = Result.failure(AppError.Api(422, "VALIDATION_ERROR", "x", fieldErrors = mapOf("code" to "Kode harus 6 digit")))
        }
        val vm = VerifyEmailViewModel(auth, "ibu@example.com", autoResend = false)
        vm.onCode("123456")
        assertEquals("Kode harus 6 digit", vm.state.value.error?.inId)
        auth.verifyResult = Result.failure(AppError.Api(403, "ACCOUNT_SUSPENDED", "x"))
        vm.onCode("654321")
        assertEquals("Akun dinonaktifkan. Hubungi bantuan.", vm.state.value.error?.inId)
    }

    @Test
    fun `the password in memory is used and never asked again`() {
        val auth = FakeAuth().apply { verifyResult = Result.success(parent) }
        val vm = VerifyEmailViewModel(auth, "ibu@example.com", autoResend = false)
        assertFalse(vm.state.value.needsPassword)
        vm.onCode("123456")
        assertEquals(listOf<String?>(null), auth.sentPasswords)
        assertTrue(vm.state.value.verified)
    }

    @Test
    fun `without a password in memory the screen asks for it before sending`() {
        val auth = FakeAuth().apply { pendingPassword = false; verifyResult = Result.success(parent) }
        val vm = VerifyEmailViewModel(auth, "ibu@example.com", autoResend = false)
        assertTrue(vm.state.value.needsPassword)
        vm.onCode("123456")
        assertTrue(auth.verifyCalls.isEmpty())
        assertFalse(vm.state.value.canSubmit)
        vm.submit()
        assertTrue(vm.state.value.error!!.inId.startsWith("Masukkan kata sandi akun"))
        vm.onPassword("Rahasia#2026")
        assertTrue(vm.state.value.canSubmit)
        vm.submit()
        assertEquals(listOf<String?>("Rahasia#2026"), auth.sentPasswords)
        assertTrue(vm.state.value.verified)
    }

    @Test
    fun `a wrong code or password without attempts gives one neutral message`() {
        val auth = FakeAuth().apply { pendingPassword = false; verifyResult = Result.failure(AppError.Api(422, "INVALID_CODE", "x")) }
        val vm = VerifyEmailViewModel(auth, "ibu@example.com", autoResend = false)
        vm.onPassword("salah")
        vm.onCode("123456")
        assertEquals("Kode atau kata sandi salah. Periksa lagi.", vm.state.value.error?.inId)
    }

    @Test
    fun `countdown text`() {
        assertEquals("1:00", countdownText(60))
        assertEquals("0:05", countdownText(5))
        assertEquals("0:00", countdownText(-3))
    }
}
