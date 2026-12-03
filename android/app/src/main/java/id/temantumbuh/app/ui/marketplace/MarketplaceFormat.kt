package id.temantumbuh.app.ui.marketplace

import id.temantumbuh.app.data.demo.DateSort
import id.temantumbuh.app.data.demo.DemoFilters
import id.temantumbuh.app.data.demo.MaterialAccessView
import id.temantumbuh.app.data.demo.MergedLibraryItem
import id.temantumbuh.app.data.demo.parseInstant
import id.temantumbuh.app.domain.formatRupiah
import id.temantumbuh.app.domain.model.Material
import id.temantumbuh.app.domain.model.MaterialAccess
import id.temantumbuh.app.domain.model.Plan
import id.temantumbuh.app.domain.navigation.Routes
import id.temantumbuh.app.ui.commerce.isMonthlyPlan
import id.temantumbuh.app.ui.components.OwnershipState
import id.temantumbuh.app.R
import id.temantumbuh.app.ui.common.UiText

// Presentation-only helpers for materials (pure, unit-tested). They never decide access or price:
// both come from the server (`price`, `subscription_eligible`, `access`).

/** Human text for `material_type` (PDF | VIDEO | AUDIO | IMAGE | WORKSHEET). */
fun materialTypeLabel(type: String): UiText = when (type.uppercase()) {
    "PDF" -> UiText.res(R.string.material_type_pdf)
    "VIDEO" -> UiText.res(R.string.material_type_video)
    "AUDIO" -> UiText.res(R.string.material_type_audio)
    "IMAGE" -> UiText.res(R.string.material_type_image)
    "WORKSHEET" -> UiText.res(R.string.material_type_worksheet)
    else -> UiText.raw(type.lowercase().replaceFirstChar { it.uppercase() })
}

fun languageLabel(code: String): UiText = when (code.lowercase()) {
    "id" -> UiText.res(R.string.language_name_id)
    "en" -> UiText.res(R.string.language_name_en)
    else -> UiText.raw(code.uppercase())
}

/**
 * Price text. The backend refuses orders for price 0 (`NOT_FOR_SALE`: only through a subscription),
 * so 0 is never shown as "Gratis" (product rule: price 0 alone never means a free trial).
 */
fun priceLabel(m: Material): UiText = when {
    m.price > 0 -> UiText.raw(formatRupiah(m.price))
    m.subscriptionEligible -> UiText.res(R.string.price_subscription_only)
    else -> UiText.res(R.string.price_not_for_sale)
}

fun ownershipOf(access: MaterialAccess?): OwnershipState = when {
    access?.owned == true -> OwnershipState.OWNED
    access?.viaSubscription == true -> OwnershipState.VIA_SUBSCRIPTION
    else -> OwnershipState.NONE
}

/** Secondary line on a product card: category · type (· subscription hint). */
fun materialMeta(m: Material): UiText = joinTexts(
    listOfNotNull(
        m.category?.name?.let { UiText.raw(it) },
        materialTypeLabel(m.materialType),
        if (m.subscriptionEligible && m.price > 0) UiText.res(R.string.material_with_subscription) else null,
    ),
)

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
fun accessStatusLabel(cta: DetailCta): UiText? = when (cta) {
    DetailCta.OPEN_OWNED -> UiText.res(R.string.access_owned)
    DetailCta.OPEN_SUBSCRIPTION -> UiText.res(R.string.access_subscription_yours)
    DetailCta.OPEN_ACCESS -> UiText.res(R.string.access_has_access)
    else -> null
}

val DetailCta.canOpen: Boolean get() = this == DetailCta.OPEN_OWNED || this == DetailCta.OPEN_SUBSCRIPTION || this == DetailCta.OPEN_ACCESS

// ---------------------------------------------------------------- Design A + demo overlay (TT-027 S3)

/**
 * What the parent can do with a material: server access first (ADR 0017 merge rule: the server wins), then
 * access that exists only through a local simulation (always labelled "Simulasi", never downloadable).
 */
enum class MaterialAccessKind { SERVER_OWNED, SERVER_SUBSCRIPTION, SERVER_ACCESS, SIMULATED_OWNED, SIMULATED_SUBSCRIPTION, NONE }

val MaterialAccessKind.isSimulated: Boolean
    get() = this == MaterialAccessKind.SIMULATED_OWNED || this == MaterialAccessKind.SIMULATED_SUBSCRIPTION

/** Server access can be opened with the existing downloader; simulated access never can. */
val MaterialAccessKind.canDownload: Boolean
    get() = this == MaterialAccessKind.SERVER_OWNED || this == MaterialAccessKind.SERVER_SUBSCRIPTION || this == MaterialAccessKind.SERVER_ACCESS

fun accessKind(m: Material, view: MaterialAccessView?): MaterialAccessKind = when (detailCta(m)) {
    DetailCta.OPEN_OWNED -> MaterialAccessKind.SERVER_OWNED
    DetailCta.OPEN_SUBSCRIPTION -> MaterialAccessKind.SERVER_SUBSCRIPTION
    DetailCta.OPEN_ACCESS -> MaterialAccessKind.SERVER_ACCESS
    else -> when {
        view?.isSimulated == true && view.owned -> MaterialAccessKind.SIMULATED_OWNED
        view?.isSimulated == true && view.viaSubscription -> MaterialAccessKind.SIMULATED_SUBSCRIPTION
        else -> MaterialAccessKind.NONE
    }
}

