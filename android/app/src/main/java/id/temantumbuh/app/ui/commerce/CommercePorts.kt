package id.temantumbuh.app.ui.commerce

import id.temantumbuh.app.AppContainer
import id.temantumbuh.app.data.demo.Hybrid
import id.temantumbuh.app.data.demo.MaterialAccessView
import id.temantumbuh.app.data.demo.MergedLibraryItem
import id.temantumbuh.app.data.demo.MergedOrder
import id.temantumbuh.app.data.demo.MergedSubscription
import id.temantumbuh.app.domain.model.AccessInfo
import id.temantumbuh.app.domain.model.Material
import id.temantumbuh.app.domain.model.Plan
import id.temantumbuh.app.domain.model.Subscription

/**
 * Narrow port of the Toko screens (TT-027 S3) over the existing repositories and the ADR 0017 hybrid layer,
 * so the ViewModels are unit-testable with a fake. Reads are GETs; the simulate* calls stay on the device.
 * With demo mode off, the hybrid reads pass the server data through unchanged and simulate* fail.
 */
interface CommercePort {
    /** True only in a debug build with demo mode on (ADR 0017). */
    val demoEnabled: Boolean

    suspend fun material(id: String): Result<Material>
    /** Active plans from the server (all durations; the UI keeps the monthly ones, decision C1). */
    suspend fun plans(): Result<List<Plan>>
    suspend fun accessFor(material: Material): MaterialAccessView
    suspend fun accessFor(materials: List<Material>): Map<String, MaterialAccessView>
    suspend fun orders(): Hybrid<MergedOrder>
    suspend fun library(): Hybrid<MergedLibraryItem>
    suspend fun currentSubscription(): Result<MergedSubscription?>
    suspend fun subscriptionHistory(): Result<List<Subscription>>
    suspend fun simulatePurchase(material: Material): Result<MergedOrder>
    suspend fun simulateSubscription(plan: Plan): Result<MergedOrder>
    /** What the plans and the AI trial open (TT-040); fakes may leave it unset. */
    suspend fun access(): Result<AccessInfo> = Result.failure(UnsupportedOperationException("access"))
}

class ContainerCommercePort(private val c: AppContainer) : CommercePort {
    override val demoEnabled: Boolean get() = c.demo.enabled
    override suspend fun material(id: String) = c.catalogRepository.material(id)
    override suspend fun plans() = c.catalogRepository.plans()
    override suspend fun accessFor(material: Material) = c.demo.commerce.accessFor(material)
    override suspend fun accessFor(materials: List<Material>) = c.demo.commerce.accessFor(materials)
    override suspend fun orders() = c.demo.commerce.orders()
    override suspend fun library() = c.demo.library.items()
    override suspend fun currentSubscription() = c.demo.commerce.currentSubscription()
    override suspend fun subscriptionHistory() = c.commerceRepository.subscriptions()
    override suspend fun simulatePurchase(material: Material) = c.demo.commerce.simulatePurchase(material)
    override suspend fun simulateSubscription(plan: Plan) = c.demo.commerce.simulateSubscription(plan)
    override suspend fun access() = c.planAccess.refresh()
}
