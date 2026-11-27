package id.temantumbuh.app.ui.marketplace

import id.temantumbuh.app.domain.formatRupiah
import id.temantumbuh.app.domain.model.Material
import id.temantumbuh.app.domain.model.MaterialAccess
import id.temantumbuh.app.ui.components.OwnershipState

// Presentation-only helpers for materials (pure, unit-tested). They never decide access or price:
// both come from the server (`price`, `subscription_eligible`, `access`).

/** Human text for `material_type` (PDF | VIDEO | AUDIO | IMAGE | WORKSHEET). */
fun materialTypeLabel(type: String): String = when (type.uppercase()) {
    "PDF" -> "PDF"
    "VIDEO" -> "Video"
    "AUDIO" -> "Audio"
    "IMAGE" -> "Gambar"
    "WORKSHEET" -> "Lembar kerja"
    else -> type.lowercase().replaceFirstChar { it.uppercase() }
}

fun languageLabel(code: String): String = when (code.lowercase()) {
    "id" -> "Bahasa Indonesia"
    "en" -> "English"
    else -> code.uppercase()
}

/**
 * Price text. The backend refuses orders for price 0 (`NOT_FOR_SALE`: only through a subscription),
 * so 0 is never shown as "Gratis" (product rule: price 0 alone never means a free trial).
 */
fun priceLabel(m: Material): String = when {
    m.price > 0 -> formatRupiah(m.price)
    m.subscriptionEligible -> "Khusus langganan"
    else -> "Belum dijual"
}

fun ownershipOf(access: MaterialAccess?): OwnershipState = when {
    access?.owned == true -> OwnershipState.OWNED
    access?.viaSubscription == true -> OwnershipState.VIA_SUBSCRIPTION
    else -> OwnershipState.NONE
}

/** Secondary line on a product card: category · type (· subscription hint). */
fun materialMeta(m: Material): String = listOfNotNull(
    m.category?.name,
    materialTypeLabel(m.materialType),
    if (m.subscriptionEligible && m.price > 0) "Bisa dengan langganan" else null,
).joinToString(" · ")

/** Call to action on the material detail, strictly from the server's `access` and price. */
enum class DetailCta {
    /** owned = true: permanent purchase. */
    OPEN_OWNED,
    /** via_subscription = true and can_download. */
    OPEN_SUBSCRIPTION,
    /** can_download without owned / via_subscription (server granted access another way). */
    OPEN_ACCESS,
    /** Paid and not subscription eligible. */
    BUY,
    /** Paid and subscription eligible: buy, or get it through a subscription. */
    BUY_OR_SUBSCRIBE,
    /** price 0 and subscription eligible: only through a subscription. */
    SUBSCRIBE_ONLY,
    /** price 0 and not subscription eligible: no action is offered. */
    NOT_FOR_SALE,
}

fun detailCta(m: Material): DetailCta {
    val a = m.access
    return when {
        a?.owned == true -> DetailCta.OPEN_OWNED
        a?.viaSubscription == true && a.canDownload -> DetailCta.OPEN_SUBSCRIPTION
        a?.canDownload == true -> DetailCta.OPEN_ACCESS
        m.price <= 0 && m.subscriptionEligible -> DetailCta.SUBSCRIBE_ONLY
        m.price <= 0 -> DetailCta.NOT_FOR_SALE
        m.subscriptionEligible -> DetailCta.BUY_OR_SUBSCRIBE
        else -> DetailCta.BUY
    }
}

/** Status line shown next to the CTA (text, never colour alone). */
fun accessStatusLabel(cta: DetailCta): String? = when (cta) {
    DetailCta.OPEN_OWNED -> "Sudah dimiliki"
    DetailCta.OPEN_SUBSCRIPTION -> "Termasuk langgananmu"
    DetailCta.OPEN_ACCESS -> "Kamu punya akses"
    else -> null
}

val DetailCta.canOpen: Boolean get() = this == DetailCta.OPEN_OWNED || this == DetailCta.OPEN_SUBSCRIPTION || this == DetailCta.OPEN_ACCESS
