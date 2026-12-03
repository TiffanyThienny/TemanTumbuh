package id.temantumbuh.app.data.demo

import androidx.room.withTransaction
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Debug-only [DemoStore] over [DemoDatabase]. Seeds the default child profiles once (and after [reset]). */
class RoomDemoStore(
    private val db: DemoDatabase,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) : DemoStore {
    private val dao = db.demoDao()
    private val _changes = MutableStateFlow(0L)
    override val changes: StateFlow<Long> = _changes

    private val seedLock = Mutex()
    @Volatile private var seedChecked = false

    private fun bump() { _changes.value = _changes.value + 1 }

    /** Seeds only when the database was never seeded (deleting every profile later does not reseed). */
    private suspend fun ready(): DemoDao {
        if (seedChecked) return dao
        seedLock.withLock {
            if (!seedChecked) {
                if (dao.meta(META_SEEDED) == null) db.withTransaction { seed() }
                seedChecked = true
            }
        }
        return dao
    }

    private suspend fun seed() {
        if (dao.children().isEmpty()) {
            DemoSeed.children(nowMillis()).forEach { dao.upsertChild(it.toEntity()) }
            dao.putMeta(DemoMetaEntity(META_SELECTED_CHILD, DemoSeed.DEFAULT_SELECTED_ID))
        }
        dao.putMeta(DemoMetaEntity(META_SEEDED, "1"))
    }

    override suspend fun orders() = ready().orders().map { it.toModel() }

    override suspend fun insertOrder(order: SimOrder, entitlement: SimEntitlement?) {
        ready()
        db.withTransaction {
            dao.insertOrder(order.toEntity())
            entitlement?.let { dao.upsertEntitlement(it.toEntity()) }
        }
        bump()
    }

    override suspend fun entitlements() = ready().entitlements().map { it.toModel() }

    override suspend fun bookings() = ready().bookings().map { it.toModel() }

    override suspend fun upsertBooking(booking: SimBooking, order: SimOrder?) {
        ready()
        db.withTransaction {
            order?.let { dao.insertOrder(it.toEntity()) }
            dao.upsertBooking(booking.toEntity())
        }
        bump()
    }

    override suspend fun overlays() = ready().overlays().map { it.toModel() }

    override suspend fun upsertOverlay(overlay: BookingOverlay) {
        ready().upsertOverlay(overlay.toEntity()); bump()
    }

    override suspend fun progress() = ready().progress().map { it.toModel() }

    override suspend fun upsertProgress(mark: ProgressMark) {
        ready().upsertProgress(mark.toEntity()); bump()
    }

    override suspend fun children() = ready().children().map { it.toModel() }

    override suspend fun upsertChild(child: ChildProfile) {
        ready().upsertChild(child.toEntity()); bump()
    }

    override suspend fun deleteChild(id: String) {
        ready()
        db.withTransaction {
            dao.deleteChild(id)
            dao.deleteProgressForChild(id)
            dao.unlinkBookingsFromChild(id)
            if (dao.meta(META_SELECTED_CHILD) == id) dao.putMeta(DemoMetaEntity(META_SELECTED_CHILD, null))
        }
        bump()
    }

    override suspend fun selectedChildId(): String? = ready().meta(META_SELECTED_CHILD)

    override suspend fun setSelectedChildId(id: String?) {
        ready().putMeta(DemoMetaEntity(META_SELECTED_CHILD, id)); bump()
    }

    override suspend fun reset() {
        seedLock.withLock {
            db.withTransaction {
                val owner = dao.meta(META_OWNER)
                clearAll()
                seed()
                owner?.let { dao.putMeta(DemoMetaEntity(META_OWNER, it)) }
            }
            seedChecked = true
        }
        bump()
    }

    override suspend fun ownerUserId(): String? = ready().meta(META_OWNER)

    override suspend fun resetForOwner(userId: String?) {
        seedLock.withLock {
            db.withTransaction {
                clearAll()
                seed()
                userId?.let { dao.putMeta(DemoMetaEntity(META_OWNER, it)) }
            }
            seedChecked = true
        }
        bump()
    }

    private suspend fun clearAll() {
        dao.clearOrders()
        dao.clearEntitlements()
        dao.clearBookings()
        dao.clearOverlays()
        dao.clearProgress()
        dao.clearChildren()
        dao.clearMeta()
    }

    private companion object {
        const val META_SEEDED = "seeded"
        const val META_SELECTED_CHILD = "selected_child_id"
        const val META_OWNER = "owner_user_id"
    }
}

/** Default local child profiles, created on first run and after a reset (ADR 0007 data only). */
object DemoSeed {
    const val DEFAULT_SELECTED_ID = "seed-nara"

    fun children(nowMillis: Long): List<ChildProfile> = listOf(
        ChildProfile(
            id = "seed-nara",
            nickname = "Nara",
            birthYear = 2021,
            learningNeeds = listOf("Mengenal huruf", "Berhitung 1 sampai 10"),
            createdAtMillis = nowMillis,
        ),
        ChildProfile(
            id = "seed-bima",
            nickname = "Bima",
            birthYear = 2023,
            learningNeeds = listOf("Kosakata benda sehari-hari", "Melatih fokus singkat"),
            createdAtMillis = nowMillis + 1,
        ),
    )
}
