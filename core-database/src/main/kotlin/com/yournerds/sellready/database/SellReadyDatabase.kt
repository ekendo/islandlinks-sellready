package com.yournerds.sellready.database

import com.yournerds.sellready.domain.Photo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "catalog_items", indices = [Index(value = ["normalizedSku"], unique = true)])
data class CatalogItemEntity(
    @PrimaryKey val id: String,
    val sku: String,
    val normalizedSku: String,
    val name: String,
    val condition: String,
    val notes: String,
    val currency: String,
    val acquisitionMinor: Long?,
    val targetMinor: Long?,
    val rateBasisPoints: Int,
    val fixedFeeMinor: Long,
    val buyerShippingMinor: Long,
    val shippingCostMinor: Long,
    val otherCostMinor: Long,
    val updatedAt: Long,
    val archived: Boolean,
    val barcode: String?,
    val specifications: String? = null,
)

@Entity(
    tableName = "inventory_ledger",
    foreignKeys = [
        ForeignKey(entity = CatalogItemEntity::class, parentColumns = ["id"], childColumns = ["itemId"]),
        ForeignKey(entity = InventoryLedgerEntryEntity::class, parentColumns = ["id"], childColumns = ["correctsEntryId"]),
    ],
    indices = [Index(value = ["itemId", "occurredAt"]), Index(value = ["correctsEntryId"], unique = true)],
)
data class InventoryLedgerEntryEntity(
    @PrimaryKey val id: String,
    val itemId: String,
    val occurredAt: Long,
    val kind: String,
    val quantityDelta: Int,
    val reason: String,
    val correctsEntryId: String? = null,
    val actualNetMinor: Long? = null,
    val actualNetCurrency: String? = null,
)

@Entity(
    tableName = "media_assets",
    foreignKeys = [ForeignKey(entity = CatalogItemEntity::class, parentColumns = ["id"], childColumns = ["itemId"])],
    indices = [Index(value = ["itemId", "position"], unique = true), Index(value = ["sha256"])],
)
data class MediaAsset(
    @PrimaryKey val id: String,
    val itemId: String,
    val position: Int,
    val sourceSha256: String,
    val sha256: String?,
    val mimeType: String?,
    val byteLength: Long,
    val width: Int,
    val height: Int,
    val hasOriginal: Boolean,
) {
    fun photo() = Photo(id, sourceSha256, sha256, byteLength, width, height, hasOriginal)
}

fun Photo.asset(itemId: String, position: Int) = MediaAsset(
    id, itemId, position, sourceSha256, sha256, sha256?.let { "image/jpeg" }, byteLength, width, height, hasOriginal,
)

data class CatalogRow(
    @Embedded val item: CatalogItemEntity,
    val quantity: Long,
    @androidx.room.Relation(parentColumn = "id", entityColumn = "itemId")
    val assets: List<MediaAsset>,
)

private const val SELECT_WITH_STOCK =
    "SELECT item.*, COALESCE((SELECT SUM(quantityDelta) FROM inventory_ledger WHERE itemId = item.id), 0) AS quantity " +
        "FROM catalog_items AS item"

@Dao
interface CatalogDao {
    @androidx.room.Transaction
    @Query("$SELECT_WITH_STOCK WHERE item.archived = 0 ORDER BY item.name COLLATE NOCASE, item.id")
    fun observeActive(): Flow<List<CatalogRow>>

    @androidx.room.Transaction
    @Query("$SELECT_WITH_STOCK WHERE item.id = :id")
    suspend fun find(id: String): CatalogRow?

    @Query("SELECT id FROM catalog_items WHERE normalizedSku = :normalized LIMIT 1")
    suspend fun findSku(normalized: String): String?

    @Insert suspend fun insertAssets(assets: List<MediaAsset>)
    @Query("DELETE FROM media_assets WHERE itemId = :id")
    suspend fun clearAssets(id: String)
    @Query("SELECT COUNT(*) FROM media_assets WHERE sha256 = :hash")
    suspend fun referencesTo(hash: String): Int

    @Insert suspend fun insert(item: CatalogItemEntity)
    @Update suspend fun update(item: CatalogItemEntity)
    @Insert suspend fun append(entry: InventoryLedgerEntryEntity)

    @Query("SELECT MAX(occurredAt) FROM inventory_ledger WHERE itemId = :id")
    suspend fun latestMovement(id: String): Long?

    @Query("SELECT * FROM inventory_ledger WHERE itemId = :id ORDER BY occurredAt, id")
    suspend fun history(id: String): List<InventoryLedgerEntryEntity>
}

@Database(entities = [CatalogItemEntity::class, InventoryLedgerEntryEntity::class, MediaAsset::class, LocalizedContent::class, ChannelDraft::class, SaleEvent::class], version = 6, autoMigrations = [androidx.room.AutoMigration(from = 1, to = 2), androidx.room.AutoMigration(from = 3, to = 4), androidx.room.AutoMigration(from = 4, to = 5), androidx.room.AutoMigration(from = 5, to = 6)], exportSchema = true)
abstract class SellReadyDatabase : RoomDatabase() {
    abstract fun catalog(): CatalogDao
    abstract fun drafts(): DraftDao
    abstract fun portable(): PortableDao
    abstract fun sales(): SalesDao

    companion object {
        const val FILE_NAME = "sellready-catalog.db"
    }
}
