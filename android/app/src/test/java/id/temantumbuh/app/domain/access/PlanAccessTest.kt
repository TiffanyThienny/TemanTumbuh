package id.temantumbuh.app.domain.access

import id.temantumbuh.app.data.demo.DemoWriteGuardPolicy
import id.temantumbuh.app.domain.model.AccessInfo
import id.temantumbuh.app.domain.model.Plan
import id.temantumbuh.app.domain.model.PlanAccess
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** TT-040 (ADR 0024): what each plan opens, the access answer, and the demo write guard for the new writes. */
class PlanAccessTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun eachPlanOpensItsOwnPart() {
        val materials = Plan("m", "Pustaka Ceria", price = 49_000, durationDays = 30, access = PlanAccess.MATERIALS)
        val ai = Plan("a", "Main Ajaib", price = 49_000, durationDays = 30, access = PlanAccess.AI)
        val all = Plan("l", "Tumbuh Lengkap", price = 89_000, durationDays = 30, access = PlanAccess.ALL)
        assertTrue(materials.opensMaterials && !materials.opensAi)
        assertTrue(!ai.opensMaterials && ai.opensAi)
        assertTrue(all.opensMaterials && all.opensAi)
    }

    @Test
    fun aPlanWithoutAccessFromAnOlderServerIsAMaterialsPlan() {
        val p = json.decodeFromString<Plan>("""{"id":"p","name":"Bulanan","price":49000,"duration_days":30,"benefits":[],"is_active":true}""")
        assertEquals(PlanAccess.MATERIALS, p.access)
        assertTrue(p.opensMaterials && !p.opensAi)
    }

    @Test
    fun accessAnswerDecodes() {
        val a = json.decodeFromString<AccessInfo>(
            """{"materials":false,"ai":true,"ai_source":"TRIAL","ai_trial_ends_at":"2026-12-11T10:00:00+07:00","ai_trial_available":false,"subscriptions":[]}""",
        )
        assertTrue(a.ai && !a.materials && !a.aiTrialAvailable)
        assertEquals("TRIAL", a.aiSource)
        val none = json.decodeFromString<AccessInfo>("""{"materials":false,"ai":false,"ai_source":null,"ai_trial_ends_at":null,"ai_trial_available":true,"subscriptions":[]}""")
        assertNull(none.aiSource)
        assertTrue(none.aiTrialAvailable)
    }

    @Test
    fun demoGuardAllowsTheTrialAndReadingNotificationsOnly() {
        val root = "http://10.0.2.2:8080/api/v1/".toHttpUrl()
        fun allowed(m: String, u: String) = DemoWriteGuardPolicy.isAllowed(m, u.toHttpUrl(), root)
        assertTrue(allowed("POST", "http://10.0.2.2:8080/api/v1/me/ai-trial"))
        assertTrue(allowed("POST", "http://10.0.2.2:8080/api/v1/notifications/0b8e1d2c-3a4f/read"))
        assertTrue(allowed("POST", "http://10.0.2.2:8080/api/v1/notifications/read-all"))
        assertFalse(allowed("DELETE", "http://10.0.2.2:8080/api/v1/me/ai-trial"))
        assertFalse(allowed("POST", "http://10.0.2.2:8080/api/v1/me/ai-trial/x"))
        assertFalse(allowed("POST", "http://10.0.2.2:8080/api/v1/notifications/a/b/read"))
        assertFalse(allowed("PUT", "http://10.0.2.2:8080/api/v1/notifications/preferences"))
        assertFalse(allowed("POST", "http://10.0.2.2:8080/api/v1/me/access"))
    }
}
