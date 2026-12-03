package id.temantumbuh.app.data.demo

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** TT-027 S1: write-guard allow-list, SIM order codes, child-profile age rule, booking notice rule. */
class DemoRulesTest {

    private val root = "http://10.0.2.2:8080/api/v1/".toHttpUrl()
    private fun allowed(method: String, url: String, apiRoot: HttpUrl = root) =
        DemoWriteGuardPolicy.isAllowed(method, url.toHttpUrl(), apiRoot)

    @Test
    fun writeGuardAllowsGetAuthAndOnlyThePaymentWrites() {
        assertTrue(allowed("GET", "http://10.0.2.2:8080/api/v1/me/orders"))
        assertTrue(allowed("get", "http://10.0.2.2:8080/api/v1/materials/1"))
        assertTrue(allowed("POST", "http://10.0.2.2:8080/api/v1/auth/login"))
        assertTrue(allowed("POST", "http://10.0.2.2:8080/api/v1/auth/refresh"))
        assertTrue(allowed("POST", "http://10.0.2.2:8080/api/v1/auth/logout"))
        // TT-034: email verification is an auth call.
        assertTrue(allowed("POST", "http://10.0.2.2:8080/api/v1/auth/verify-email"))
        assertTrue(allowed("POST", "http://10.0.2.2:8080/api/v1/auth/verify-email/resend"))
        assertFalse(allowed("PUT", "http://10.0.2.2:8080/api/v1/auth/verify-email"))
        assertFalse(allowed("POST", "http://10.0.2.2:8080/api/v1/auth/verify-email/"))
        assertFalse(allowed("POST", "http://10.0.2.2:8080/api/v1/auth/verify-email/resend/x"))
        assertFalse(allowed("POST", "http://10.0.2.2:8080/api/v1/auth/verify-emailx"))
        assertFalse(allowed("POST", "http://10.0.2.2:8080/api/v1/auth/register/parent"))

        // TT-029: the Midtrans Sandbox payment flow goes to the backend.
        assertTrue(allowed("POST", "http://10.0.2.2:8080/api/v1/orders"))
        assertTrue(allowed("POST", "http://10.0.2.2:8080/api/v1/orders/abc-123/refresh-status"))
        assertTrue(allowed("POST", "http://10.0.2.2:8080/api/v1/orders/abc-123/cancel"))
        assertTrue(allowed("POST", "http://10.0.2.2:8080/api/v1/bookings"))
        assertFalse(allowed("PATCH", "http://10.0.2.2:8080/api/v1/orders"))
        assertFalse(allowed("POST", "http://10.0.2.2:8080/api/v1/orders/abc/refund-request"))
        assertFalse(allowed("POST", "http://10.0.2.2:8080/api/v1/orders/a/b/refresh-status"))
        assertFalse(allowed("POST", "http://10.0.2.2:8080/api/v1/orders/"))
        assertFalse(allowed("POST", "http://10.0.2.2:8080/api/v1/bookings/abc/cancel"))
        assertFalse(allowed("POST", "http://10.0.2.2:8080/api/v1/bookings/abc/reschedule"))
        assertFalse(allowed("POST", "http://10.0.2.2:8080/other/orders"))
        assertFalse(allowed("POST", "http://10.0.2.2:8081/api/v1/orders"))
        assertFalse(allowed("POST", "http://10.0.2.2:8080/api/v1/learning/sessions"))
        assertFalse(allowed("POST", "http://10.0.2.2:8080/api/v1/simulation/gesture"))
        assertFalse(allowed("POST", "http://10.0.2.2:8080/api/v1/auth/register"))
        assertFalse(allowed("POST", "http://10.0.2.2:8080/api/v1/notauth/login"))
        assertFalse(allowed("PATCH", "http://10.0.2.2:8080/api/v1/me"))
        assertFalse(allowed("PUT", "http://10.0.2.2:8080/api/v1/notifications/preferences"))
        assertFalse(allowed("DELETE", "http://10.0.2.2:8080/api/v1/devices/token"))
        assertFalse(allowed("HEAD", "http://10.0.2.2:8080/api/v1/me/orders"))
    }

    @Test
    fun writeGuardRefusesNonPostOnAuthPathsAndSuffixLookalikes() {
        // Only POST, and the method name must be exact.
        assertFalse(allowed("PUT", "http://10.0.2.2:8080/api/v1/auth/login"))
        assertFalse(allowed("DELETE", "http://10.0.2.2:8080/api/v1/auth/logout"))
        assertFalse(allowed("PATCH", "http://10.0.2.2:8080/api/v1/auth/refresh"))
        assertFalse(allowed("post", "http://10.0.2.2:8080/api/v1/auth/login"))
        // No suffix matching: the path must be exactly <apiRoot>auth/<name>.
        assertFalse(allowed("POST", "http://10.0.2.2:8080/api/v1/admin/x/auth/logout"))
        assertFalse(allowed("POST", "http://10.0.2.2:8080/api/v1/auth/login/"))
        assertFalse(allowed("POST", "http://10.0.2.2:8080/api/v1/auth/login/extra"))
        assertFalse(allowed("POST", "http://10.0.2.2:8080/auth/login"))
        assertFalse(allowed("POST", "http://10.0.2.2:8080/other/api/v1/auth/login"))
        assertFalse(allowed("POST", "http://10.0.2.2:8080/api/v2/auth/login"))
        // Another host, port or scheme is refused.
        assertFalse(allowed("POST", "http://evil.example/api/v1/auth/login"))
        assertFalse(allowed("POST", "http://10.0.2.2:8081/api/v1/auth/login"))
        assertFalse(allowed("POST", "https://10.0.2.2:8080/api/v1/auth/login"))
    }

