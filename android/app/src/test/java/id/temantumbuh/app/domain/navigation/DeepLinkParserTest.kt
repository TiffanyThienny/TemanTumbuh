package id.temantumbuh.app.domain.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Unknown links return null; callers (AppNavHost, NotificationsScreen) then do not navigate,
 * so the user stays on home.
 */
class DeepLinkParserTest {

    @Test
    fun `id routes`() {
        assertEquals("orders/ord-123", DeepLinkParser.parse("orders/ord-123"))
        assertEquals("bookings/b1", DeepLinkParser.parse("bookings/b1"))
        assertEquals("materials/m-9", DeepLinkParser.parse("/materials/m-9/"))
    }

    @Test
    fun `static routes`() {
        assertEquals(Routes.LIBRARY, DeepLinkParser.parse("library"))
        assertEquals(Routes.SUBSCRIPTION, DeepLinkParser.parse("subscription"))
        assertEquals(Routes.NOTIFICATIONS, DeepLinkParser.parse(" notifications "))
    }

    @Test
    fun `unknown or malformed links are ignored`() {
        listOf(null, "", "   ", "admin", "orders", "orders/", "orders/a/b", "teachers/1", "orders/../x",
            "orders/" + "a".repeat(65), "orders/id with space", "https://evil.example/orders/1").forEach {
            assertNull("expected null for '$it'", DeepLinkParser.parse(it))
        }
    }
}
