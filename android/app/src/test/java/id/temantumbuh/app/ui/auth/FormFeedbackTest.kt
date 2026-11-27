package id.temantumbuh.app.ui.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormFeedbackTest {
    private val invalid = AuthValidation.email("bukan-email")

    @Test
    fun `no error before interaction`() {
        val fb = FormFeedback()
        assertNull(fb.errorFor("email", "bukan-email", invalid))
        assertFalse(fb.isShown("email"))
    }

    @Test
    fun `error shows after blur and follows the value on change`() {
        val fb = FormFeedback().blurred("email")
        assertEquals(invalid, fb.errorFor("email", "bukan-email", invalid))
        // Re-validated on change: a valid value clears the error immediately.
        assertNull(fb.errorFor("email", "ibu@example.com", AuthValidation.email("ibu@example.com")))
        // Other fields stay quiet.
        assertNull(fb.errorFor("name", "", AuthValidation.name("")))
    }

    @Test
    fun `submit shows every field`() {
        val fb = FormFeedback().submitAttempted()
        assertTrue(fb.isShown("name"))
        assertEquals(AuthValidation.name(""), fb.errorFor("name", "", AuthValidation.name("")))
    }

    @Test
    fun `server error is bound to the sent value`() {
        val fb = FormFeedback().withServerErrors(mapOf("email" to "Email sudah terdaftar"), mapOf("email" to "ibu@example.com"))
        assertEquals("Email sudah terdaftar", fb.errorFor("email", "ibu@example.com", null))
        assertNull(fb.errorFor("email", "ayah@example.com", null))
    }

    @Test
    fun `local error wins over server error`() {
        val fb = FormFeedback().withServerErrors(mapOf("email" to "Email sudah terdaftar"), mapOf("email" to "x"))
        assertEquals(AuthValidation.email("x"), fb.errorFor("email", "x", AuthValidation.email("x")))
    }

    @Test
    fun `blurring twice keeps state`() {
        val fb = FormFeedback().blurred("email")
        assertEquals(fb, fb.blurred("email"))
    }

    @Test
    fun `firstInvalid follows field order`() {
        val fb = FormFeedback().submitAttempted()
        val errors = mapOf("name" to null, "email" to "x", "password" to "y")
        assertEquals("email", fb.firstInvalid(listOf("name", "email", "password")) { errors[it] })
        assertNull(fb.firstInvalid(listOf("name")) { errors[it] })
    }

    @Test
    fun `screen helpers`() {
        assertEquals("Kata sandi wajib diisi", loginPasswordError(""))
        assertNull(loginPasswordError("a"))
        assertEquals("Konfirmasi kata sandi tidak sama", confirmError("abc12345", "abc1234"))
        assertNull(confirmError("abc12345", "abc12345"))
        assertEquals("Setujui syarat dan ketentuan", termsError(false))
        assertNull(termsError(true))
    }
}
