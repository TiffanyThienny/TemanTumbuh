package id.temantumbuh.app.data.repository

import id.temantumbuh.app.data.api.AccountApi
import id.temantumbuh.app.data.api.CatalogApi
import id.temantumbuh.app.data.api.CommerceApi
import id.temantumbuh.app.data.api.ConsultationApi
import id.temantumbuh.app.data.api.NotificationApi
import id.temantumbuh.app.data.api.apiCall
import id.temantumbuh.app.data.api.requireSuccess
import id.temantumbuh.app.domain.model.*

/** Thin wrappers over the contract. Business rules (prices, entitlements, status) are enforced server-side. */

data class Page<T>(val items: List<T>, val page: Int, val total: Int, val pageSize: Int) {
    val hasMore: Boolean get() = page * pageSize < total
}

class CatalogRepository(private val api: CatalogApi) {
    suspend fun marketplaceCategories() = apiCall { api.categories("MARKETPLACE").data }

    /**
     * `GET /materials`. [subscriptionEligible] is sent only when true and the prices only when > 0
     * (the server treats 0 / missing as "no bound"); the server filters and sorts.
     */
    suspend fun materials(
        q: String?,
        categoryId: String?,
        sort: String?,
        page: Int,
        featured: Boolean? = null,
        teacherId: String? = null,
        subscriptionEligible: Boolean = false,
        minPrice: Long? = null,
        maxPrice: Long? = null,
    ) = apiCall {
        val env = api.materials(
            q = q?.takeIf { it.isNotBlank() },
            categoryId = categoryId,
            sort = sort,
            featured = featured,
            page = page,
            pageSize = PAGE_SIZE,
            teacherId = teacherId?.takeIf { it.isNotBlank() },
            subscriptionEligible = if (subscriptionEligible) true else null,
            minPrice = minPrice?.takeIf { it > 0 },
            maxPrice = maxPrice?.takeIf { it > 0 },
        )
        Page(env.data, env.meta?.page ?: page, env.meta?.total ?: env.data.size, env.meta?.pageSize ?: PAGE_SIZE)
    }

    suspend fun material(id: String) = apiCall { api.material(id).data }
    /** `GET /teachers`; [expertise] is sent only when not blank (server-side filter, `docs/api/api.md`). */
    suspend fun teachers(q: String?, page: Int = 1, expertise: String? = null) = apiCall {
        val env = api.teachers(q?.takeIf { it.isNotBlank() }, expertise?.takeIf { it.isNotBlank() }, page, PAGE_SIZE)
        Page(env.data, env.meta?.page ?: page, env.meta?.total ?: env.data.size, env.meta?.pageSize ?: PAGE_SIZE)
    }
    suspend fun teacher(id: String) = apiCall { api.teacher(id).data }
    suspend fun teacherReviews(id: String) = apiCall { api.teacherReviews(id).data }
    suspend fun slots(teacherId: String, serviceId: String, fromDate: String, days: Int) =
        apiCall { api.slots(teacherId, serviceId, fromDate, days).data }
    suspend fun plans() = apiCall { api.plans().data.filter { it.isActive } }

    companion object { const val PAGE_SIZE = 20 }
}

class CommerceRepository(private val api: CommerceApi) {
    suspend fun createOrder(request: CreateOrderRequest) = apiCall { api.createOrder(request).data }
    suspend fun order(id: String) = apiCall { api.order(id).data }
    suspend fun refreshStatus(id: String) = apiCall { api.refreshStatus(id).data }
    suspend fun cancelOrder(id: String) = apiCall { api.cancelOrder(id).data }
    suspend fun requestRefund(id: String, reason: String) = apiCall { api.requestRefund(id, ReasonRequest(reason)).data }
    suspend fun myOrders(type: String? = null) = apiCall { api.myOrders(type = type).data }
    suspend fun library() = apiCall { api.library().data }
    suspend fun currentSubscription() = apiCall { api.currentSubscription().data }
    suspend fun subscriptions() = apiCall { api.subscriptions().data }
    suspend fun access() = apiCall { api.access().data }
    suspend fun startAiTrial() = apiCall { api.startAiTrial().data }
}

class ConsultationRepository(private val api: ConsultationApi) {
    suspend fun createBooking(serviceId: String, startAt: String, note: String?) =
        apiCall { api.createBooking(CreateBookingRequest(serviceId, startAt, note?.takeIf { it.isNotBlank() })).data }
    suspend fun myBookings(scope: String) = apiCall { api.myBookings(scope = scope).data }
    suspend fun booking(id: String) = apiCall { api.booking(id).data }
    suspend fun cancel(id: String, reason: String) = apiCall { api.cancel(id, ReasonRequest(reason)).data }
    suspend fun reschedule(id: String, startAt: String) = apiCall { api.reschedule(id, RescheduleRequest(startAt)).data }
    suspend fun review(id: String, rating: Int, comment: String?) =
        apiCall { api.review(id, ReviewRequest(rating, comment?.takeIf { it.isNotBlank() })).data }
}

class NotificationRepository(private val api: NotificationApi) {
    private val _unread = kotlinx.coroutines.flow.MutableStateFlow(0)
    /** Unread count for the bell badge (TT-040): set by the server count, lowered at once by each read. */
    val unread: kotlinx.coroutines.flow.StateFlow<Int> = _unread

    suspend fun list() = apiCall { api.list().data }
    suspend fun unreadCount() = apiCall { api.unreadCount().data.count }.onSuccess { _unread.value = it }
    suspend fun markRead(id: String) = apiCall { api.markRead(id).requireSuccess() }
        .onSuccess { _unread.value = (_unread.value - 1).coerceAtLeast(0) }
    suspend fun markAllRead() = apiCall { api.markAllRead().data.updated }.onSuccess { _unread.value = 0 }
    suspend fun preferences() = apiCall { api.preferences().data.items }
    suspend fun updatePreferences(items: List<NotificationPreference>) =
        apiCall { api.updatePreferences(UpdatePreferencesRequest(items)).data.items }
}

class AccountRepository(private val api: AccountApi) {
    suspend fun update(name: String?, phone: String?, language: String?) =
        apiCall { api.updateMe(UpdateMeRequest(name, phone, language)).data.user }
    suspend fun changePassword(current: String, new: String) =
        apiCall { api.changePassword(ChangePasswordRequest(current, new)).requireSuccess() }
}
