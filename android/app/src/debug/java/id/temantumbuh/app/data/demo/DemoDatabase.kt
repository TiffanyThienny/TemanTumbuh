package id.temantumbuh.app.data.demo

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase

/*
 * Debug-only Room database `temantumbuh_demo.db` (ADR 0017). Separate from AppDatabase (`temantumbuh.db`):
 * it is never the learning cache and never holds tokens. Destructive migration is fine for demo data.
 */

@Entity(tableName = "sim_orders")
data class SimOrderEntity(
    @PrimaryKey val code: String,
    val type: String,
    val itemId: String,
    val itemTitle: String,
    val amount: Long,
    val status: String,
    val createdAtMillis: Long,
    val validFromMillis: Long?,
    val validUntilMillis: Long?,
)

@Entity(tableName = "sim_entitlements")
data class SimEntitlementEntity(
    @PrimaryKey val materialId: String,
    val orderCode: String,
    val title: String,
    val teacherId: String?,
    val teacherName: String?,
    val coverUrl: String?,
    val materialType: String,
    val grantedAtMillis: Long,
)

@Entity(tableName = "sim_bookings")
data class SimBookingEntity(
    @PrimaryKey val id: String,
    val teacherId: String,
    val teacherName: String,
    val teacherPhotoUrl: String?,
    val serviceId: String,
    val serviceTitle: String,
    val durationMinutes: Int,
    val price: Long,
    val startAt: String,
    val endAt: String,
    val status: String,
    val rescheduledFrom: String?,
    val note: String?,
    val cancelReason: String?,
    val childProfileId: String?,
    val orderCode: String?,
    val createdAtMillis: Long,
)

@Entity(tableName = "booking_overlays")
data class BookingOverlayEntity(
    @PrimaryKey val serverBookingId: String,
    val cancelled: Boolean,
    val startAt: String?,
    val endAt: String?,
    val rescheduledFrom: String?,
    val reason: String?,
    val updatedAtMillis: Long,
)

/** [childKey] is the child profile id, or "" when the mark is not linked to a profile. */
@Entity(tableName = "learning_progress", primaryKeys = ["childKey", "categoryCode", "contentKey"])
data class ProgressMarkEntity(
    val childKey: String,
    val categoryCode: String,
    val contentKey: String,
    val status: String,
    val updatedAtMillis: Long,
)

/** ADR 0007 data only: nickname, birth year, learning needs (newline-separated). No photo, no date of birth. */
@Entity(tableName = "child_profiles")
data class ChildProfileEntity(
    @PrimaryKey val id: String,
    val nickname: String,
    val birthYear: Int,
    val learningNeeds: String,
    val createdAtMillis: Long,
)

@Entity(tableName = "demo_meta")
data class DemoMetaEntity(@PrimaryKey val key: String, val value: String?)

@Dao
interface DemoDao {
    @Query("SELECT * FROM sim_orders ORDER BY createdAtMillis DESC")
    suspend fun orders(): List<SimOrderEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertOrder(order: SimOrderEntity)

    @Query("SELECT * FROM sim_entitlements ORDER BY grantedAtMillis DESC")
    suspend fun entitlements(): List<SimEntitlementEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEntitlement(entitlement: SimEntitlementEntity)

    @Query("SELECT * FROM sim_bookings ORDER BY startAt")
    suspend fun bookings(): List<SimBookingEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBooking(booking: SimBookingEntity)

    @Query("UPDATE sim_bookings SET childProfileId = NULL WHERE childProfileId = :childId")
    suspend fun unlinkBookingsFromChild(childId: String)

    @Query("SELECT * FROM booking_overlays")
    suspend fun overlays(): List<BookingOverlayEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOverlay(overlay: BookingOverlayEntity)

    @Query("SELECT * FROM learning_progress ORDER BY updatedAtMillis DESC")
    suspend fun progress(): List<ProgressMarkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProgress(mark: ProgressMarkEntity)

    @Query("DELETE FROM learning_progress WHERE childKey = :childId")
    suspend fun deleteProgressForChild(childId: String)

    @Query("SELECT * FROM child_profiles ORDER BY createdAtMillis")
    suspend fun children(): List<ChildProfileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChild(child: ChildProfileEntity)

