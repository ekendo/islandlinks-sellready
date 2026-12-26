package com.yournerds.sellready.database

import android.content.Context
import com.yournerds.sellready.domain.*
import androidx.room.Room
import androidx.room.withTransaction
import com.yournerds.sellready.domain.CatalogFailure
import com.yournerds.sellready.domain.CatalogItem
import com.yournerds.sellready.domain.CatalogRecord
import com.yournerds.sellready.domain.CatalogRejected
import com.yournerds.sellready.domain.CatalogRepository
import com.yournerds.sellready.domain.CurrencyUnit
import com.yournerds.sellready.domain.InventoryLedgerEntry
import com.yournerds.sellready.domain.ItemDraft
import com.yournerds.sellready.domain.ItemRevision
import com.yournerds.sellready.domain.LedgerKind
import com.yournerds.sellready.domain.PricingInputs
import com.yournerds.sellready.domain.normalizedSku
import com.yournerds.sellready.domain.validate
import com.yournerds.sellready.domain.Photo
import java.util.UUID
import kotlinx.coroutines.flow.map

class RoomCatalogRepository(
    private val database: SellReadyDatabase,
    private val store: PhotoStore,
    private val clock: () -> Long = System::currentTimeMillis,
) : CatalogRepository {
    private val dao = database.catalog()
    val portability = Portability(database, store.root)
    val sales = Sales(database, clock)
    private val drafts = database.drafts()

    override suspend fun loadDraft(key: DraftKey): SavedDraft? = database.withTransaction {
        val base = drafts.content(key.itemId, key.locale) ?: return@withTransaction null
        if (key.channel == Channel.COMMON) {
            SavedDraft(key, base.id, base.revision, ListingText(base.title, base.description))
        } else {
            drafts.projection(base.id, key.channel.name)?.let {
                SavedDraft(key, it.id, it.revision, ListingText(it.title, it.description))
            }
        }
    }

    override suspend fun saveDraft(editor: DraftEditor, itemRevision: Long): SavedDraft = database.withTransaction {
        val key = editor.key
        val text = editor.text
        require(text.valid)
        requireCurrent(ItemRevision(key.itemId, itemRevision))
        val previous = loadDraft(key)
        if (previous != editor.saved) reject(CatalogFailure.STALE_ITEM)
        val id = previous?.id ?: UUID.randomUUID().toString()
        val revision = (previous?.revision ?: 0L) + 1
        if (key.channel == Channel.COMMON) {
            drafts.save(LocalizedContent(id, key.itemId, key.locale, text.title, text.description, revision))
        } else {
            val base = drafts.content(key.itemId, key.locale) ?: reject(CatalogFailure.INVALID_ITEM)
            val old = drafts.projection(base.id, key.channel.name)
            drafts.save(old?.copy(title = text.title, description = text.description, revision = revision)
                ?: ChannelDraft(id, base.id, key.channel.name, text.title, text.description, revision))
        }
        SavedDraft(key, id, revision, text)
    }


    companion object {
        fun open(context: Context): RoomCatalogRepository {
            val store = PhotoStore(context.filesDir.resolve("photos"))
            return RoomCatalogRepository(
                Room.databaseBuilder(context.applicationContext, SellReadyDatabase::class.java, SellReadyDatabase.FILE_NAME)
                    .addMigrations(MediaMigration(store))
                    .build(),
                store,
            )
        }
    }

    override fun observeActive() = dao.observeActive().map { rows -> rows.map { it.record() } }

    override suspend fun find(id: String) = dao.find(id)?.record()

    override suspend fun save(draft: ItemDraft, revision: ItemRevision?): CatalogRecord {
        draft.validate()
        val removed = mutableListOf<Photo>()
        val saved = database.withTransaction {
            val previous = revision?.let { requireCurrent(it) }
            val id = previous?.item?.id ?: UUID.randomUUID().toString()
            val normalized = normalizedSku(draft.sku)
            if (dao.findSku(normalized)?.let { it != id } == true) reject(CatalogFailure.DUPLICATE_SKU)
            val price = draft.pricing
            val item = CatalogItemEntity(
                id, draft.sku.trim(), normalized, draft.name.trim(), draft.condition.trim(), draft.notes.trim(),
                price.currency.code, price.acquisitionMinor, price.targetMinor, price.rateBasisPoints,
                price.fixedFeeMinor, price.buyerShippingMinor, price.shippingCostMinor, price.otherCostMinor,
                nextRevision(previous?.item), archived = false,
                draft.barcode.trim().ifEmpty { null },
                draft.specifications.trim().ifEmpty { null },
            )
            if (previous == null) dao.insert(item) else dao.update(item)
            val delta = draft.quantity - (previous?.quantity?.toInt() ?: 0)
            if (delta != 0) {
                val kind = if (previous == null) LedgerKind.OPENING else LedgerKind.ADJUSTMENT
                val reason = if (previous == null) "initial_quantity" else "edit_quantity"
                append(id, kind, delta, reason)
            }
            val old = previous?.assets.orEmpty().map { it.photo() }
            removed.addAll(old - draft.photos.toSet())
            for (photo in draft.photos - old.toSet()) {
                require(old.none { it.id == photo.id })
                store.install(photo)
            }
            if (removed.isNotEmpty()) {
                val retained = draft.photos.map { it.id }.toSet()
                for (snapshot in drafts.forItem(id)) {
                    val refs = snapshot.snapshotMedia ?: continue
                    drafts.save(snapshot.copy(snapshotMedia = refs.split(',').filter { it in retained }.joinToString(",")))
                }
            }
            dao.clearAssets(id)
            dao.insertAssets(draft.photos.mapIndexed { index, photo -> photo.asset(id, index) })
            requireNotNull(dao.find(id)).record()
        }
        // Files remain available until the replacement rows commit. Serialize cleanup
        // with writers so another item's shared JPEG cannot disappear during a save.
        if (removed.isNotEmpty()) {
            database.withTransaction {
                for (photo in removed) {
                    val unused = photo.sha256?.let { dao.referencesTo(it) == 0 } ?: false
                    store.remove(photo, unused)
                }
            }
        }
        return saved
    }

    override suspend fun adjustStock(id: String, delta: Int, reason: String) {
        if (delta == 0 || reason.isBlank() || reason.length > 500) reject(CatalogFailure.INVALID_ITEM)
        database.withTransaction {
            val existing = dao.find(id)?.takeUnless { it.item.archived } ?: reject(CatalogFailure.STALE_ITEM)
            val next = existing.quantity + delta
            if (next < 0) reject(CatalogFailure.NEGATIVE_STOCK)
            if (next > Int.MAX_VALUE) reject(CatalogFailure.STOCK_LIMIT)
            append(id, LedgerKind.ADJUSTMENT, delta, reason.trim())
            dao.update(existing.item.copy(updatedAt = nextRevision(existing.item)))
        }
    }

    override suspend fun archive(revision: ItemRevision) {
        database.withTransaction {
            val existing = requireCurrent(revision)
            dao.update(existing.item.copy(archived = true, updatedAt = nextRevision(existing.item)))
        }
    }

    override suspend fun history(id: String) = dao.history(id).map {
        InventoryLedgerEntry(
            it.id, it.itemId, it.occurredAt, LedgerKind.valueOf(it.kind), it.quantityDelta, it.reason,
            it.correctsEntryId, it.actualNetMinor, it.actualNetCurrency?.let(CurrencyUnit::valueOf),
        )
    }

    private suspend fun requireCurrent(revision: ItemRevision): CatalogRow {
        val existing = dao.find(revision.id) ?: reject(CatalogFailure.STALE_ITEM)
        if (existing.item.archived || existing.item.updatedAt != revision.updatedAt) {
            reject(CatalogFailure.STALE_ITEM)
        }
        return existing
    }

    private suspend fun append(id: String, kind: LedgerKind, delta: Int, reason: String) {
        val time = maxOf(clock(), (dao.latestMovement(id) ?: -1) + 1)
        dao.append(InventoryLedgerEntryEntity(UUID.randomUUID().toString(), id, time, kind.name, delta, reason))
    }

    private fun nextRevision(item: CatalogItemEntity?) = maxOf(clock(), (item?.updatedAt ?: -1) + 1)
}

private fun reject(reason: CatalogFailure): Nothing = throw CatalogRejected(reason)

private fun CatalogRow.record(): CatalogRecord = CatalogRecord(
    CatalogItem(
        item.id, item.sku, item.name, item.condition, item.notes,
        PricingInputs(
            CurrencyUnit.valueOf(item.currency), item.acquisitionMinor, item.targetMinor, item.rateBasisPoints,
            item.fixedFeeMinor, item.buyerShippingMinor, item.shippingCostMinor, item.otherCostMinor,
        ),
        item.updatedAt, item.archived,
        item.barcode.orEmpty(), assets.sortedBy { it.position }.map { it.photo() },
        item.specifications.orEmpty(),
    ),
    quantity.toInt(),
)
