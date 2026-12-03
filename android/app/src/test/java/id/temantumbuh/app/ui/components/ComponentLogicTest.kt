package id.temantumbuh.app.ui.components

import id.temantumbuh.app.ui.theme.isReducedMotion
import id.temantumbuh.app.inId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ComponentLogicTest {
    @Test
    fun `button ignores taps while loading or disabled`() {
        assertTrue(buttonAcceptsClick(enabled = true, loading = false))
        assertFalse(buttonAcceptsClick(enabled = true, loading = true))
        assertFalse(buttonAcceptsClick(enabled = false, loading = false))
    }

    @Test
    fun `picker filter is case-insensitive and trims`() {
        val opts = listOf(TtOption(1, "Angka"), TtOption(2, "Huruf"), TtOption(3, "Kosakata"))
        assertEquals(listOf(2), filterOptions(opts, " hur ").map { it.value })
        assertEquals(3, filterOptions(opts, "").size)
        assertTrue(filterOptions(opts, "xyz").isEmpty())
    }

    @Test
    fun `status tone and label always give text`() {
        assertEquals(BadgeTone.SUCCESS, statusTone("PAID"))
        assertEquals(BadgeTone.WARNING, statusTone("PENDING_PAYMENT"))
        assertEquals(BadgeTone.ERROR, statusTone("FAILED"))
        assertEquals(BadgeTone.INFO, statusTone("REFUNDED"))
        assertEquals(BadgeTone.INFO, statusTone("COMPLETED"))
        assertEquals(BadgeTone.NEUTRAL, statusTone("CANCELLED"))
        assertEquals("Lunas", statusText("PAID").inId)
        assertEquals("SOMETHING_NEW", statusText("SOMETHING_NEW").inId)
    }

    @Test
    fun `reduced motion only when animator scale is zero`() {
        assertTrue(isReducedMotion(0f))
        assertFalse(isReducedMotion(1f))
        assertFalse(isReducedMotion(0.5f))
    }
}
