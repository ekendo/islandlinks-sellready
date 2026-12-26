package com.yournerds.sellready.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

@Dao
interface PortableDao {
    @Query("SELECT * FROM sale_events ORDER BY recordedAt, id")
    suspend fun sales(): List<SaleEvent>
    @Query("SELECT * FROM catalog_items ORDER BY id")
    suspend fun items(): List<CatalogItemEntity>
    @Query("SELECT * FROM inventory_ledger ORDER BY occurredAt, id")
    suspend fun ledger(): List<InventoryLedgerEntryEntity>
    @Query("SELECT * FROM media_assets ORDER BY itemId, position")
    suspend fun media(): List<MediaAsset>
    @Query("SELECT * FROM localized_content ORDER BY id")
    suspend fun content(): List<LocalizedContent>
    @Query("SELECT * FROM channel_drafts ORDER BY id")
    suspend fun channels(): List<ChannelDraft>
    @Insert suspend fun insertContent(rows: List<LocalizedContent>)
    @Insert suspend fun insertChannels(rows: List<ChannelDraft>)
}
