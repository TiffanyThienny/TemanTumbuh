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
class LoginViewModelTest {

    private class FakeAuth(var result: Result<User>) : AuthRepository {
        var calls = 0
        override val currentUser: StateFlow<User?> = MutableStateFlow(null)
        override suspend fun login(email: String, password: String): Result<User> { calls++; return result }
        override suspend fun registerParent(name: String, email: String, password: String, phone: String?): Result<RegisterResult> =
            result.map { RegisterResult.SignedIn(it) }
        override suspend fun verifyEmail(email: String, code: String, password: String?) = result
        override suspend fun resendVerification(email: String): Result<Int?> = Result.success(null)
        override suspend fun refreshMe() = result
        override suspend fun logout() = Unit
        override fun setUser(u: User?) = Unit
    }

    private val parent = User(id = "u1", name = "Ibu", email = "ibu@example.com", role = "PARENT")

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun LoginViewModel.fill() { onEmail("ibu@example.com"); onPassword("rahasia123") }

    @Test
    fun `successful login sets loggedIn`() {
        val auth = FakeAuth(Result.success(parent))
        val vm = LoginViewModel(auth).apply { fill(); submit() }
        val s = vm.state.value
        assertTrue(s.loggedIn)
        assertFalse(s.loading)
        assertNull(s.error)
        assertEquals(1, auth.calls)
    }

    @Test
    fun `401 shows wrong credentials message`() {
        val vm = LoginViewModel(FakeAuth(Result.failure(AppError.Api(401, "INVALID_CREDENTIALS", "x")))).apply { fill(); submit() }
        val s = vm.state.value
        assertFalse(s.loggedIn)
        assertFalse(s.loading)
        assertEquals("Email atau kata sandi salah", s.error?.inId)
    }

    @Test
    fun `offline shows offline message`() {
        val vm = LoginViewModel(FakeAuth(Result.failure(AppError.Offline()))).apply { fill(); submit() }
        assertEquals("Tidak ada koneksi internet", vm.state.value.error?.inId)
    }

    @Test
    fun `invalid input is rejected without calling repository`() {
        val auth = FakeAuth(Result.success(parent))
        val vm = LoginViewModel(auth).apply { onEmail("bukan-email"); submit() }
        val s = vm.state.value
        assertEquals("Email belum valid. Contoh: nama@email.com", s.emailError?.inId)
        assertEquals("Kata sandi wajib diisi", s.passwordError?.inId)
        assertEquals(0, auth.calls)
    }

    @Test
    fun `EMAIL_NOT_VERIFIED opens the verify screen for that email without an error`() {
        val err = AppError.Api(403, "EMAIL_NOT_VERIFIED", "Email belum diverifikasi")
        val vm = LoginViewModel(FakeAuth(Result.failure(err))).apply { onEmail("  ibu@example.com "); onPassword("Rahasia123!"); submit() }
        val s = vm.state.value
        assertEquals("ibu@example.com", s.verifyEmail)
        assertNull(s.error)
        assertFalse(s.loggedIn)
        assertFalse(s.loading)
        assertEquals("", s.password)
        vm.verifyHandled()
        assertNull(vm.state.value.verifyEmail)
    }

    @Test
    fun `other 403 errors stay on the login screen`() {
        val vm = LoginViewModel(FakeAuth(Result.failure(AppError.Api(403, "ACCOUNT_SUSPENDED", "x")))).apply { fill(); submit() }
        assertNull(vm.state.value.verifyEmail)
        assertEquals("Akun dinonaktifkan. Hubungi bantuan.", vm.state.value.error?.inId)
    }
}
