package id.temantumbuh.app.ui.auth

import id.temantumbuh.app.data.api.AppError
import id.temantumbuh.app.data.repository.AuthRepository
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RegisterViewModelTest {

    private class FakeAuth(var result: Result<User>) : AuthRepository {
        var calls = 0
        override val currentUser: StateFlow<User?> = MutableStateFlow(null)
        override suspend fun login(email: String, password: String) = result
        override suspend fun registerParent(name: String, email: String, password: String, phone: String?): Result<User> { calls++; return result }
        override suspend fun refreshMe() = result
        override suspend fun logout() = Unit
        override fun setUser(u: User?) = Unit
    }

    private val parent = User(id = "u1", name = "Ibu", email = "ibu@example.com", role = "PARENT")

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun RegisterViewModel.fill() = update {
        it.copy(name = "Ibu Ani", email = "ibu@example.com", password = "rahasia123", confirm = "rahasia123", acceptedTerms = true)
    }

    @Test
    fun `invalid form is rejected without calling repository`() {
        val auth = FakeAuth(Result.success(parent))
        val vm = RegisterViewModel(auth).apply { submit() }
        val e = vm.state.value.errors
        assertEquals(setOf("name", "email", "password", "terms"), e.keys)
        assertEquals(0, auth.calls)
    }

    @Test
    fun `email taken is shown on the email field and as form message`() {
        val vm = RegisterViewModel(FakeAuth(Result.failure(AppError.Api(409, "EMAIL_TAKEN", "x")))).apply { fill(); submit() }
        val s = vm.state.value
        assertFalse(s.loading)
        assertEquals("Email sudah terdaftar", s.error)
        assertTrue(s.errors.getValue("email").startsWith("Email sudah terdaftar"))
    }

    @Test
    fun `server field errors are kept`() {
        val err = AppError.Api(422, "VALIDATION_ERROR", "x", fieldErrors = mapOf("phone" to "Nomor HP tidak valid"))
        val vm = RegisterViewModel(FakeAuth(Result.failure(err))).apply { fill(); submit() }
        assertEquals("Nomor HP tidak valid", vm.state.value.errors["phone"])
    }

    @Test
    fun `success sets registered`() {
        val auth = FakeAuth(Result.success(parent))
        val vm = RegisterViewModel(auth).apply { fill(); submit() }
        assertTrue(vm.state.value.registered)
        assertEquals(1, auth.calls)
    }
}
