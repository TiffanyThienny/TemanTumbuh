package id.temantumbuh.app.ui.auth

import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.inId
import id.temantumbuh.app.data.repository.AuthRepository
import id.temantumbuh.app.data.repository.RegisterResult
import id.temantumbuh.app.domain.model.User
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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

@OptIn(ExperimentalCoroutinesApi::class)
class RegisterViewModelTest {

    private class FakeAuth(var result: Result<RegisterResult>) : AuthRepository {
        var calls = 0
        var sentPhone: String? = null
        override val currentUser: StateFlow<User?> = MutableStateFlow(null)
        override suspend fun login(email: String, password: String): Result<User> = Result.failure(IllegalStateException())
        override suspend fun registerParent(name: String, email: String, password: String, phone: String?): Result<RegisterResult> {
            calls++; sentPhone = phone; return result
        }
        override suspend fun verifyEmail(email: String, code: String, password: String?): Result<User> = Result.failure(IllegalStateException())
        override suspend fun resendVerification(email: String): Result<Int?> = Result.success(null)
        override suspend fun refreshMe(): Result<User> = Result.failure(IllegalStateException())
        override suspend fun logout() = Unit
        override fun setUser(u: User?) = Unit
    }

    private val parent = User(id = "u1", name = "Ibu", email = "ibu@example.com", role = "PARENT")
    private val needsVerify = Result.success<RegisterResult>(RegisterResult.VerificationRequired("ibu@example.com"))

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun RegisterViewModel.fill(phone: String = "") {
        legalOpened()
        update {
            it.copy(name = "Ibu Ani", email = "ibu@example.com", phone = phone, password = "Rahasia#2026", confirm = "Rahasia#2026")
        }
        setAccepted(true)
    }

    @Test
    fun `invalid form is rejected without calling repository`() {
        val auth = FakeAuth(needsVerify)
        val vm = RegisterViewModel(auth).apply { submit() }
        val e = vm.state.value.errors
        assertEquals(setOf("name", "email", "password", "terms"), e.keys)
        // The viewer was never opened: the terms error asks to open it first.
        assertTrue(e.getValue("terms").inId.startsWith("Buka dan baca"))
        assertEquals(0, auth.calls)
    }

    @Test
    fun `the terms checkbox can be ticked only after the viewer was opened`() {
        val vm = RegisterViewModel(FakeAuth(needsVerify))
        vm.setAccepted(true)
        assertFalse(vm.state.value.acceptedTerms)
        // Also not through a generic update.
        vm.update { it.copy(acceptedTerms = true, legalOpened = true) }
        assertFalse(vm.state.value.acceptedTerms)
        assertFalse(vm.state.value.legalOpened)

        vm.legalOpened()
        vm.setAccepted(true)
        assertTrue(vm.state.value.acceptedTerms)
        // Editing other fields keeps the consent and the opened flag.
        vm.update { it.copy(name = "Ibu") }
        assertTrue(vm.state.value.acceptedTerms)
        assertTrue(vm.state.value.legalOpened)
        vm.setAccepted(false)
        assertFalse(vm.state.value.acceptedTerms)
    }

    @Test
    fun `submit is disabled until the password meets the policy`() {
        val vm = RegisterViewModel(FakeAuth(needsVerify))
        vm.update { it.copy(email = "ibu@example.com", password = "rahasia123") }
        assertFalse(vm.state.value.canSubmit)
        vm.update { it.copy(password = "Rahasia#2026") }
        assertTrue(vm.state.value.canSubmit)
        // Contains the email name "ibu" (case-insensitive).
        vm.update { it.copy(password = "IBUsaya#2026") }
        assertFalse(vm.state.value.canSubmit)
        assertFalse(vm.state.value.passwordChecks.noEmailName)
    }

    @Test
    fun `invalid phone is refused and a valid one is sent normalised`() {
        val auth = FakeAuth(needsVerify)
        val vm = RegisterViewModel(auth).apply { fill(phone = "12345"); submit() }
        assertEquals(setOf("phone"), vm.state.value.errors.keys)
        assertEquals(0, auth.calls)

        vm.update { it.copy(phone = "0812-3456-7890") }
        vm.submit()
        assertEquals(1, auth.calls)
        assertEquals("+6281234567890", auth.sentPhone)
    }

    @Test
    fun `registration that needs verification opens the verify screen`() {
        val vm = RegisterViewModel(FakeAuth(needsVerify)).apply { fill(); submit() }
        val s = vm.state.value
        assertEquals("ibu@example.com", s.verifyEmail)
        assertFalse(s.registered)
        assertFalse(s.loading)
        assertTrue(s.verifyEmailSent)
        vm.verifyHandled()
        assertNull(vm.state.value.verifyEmail)
    }

    @Test
    fun `a code that could not be sent is passed to the verify screen`() {
        val vm = RegisterViewModel(FakeAuth(Result.success(RegisterResult.VerificationRequired("ibu@example.com", emailSent = false))))
            .apply { fill(); submit() }
        assertEquals("ibu@example.com", vm.state.value.verifyEmail)
        assertFalse(vm.state.value.verifyEmailSent)
    }

    @Test
    fun `email not configured on the server shows a clear message`() {
        val err = AppError.Api(503, "EMAIL_NOT_CONFIGURED", "Email belum dikonfigurasi")
        val vm = RegisterViewModel(FakeAuth(Result.failure(err))).apply { fill(); submit() }
        assertTrue(vm.state.value.error!!.inId.startsWith("Verifikasi email belum tersedia di server"))
        assertNull(vm.state.value.verifyEmail)
    }

    @Test
    fun `email taken is shown on the email field and as form message`() {
        val vm = RegisterViewModel(FakeAuth(Result.failure(AppError.Api(409, "EMAIL_TAKEN", "x")))).apply { fill(); submit() }
        val s = vm.state.value
        assertFalse(s.loading)
        assertEquals("Email sudah terdaftar", s.error?.inId)
        assertTrue(s.errors.getValue("email").inId.startsWith("Email sudah terdaftar"))
    }

    @Test
    fun `server field errors are kept`() {
        val err = AppError.Api(422, "VALIDATION_ERROR", "x", fieldErrors = mapOf("password" to "Kata sandi terlalu lemah"))
        val vm = RegisterViewModel(FakeAuth(Result.failure(err))).apply { fill(); submit() }
        assertEquals("Kata sandi terlalu lemah", vm.state.value.errors["password"]?.inId)
    }

    @Test
    fun `older backend that signs in at once sets registered`() {
        val auth = FakeAuth(Result.success(RegisterResult.SignedIn(parent)))
        val vm = RegisterViewModel(auth).apply { fill(); submit() }
        assertTrue(vm.state.value.registered)
        assertEquals(1, auth.calls)
    }
}