/** Short access tag on a marketplace row (text, never colour alone); null = no access. */
fun accessTagLabel(kind: MaterialAccessKind): UiText? = when (kind) {
    MaterialAccessKind.SERVER_OWNED, MaterialAccessKind.SIMULATED_OWNED -> UiText.res(R.string.access_tag_owned)
    MaterialAccessKind.SERVER_SUBSCRIPTION, MaterialAccessKind.SIMULATED_SUBSCRIPTION -> UiText.res(R.string.access_tag_subscription)
    MaterialAccessKind.SERVER_ACCESS -> UiText.res(R.string.access_tag_open)
    MaterialAccessKind.NONE -> null
}

/** "Indonesia" / "English" on compact rows. */
fun languageShort(code: String): UiText = when (code.lowercase()) {
    "id" -> UiText.res(R.string.language_short_id)
    "en" -> UiText.res(R.string.language_name_en)
    else -> UiText.raw(code.uppercase())
}

/** Second line of a marketplace row: "Bu Ani · Indonesia". */
fun materialRowMeta(m: Material): UiText = joinTexts(listOfNotNull(m.teacher?.name?.let { UiText.raw(it) }, languageShort(m.language)))

/** Parts joined with " · " (each resolved in the app language). */
fun joinTexts(parts: List<UiText>): UiText = when (parts.size) {
    0 -> UiText.raw("")
    1 -> parts[0]
    else -> UiText.Res(R.string.join_dot, listOf(parts.first(), joinTexts(parts.drop(1))))
}

/** "12 materi" from the server total (null while unknown). */
fun materialCountText(total: Int?): UiText? = total?.let { UiText.plural(R.plurals.material_count, it, it) }

enum class PurchaseKind { ONE_TIME, MONTHLY }

/** One way to get a material (A-07 "Cara mendapatkan"); [route] opens the checkout of that option. */
data class PurchaseOption(val kind: PurchaseKind, val title: UiText, val price: Long, val description: UiText, val route: String)

/** "Langganan Bulanan" for a plan named "Bulanan"; a name that already says "Langganan" is kept (server name). */
fun planDisplayName(p: Plan): UiText =
    if (p.name.contains("langganan", ignoreCase = true)) UiText.raw(p.name) else UiText.res(R.string.plan_display_name, p.name)

/**
 * Purchase options of a material without access: one-time purchase (price > 0) and the monthly plan only
 * (decision C1) when the material is subscription eligible. Prices come from the server.
 */
fun purchaseOptions(m: Material, monthlyPlan: Plan?): List<PurchaseOption> = buildList {
    if (m.price > 0) {
        add(PurchaseOption(PurchaseKind.ONE_TIME, UiText.res(R.string.purchase_one_time_title), m.price, UiText.res(R.string.purchase_one_time_desc), Routes.checkout("MATERIAL", m.id)))
    }
    if (m.subscriptionEligible && monthlyPlan != null && isMonthlyPlan(monthlyPlan) && monthlyPlan.price > 0) {
        add(
            PurchaseOption(
                PurchaseKind.MONTHLY, planDisplayName(monthlyPlan), monthlyPlan.price,
                UiText.res(R.string.plan_default_description, monthlyPlan.durationDays),
                Routes.checkout("SUBSCRIPTION", monthlyPlan.id),
            ),
        )
    }
}

// ---------------------------------------------------------------- Materi Saya (A-09)

const val LIBRARY_TAB_BOUGHT = 0
const val LIBRARY_TAB_SUBSCRIPTION = 1

enum class LibrarySort { RECENT, TITLE }

data class LibraryFilters(
    val tab: Int = LIBRARY_TAB_BOUGHT,
    /** `material_type` (PDF, VIDEO, …); null = all. */
    val type: String? = null,
    val sort: LibrarySort = LibrarySort.RECENT,
)

/** Purchased (server or simulated) items go to "Dibeli"; subscription access to "Langganan". */
fun libraryTab(item: MergedLibraryItem): Int =
    if (!item.isSimulated && item.item.source == "SUBSCRIPTION") LIBRARY_TAB_SUBSCRIPTION else LIBRARY_TAB_BOUGHT

/** Rows of the selected tab, filtered by type and sorted (pure). */
fun visibleLibrary(items: List<MergedLibraryItem>, f: LibraryFilters): List<MergedLibraryItem> {
    val rows = items.filter { libraryTab(it) == f.tab && (f.type == null || it.item.material.materialType.equals(f.type, ignoreCase = true)) }
    return when (f.sort) {
        LibrarySort.RECENT -> DemoFilters.sortByDate(rows, DateSort.NEWEST_FIRST) { parseInstant(it.item.grantedAt) }
        LibrarySort.TITLE -> rows.sortedBy { it.item.material.title.lowercase() }
    }
}

/** Material types present in one tab, in a stable order (for the type chips). */
fun libraryTypes(items: List<MergedLibraryItem>, tab: Int): List<String> =
    items.filter { libraryTab(it) == tab }.map { it.item.material.materialType.uppercase() }.distinct().sorted()