    @Query("DELETE FROM child_profiles WHERE id = :id")
    suspend fun deleteChild(id: String)

    @Query("SELECT value FROM demo_meta WHERE `key` = :key")
    suspend fun meta(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putMeta(meta: DemoMetaEntity)

    @Query("DELETE FROM sim_orders") suspend fun clearOrders()
    @Query("DELETE FROM sim_entitlements") suspend fun clearEntitlements()
    @Query("DELETE FROM sim_bookings") suspend fun clearBookings()
    @Query("DELETE FROM booking_overlays") suspend fun clearOverlays()
    @Query("DELETE FROM learning_progress") suspend fun clearProgress()
    @Query("DELETE FROM child_profiles") suspend fun clearChildren()
    @Query("DELETE FROM demo_meta") suspend fun clearMeta()
}

@Database(
    entities = [
        SimOrderEntity::class,
        SimEntitlementEntity::class,
        SimBookingEntity::class,
        BookingOverlayEntity::class,
        ProgressMarkEntity::class,
        ChildProfileEntity::class,
        DemoMetaEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class DemoDatabase : RoomDatabase() {
    abstract fun demoDao(): DemoDao

    companion object {
        const val NAME = "temantumbuh_demo.db"
    }
}

// ---- Mapping ----

internal fun SimOrder.toEntity() = SimOrderEntity(
    code, type.name, itemId, itemTitle, amount, status, createdAtMillis, validFromMillis, validUntilMillis,
)

internal fun SimOrderEntity.toModel() = SimOrder(
    code = code,
    type = runCatching { SimOrderType.valueOf(type) }.getOrDefault(SimOrderType.MATERIAL),
    itemId = itemId,
    itemTitle = itemTitle,
    amount = amount,
    status = status,
    createdAtMillis = createdAtMillis,
    validFromMillis = validFromMillis,
    validUntilMillis = validUntilMillis,
)

internal fun SimEntitlement.toEntity() = SimEntitlementEntity(
    materialId, orderCode, title, teacherId, teacherName, coverUrl, materialType, grantedAtMillis,
)

internal fun SimEntitlementEntity.toModel() = SimEntitlement(
    materialId, orderCode, title, teacherId, teacherName, coverUrl, materialType, grantedAtMillis,
)

internal fun SimBooking.toEntity() = SimBookingEntity(
    id, teacherId, teacherName, teacherPhotoUrl, serviceId, serviceTitle, durationMinutes, price, startAt, endAt,
    status, rescheduledFrom, note, cancelReason, childProfileId, orderCode, createdAtMillis,
)

internal fun SimBookingEntity.toModel() = SimBooking(
    id, teacherId, teacherName, teacherPhotoUrl, serviceId, serviceTitle, durationMinutes, price, startAt, endAt,
    status, rescheduledFrom, note, cancelReason, childProfileId, orderCode, createdAtMillis,
)

internal fun BookingOverlay.toEntity() = BookingOverlayEntity(
    serverBookingId, cancelled, startAt, endAt, rescheduledFrom, reason, updatedAtMillis,
)

internal fun BookingOverlayEntity.toModel() = BookingOverlay(
    serverBookingId, cancelled, startAt, endAt, rescheduledFrom, reason, updatedAtMillis,
)

internal fun ProgressMark.toEntity() = ProgressMarkEntity(
    childProfileId.orEmpty(), categoryCode, contentKey, status.name, updatedAtMillis,
)

internal fun ProgressMarkEntity.toModel() = ProgressMark(
    childProfileId = childKey.ifEmpty { null },
    categoryCode = categoryCode,
    contentKey = contentKey,
    status = runCatching { ProgressStatus.valueOf(status) }.getOrDefault(ProgressStatus.IN_PROGRESS),
    updatedAtMillis = updatedAtMillis,
)

internal fun ChildProfile.toEntity() = ChildProfileEntity(
    id, nickname, birthYear, ChildProfileRules.normalizeNeeds(learningNeeds).joinToString("\n"), createdAtMillis,
)

internal fun ChildProfileEntity.toModel() = ChildProfile(
    id = id,
    nickname = nickname,
    birthYear = birthYear,
    learningNeeds = learningNeeds.split('\n').map { it.trim() }.filter { it.isNotEmpty() },
    createdAtMillis = createdAtMillis,
)
