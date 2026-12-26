package com.yournerds.sellready.database

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

// Each event stores the complete settlement after the change. Only the current
// tip contributes to totals. A financial-only event has no inventory movement.
@Entity(
    tableName = "sale_events",
    foreignKeys = [
        ForeignKey(entity = CatalogItemEntity::class, parentColumns = ["id"], childColumns = ["itemId"]),
        ForeignKey(entity = SaleEvent::class, parentColumns = ["id"], childColumns = ["previousId"]),
        ForeignKey(entity = InventoryLedgerEntryEntity::class, parentColumns = ["id"], childColumns = ["movementId"]),
    ],
    indices = [
        Index(value = ["itemId", "saleKey"], unique = true),
        Index(value = ["previousId"], unique = true),
        Index(value = ["movementId"], unique = true),
        Index(value = ["saleId", "recordedAt"], unique = true),
    ],
)
data class SaleEvent(
    @PrimaryKey val id: String,
    val saleId: String,
    val itemId: String,
    val previousId: String?,
    val movementId: String?,
    val saleKey: String?,
    val kind: String,
    val recordedAt: Long,
    val marketplace: String,
    val reference: String,
    val saleDate: String,
    val currency: String,
    val quantity: Int,
    val returned: Int,
    val grossMinor: Long,
    val feeMinor: Long,
    val shippingMinor: Long,
    val refundedMinor: Long,
    val unitCostMinor: Long?,
    val reason: String,
)

@Dao
interface SalesDao {
    @Insert suspend fun append(event: SaleEvent)

    @Query("SELECT * FROM sale_events ORDER BY recordedAt, id")
    suspend fun all(): List<SaleEvent>

    @Query("SELECT * FROM sale_events WHERE saleId = :saleId ORDER BY recordedAt")
    suspend fun chain(saleId: String): List<SaleEvent>

    @Query("SELECT EXISTS(SELECT 1 FROM sale_events WHERE itemId = :item AND saleKey = :key)")
    suspend fun contains(item: String, key: String): Boolean

    @Query("SELECT s.*, c.name AS itemName, c.sku AS sku FROM sale_events s JOIN catalog_items c ON c.id=s.itemId ORDER BY s.recordedAt DESC, s.id")
    fun history(): Flow<List<SaleRow>>
}

data class SaleRow(@androidx.room.Embedded val event: SaleEvent, val itemName: String, val sku: String)
