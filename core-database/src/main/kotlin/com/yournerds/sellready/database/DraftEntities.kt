package com.yournerds.sellready.database

import androidx.room.*

@Entity(
    tableName = "localized_content",
    foreignKeys = [ForeignKey(entity = CatalogItemEntity::class, parentColumns = ["id"], childColumns = ["itemId"])],
    indices = [Index(value = ["itemId", "locale"], unique = true)],
)
data class LocalizedContent(
    @PrimaryKey val id: String,
    val itemId: String,
    val locale: String,
    val title: String,
    val description: String,
    val revision: Long,
)

@Entity(
    tableName = "channel_drafts",
    foreignKeys = [ForeignKey(entity = LocalizedContent::class, parentColumns = ["id"], childColumns = ["contentId"])],
    indices = [Index(value = ["contentId", "channel"], unique = true)],
)
data class ChannelDraft(
    @PrimaryKey val id: String,
    val contentId: String,
    val channel: String,
    val title: String,
    val description: String,
    val revision: Long,
    val marketplaceSite: String? = null,
    val snapshotPrice: Long? = null,
    val snapshotCurrency: String? = null,
    val snapshotQuantity: Int? = null,
    val snapshotMedia: String? = null,
)

@Dao
interface DraftDao {
    @Query("SELECT d.* FROM channel_drafts d JOIN localized_content c ON d.contentId = c.id WHERE c.itemId = :id")
    suspend fun forItem(id: String): List<ChannelDraft>

    @Query("SELECT * FROM localized_content WHERE itemId = :itemId AND locale = :locale")
    suspend fun content(itemId: String, locale: String): LocalizedContent?

    @Query("SELECT * FROM channel_drafts WHERE contentId = :id AND channel = :channel")
    suspend fun projection(id: String, channel: String): ChannelDraft?

    @Upsert suspend fun save(content: LocalizedContent)
    @Upsert suspend fun save(projection: ChannelDraft)
}
