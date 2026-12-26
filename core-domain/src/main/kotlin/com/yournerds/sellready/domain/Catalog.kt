package com.yournerds.sellready.domain

import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.flow.Flow


data class PricingInputs(
    val currency: CurrencyUnit,
    val acquisitionMinor: Long?,
    val targetMinor: Long?,
    val rateBasisPoints: Int = 0,
    val fixedFeeMinor: Long = 0,
    val buyerShippingMinor: Long = 0,
    val shippingCostMinor: Long = 0,
    val otherCostMinor: Long = 0,
) {
    init {
        require(rateBasisPoints in 0..10_000)
        require(listOfNotNull(acquisitionMinor, targetMinor, fixedFeeMinor, buyerShippingMinor,
            shippingCostMinor, otherCostMinor).all { it in 0..MAX_MINOR })
    }

    companion object {
        const val MAX_MINOR = 9_007_199_254_740_991L
    }
}

data class ProceedsEstimate(val proceedsMinor: Long, val profitMinor: Long?)

fun estimate(inputs: PricingInputs): ProceedsEstimate? {
    val target = inputs.targetMinor ?: return null
    val gross = target + inputs.buyerShippingMinor
    // Split the product before rounding to keep each operation in Long range.
    val rate = inputs.rateBasisPoints.toLong()
    val percentageFee = (gross / 10_000) * rate + ((gross % 10_000) * rate + 5_000) / 10_000
    val proceeds = gross - percentageFee - inputs.fixedFeeMinor - inputs.shippingCostMinor - inputs.otherCostMinor
    return ProceedsEstimate(proceeds, inputs.acquisitionMinor?.let { proceeds - it })
}

data class Photo(
    val id: String,
    val sourceSha256: String,
    val sha256: String?,
    val byteLength: Long,
    val width: Int,
    val height: Int,
    val hasOriginal: Boolean,
) {
    init {
        require(id.matches(Regex("[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}")))
        val hash = Regex("[a-f0-9]{64}")
        require(sourceSha256.matches(hash))
        if (sha256 == null) {
            require(hasOriginal && byteLength == 0L && width == 0 && height == 0)
        } else {
            require(sha256.matches(hash) && byteLength in 1L..15728640L)
            require(width in 1..2048 && height in 1..2048)
        }
    }

    val originalKey get() = "$sourceSha256-$id"
}

data class CatalogItem(
    val id: String,
    val sku: String,
    val name: String,
    val condition: String,
    val notes: String,
    val pricing: PricingInputs,
    val updatedAt: Long,
    val archived: Boolean,
    val barcode: String = "",
    val photos: List<Photo> = emptyList(),
    val specifications: String = "",
)

enum class LedgerKind { OPENING, ADJUSTMENT, RESTOCK, SALE, RETURN, CORRECTION }

data class InventoryLedgerEntry(
    val id: String,
    val itemId: String,
    val occurredAt: Long,
    val kind: LedgerKind,
    val quantityDelta: Int,
    val reason: String,
    val correctsEntryId: String? = null,
    val actualNetMinor: Long? = null,
    val actualNetCurrency: CurrencyUnit? = null,
) {
    init {
        require(quantityDelta != 0)
        require((actualNetMinor == null) == (actualNetCurrency == null))
        require(actualNetMinor == null || kind == LedgerKind.SALE)
    }
}

data class CatalogRecord(val item: CatalogItem, val quantity: Int)

data class ItemDraft(
    val sku: String,
    val name: String,
    val condition: String,
    val notes: String,
    val quantity: Int,
    val pricing: PricingInputs,
    val barcode: String = "",
    val photos: List<Photo> = emptyList(),
    val specifications: String = "",
)

data class ItemRevision(val id: String, val updatedAt: Long)

enum class CatalogFailure { INVALID_ITEM, DUPLICATE_SKU, STALE_ITEM, NEGATIVE_STOCK, STOCK_LIMIT }

class CatalogRejected(val reason: CatalogFailure) : IllegalArgumentException(reason.name)

fun normalizedSku(sku: String): String =
    Normalizer.normalize(sku, Normalizer.Form.NFKC).trim().lowercase(Locale.ROOT)

fun ItemDraft.validate() {
    if (sku.trim().length !in 1..64 || normalizedSku(sku).length !in 1..64 ||
        name.trim().length !in 1..200 || condition.length > 100 || notes.length > 2000 || specifications.length > 2000 ||
        barcode.length > 128 || barcode.any { it.isISOControl() } ||
        photos.size > 12 || photos.distinctBy { it.id }.size != photos.size ||
        photos.distinctBy { it.sourceSha256 }.size != photos.size) {
        throw CatalogRejected(CatalogFailure.INVALID_ITEM)
    }
    if (quantity < 0) throw CatalogRejected(CatalogFailure.NEGATIVE_STOCK)
}

interface CatalogRepository {
    suspend fun loadDraft(key: DraftKey): SavedDraft?
    suspend fun saveDraft(editor: DraftEditor, itemRevision: Long): SavedDraft
    fun observeActive(): Flow<List<CatalogRecord>>
    suspend fun find(id: String): CatalogRecord?
    suspend fun save(draft: ItemDraft, revision: ItemRevision? = null): CatalogRecord
    suspend fun adjustStock(id: String, delta: Int, reason: String)
    suspend fun archive(revision: ItemRevision)
    suspend fun history(id: String): List<InventoryLedgerEntry>
}
