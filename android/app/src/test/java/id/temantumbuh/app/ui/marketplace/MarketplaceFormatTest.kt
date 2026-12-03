package id.temantumbuh.app.ui.marketplace

import id.temantumbuh.app.domain.model.Category
import id.temantumbuh.app.inId
import id.temantumbuh.app.domain.model.Material
import id.temantumbuh.app.domain.model.MaterialAccess
import id.temantumbuh.app.ui.components.OwnershipState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarketplaceFormatTest {

    private fun m(price: Long = 25_000, eligible: Boolean = false, access: MaterialAccess? = null, type: String = "PDF") =
        Material(id = "m1", title = "Angka", price = price, subscriptionEligible = eligible, access = access, materialType = type)

    @Test
    fun `material type is human text, never the raw enum`() {
        assertEquals("Video", materialTypeLabel("VIDEO").inId)
        assertEquals("Lembar kerja", materialTypeLabel("WORKSHEET").inId)
        assertEquals("Gambar", materialTypeLabel("IMAGE").inId)
        assertEquals("Audio", materialTypeLabel("AUDIO").inId)
        assertEquals("PDF", materialTypeLabel("PDF").inId)
        assertEquals("Baru", materialTypeLabel("BARU").inId)
        assertEquals("Bahasa Indonesia", languageLabel("id").inId)
        assertEquals("English", languageLabel("en").inId)
    }

    @Test
    fun `price 0 is never shown as free`() {
        assertEquals("Rp 25.000", priceLabel(m()).inId)
        assertEquals("Khusus langganan", priceLabel(m(price = 0, eligible = true)).inId)
        assertEquals("Belum dijual", priceLabel(m(price = 0, eligible = false)).inId)
    }

    @Test
    fun `cta follows only the server access and price`() {
        assertEquals(DetailCta.BUY, detailCta(m()))
        assertEquals(DetailCta.BUY, detailCta(m(access = MaterialAccess())))
        assertEquals(DetailCta.BUY_OR_SUBSCRIBE, detailCta(m(eligible = true)))
        assertEquals(DetailCta.OPEN_OWNED, detailCta(m(access = MaterialAccess(owned = true, canDownload = true))))
        assertEquals(DetailCta.OPEN_OWNED, detailCta(m(access = MaterialAccess(owned = true, viaSubscription = true, canDownload = true))))
        assertEquals(DetailCta.OPEN_SUBSCRIPTION, detailCta(m(eligible = true, access = MaterialAccess(viaSubscription = true, canDownload = true))))
        assertEquals(DetailCta.OPEN_ACCESS, detailCta(m(access = MaterialAccess(canDownload = true))))
        assertEquals(DetailCta.SUBSCRIBE_ONLY, detailCta(m(price = 0, eligible = true)))
        assertEquals(DetailCta.NOT_FOR_SALE, detailCta(m(price = 0)))
        assertTrue(DetailCta.OPEN_SUBSCRIPTION.canOpen)
        assertFalse(DetailCta.BUY.canOpen)
        assertEquals("Sudah dimiliki", accessStatusLabel(DetailCta.OPEN_OWNED)?.inId)
        assertNull(accessStatusLabel(DetailCta.BUY)?.inId)
    }

    @Test
    fun `ownership badge from access`() {
        assertEquals(OwnershipState.NONE, ownershipOf(null))
        assertEquals(OwnershipState.OWNED, ownershipOf(MaterialAccess(owned = true)))
        assertEquals(OwnershipState.VIA_SUBSCRIPTION, ownershipOf(MaterialAccess(viaSubscription = true)))
    }

    @Test
    fun `meta line shows type and subscription hint only for paid eligible`() {
        assertEquals("Video · Bisa dengan langganan", materialMeta(m(eligible = true, type = "VIDEO")).inId)
        assertEquals("PDF", materialMeta(m(price = 0, eligible = true)).inId)
    }

    @Test
    fun `price input keeps digits and 0 means no bound`() {
        assertEquals("12500", sanitizePriceInput("Rp 12.500"))
        assertEquals(PRICE_MAX_DIGITS, sanitizePriceInput("12345678901234").length)
        assertNull(parsePrice(""))
        assertNull(parsePrice("0"))
        assertEquals(12_500L, parsePrice("12500"))
    }

    @Test
    fun `draft validation and counts`() {
        assertNull(FilterDraft(minText = "1000", maxText = "1000").priceError)
        assertTrue(FilterDraft(minText = "2000", maxText = "1000").toFilters() == null)
        assertEquals(MarketFilters(minPrice = 1000), FilterDraft(minText = "1000").toFilters())
        assertEquals(0, FilterDraft().activeCount)
        assertEquals(2, FilterDraft(sort = "popular", subscriptionOnly = true).activeCount)
        val f = MarketFilters("c1", "price_asc", 1000, 5000, true)
        assertEquals(f, FilterDraft.from(f).toFilters())
        assertEquals(MarketFilters(categoryId = "c1", sort = "price_asc", subscriptionOnly = true), f.without(FilterKey.PRICE))
    }

    @Test
    fun `active chips use real category names and server sort values only`() {
        val cats = listOf(Category("c1", "MARKETPLACE", name = "Huruf"))
        val chips = activeFilterChips(MarketFilters("c1", "popular", null, 50_000, true), cats)
        assertEquals(listOf("Huruf", "Terpopuler", "Sampai Rp 50.000", "Bisa dengan langganan"), chips.map { it.label.inId })
        assertTrue(activeFilterChips(MarketFilters(), cats).isEmpty())
        assertEquals(setOf("newest", "popular", "price_asc", "price_desc"), SORT_OPTIONS.map { it.value }.toSet())
        assertEquals("Rp 1.000 – Rp 2.000", priceRangeLabel(1000, 2000)?.inId)
    }
}