    @Test
    fun writeGuardUsesTheConfiguredApiRootPath() {
        val prefixed = "https://api.example.test/backend/api/v1/".toHttpUrl()
        assertTrue(allowed("POST", "https://api.example.test/backend/api/v1/auth/login", prefixed))
        assertFalse(allowed("POST", "https://api.example.test/api/v1/auth/login", prefixed))
        // Root given without a trailing slash still compares on a segment boundary.
        val noSlash = "http://10.0.2.2:8080/api/v1".toHttpUrl()
        assertTrue(allowed("POST", "http://10.0.2.2:8080/api/v1/auth/refresh", noSlash))
        assertFalse(allowed("POST", "http://10.0.2.2:8080/api/v1auth/refresh", noSlash))
    }

    @Test
    fun writeGuardRefusalIsALocal403ErrorEnvelope() {
        val request = Request.Builder()
            .url("http://127.0.0.1:1/api/v1/orders")
            .post("{}".toRequestBody("application/json".toMediaType()))
            .build()
        val response = DemoWriteGuardPolicy.refusal(request)
        assertEquals(403, response.code)
        assertEquals(
            """{"error":{"code":"DEMO_READ_ONLY","message":"Mode Demo: perubahan hanya disimpan di perangkat.","details":null}}""",
            response.body!!.string(),
        )
        assertEquals(request, response.request)
    }

    @Test
    fun simOrderCodesUseDateAndNextSequence() {
        val day = LocalDate.of(2026, 11, 29)
        assertEquals("SIM-20261129-0001", SimOrderCodes.next(day, emptyList()))
        assertEquals(
            "SIM-20261129-0003",
            SimOrderCodes.next(day, listOf("SIM-20261129-0001", "SIM-20261129-0002", "SIM-20261128-0009")),
        )
        assertTrue(SimOrderCodes.isSimulated("SIM-20261129-0001"))
        assertFalse(SimOrderCodes.isSimulated("TT-20261129-0001"))
    }

    @Test
    fun newProfileAllowedOnlyForEstimatedAgeZeroToSeven() {
        val year = 2026
        assertTrue(ChildProfileRules.validate("Nara", 2026, emptyList(), year).isEmpty()) // age 0
        assertTrue(ChildProfileRules.validate("Nara", 2019, emptyList(), year).isEmpty()) // age 7
        assertEquals(setOf("birth_year"), ChildProfileRules.validate("Nara", 2018, emptyList(), year).keys) // age 8
        assertEquals(setOf("birth_year"), ChildProfileRules.validate("Nara", 2027, emptyList(), year).keys) // future
        assertEquals(setOf("nickname"), ChildProfileRules.validate("  ", 2021, emptyList(), year).keys)
    }

    @Test
    fun existingProfileAtEightIsKeptWithNotice() {
        val year = 2026
        // Unchanged birth year: kept even at 8+.
        assertTrue(ChildProfileRules.validate("Nara", 2017, emptyList(), year, previousBirthYear = 2017).isEmpty())
        assertTrue(ChildProfileRules.needsAgeNotice(2017, year))
        assertFalse(ChildProfileRules.needsAgeNotice(2019, year))
        // Changing the birth year re-applies the 0..7 rule.
        assertEquals(setOf("birth_year"), ChildProfileRules.validate("Nara", 2016, emptyList(), year, previousBirthYear = 2017).keys)
    }

    @Test
    fun learningNeedsAreNormalized() {
        assertEquals(listOf("Huruf", "Angka satu"), ChildProfileRules.normalizeNeeds(listOf(" Huruf ", "", "Huruf", "Angka\nsatu")))
        val tooMany = (1..11).map { "Kebutuhan $it" }
        assertEquals(setOf("learning_needs"), ChildProfileRules.validate("Bima", 2023, tooMany, 2026).keys)
    }

    @Test
    fun bookingCancelAndRescheduleNeed48Hours() {
        val now = 1_000_000_000_000L
        val in49h = (now + 49 * 3_600_000L).toRfc3339()
        val in47h = (now + 47 * 3_600_000L).toRfc3339()
        assertTrue(DemoBookingRules.canCancel("CONFIRMED", in49h, now))
        assertFalse(DemoBookingRules.canCancel("CONFIRMED", in47h, now))
        assertTrue(DemoBookingRules.canCancel("PENDING_PAYMENT", in47h, now))
        assertFalse(DemoBookingRules.canCancel("COMPLETED", in49h, now))
        assertTrue(DemoBookingRules.canReschedule("WAITING_CONFIRMATION", in49h, now + 72 * 3_600_000L, now))
        assertFalse(DemoBookingRules.canReschedule("WAITING_CONFIRMATION", in47h, now + 72 * 3_600_000L, now))
        assertFalse(DemoBookingRules.canReschedule("PENDING_PAYMENT", in49h, now + 72 * 3_600_000L, now))
    }
}
