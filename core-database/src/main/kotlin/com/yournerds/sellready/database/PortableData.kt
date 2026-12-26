package com.yournerds.sellready.database

import com.yournerds.sellready.domain.*
import java.time.Instant
import java.time.OffsetDateTime

internal fun timestamp(value: String): Long {
    require(value.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(\\.[0-9]{1,9})?Z")))
    val instant = OffsetDateTime.parse(value).toInstant()
    require(instant.nano % 1000000 == 0)
    return instant.toEpochMilli()
}

internal fun stamp(time: Long) = Instant.ofEpochMilli(time).toString()
internal val languages = setOf("en", "es", "fr", "ht", "pt-BR", "zh-Hans-CN", "ar")
internal fun String.field(max: Int, blank: Boolean = false) {
    require(length <= max && (blank || isNotBlank()) && none { it.isISOControl() && it !in "\r\n\t" })
}

internal data class PortableData(
    val items: List<CatalogItemEntity>,
    val ledger: List<InventoryLedgerEntryEntity> = emptyList(),
    val media: List<MediaAsset> = emptyList(),
    val content: List<LocalizedContent> = emptyList(),
    val channels: List<ChannelDraft> = emptyList(),
    val sales: List<SaleEvent> = emptyList(),
    val exportedAt: String = stamp(System.currentTimeMillis()),
) {
    fun checked(): PortableData {
        require(items.size <= 5000 && ledger.size <= 100000 && media.size <= 10000)
        require(content.size <= 25000 && channels.size <= 10000)
        val ids = HashSet<String>()
        val uuid = Regex(UUID4)
        fun identify(id: String) = require(uuid.matches(id) && ids.add(id))
        val parents = items.map { it.id }.toSet()
        val skus = HashSet<String>()
        items.forEach {
            identify(it.id)
            it.sku.field(64)
            require(it.normalizedSku == normalizedSku(it.sku) && skus.add(it.normalizedSku))
            it.normalizedSku.field(64)
            it.name.field(200)
            it.condition.field(100, true)
            it.notes.field(2000, true)
            it.specifications?.field(2000, true)
            it.barcode?.let { code -> code.field(128); require(code.none(Char::isISOControl)) }
            PricingInputs(CurrencyUnit.valueOf(it.currency), it.acquisitionMinor, it.targetMinor, it.rateBasisPoints,
                it.fixedFeeMinor, it.buyerShippingMinor, it.shippingCostMinor, it.otherCostMinor)
        }
        val stock = mutableMapOf<String, Long>()
        val entries = mutableMapOf<String, InventoryLedgerEntryEntity>()
        val corrected = HashSet<String>()
        ledger.sortedWith(compareBy({ it.occurredAt }, { it.id })).forEach { e ->
            identify(e.id)
            require(e.itemId in parents && e.quantityDelta != 0 && e.quantityDelta != Int.MIN_VALUE)
            e.reason.field(500)
            val kind = LedgerKind.valueOf(e.kind)
            when (kind) {
                LedgerKind.OPENING -> require(e.itemId !in stock && e.quantityDelta > 0)
                LedgerKind.RESTOCK, LedgerKind.RETURN -> require(e.quantityDelta > 0)
                LedgerKind.SALE -> require(e.quantityDelta < 0)
                LedgerKind.CORRECTION -> {
                    val ref = requireNotNull(e.correctsEntryId)
                    require(entries[ref]?.itemId == e.itemId && corrected.add(ref))
                }
                LedgerKind.ADJUSTMENT -> Unit
            }
            require((kind == LedgerKind.CORRECTION) == (e.correctsEntryId != null))
            require((e.actualNetMinor == null) == (e.actualNetCurrency == null))
            e.actualNetMinor?.let {
                require(kind == LedgerKind.SALE && it in -PricingInputs.MAX_MINOR..PricingInputs.MAX_MINOR)
                CurrencyUnit.valueOf(requireNotNull(e.actualNetCurrency))
            }
            val count = (stock[e.itemId] ?: 0) + e.quantityDelta
            require(count in 0..Int.MAX_VALUE.toLong())
            stock[e.itemId] = count
            entries[e.id] = e
        }
        require(sales.size <= 100000)
        val tips = mutableMapOf<String, SaleEvent>()
        val movements = mutableMapOf<String, String>()
        val claimed = mutableSetOf<String>()
        val saleKeys = mutableSetOf<Pair<String, String>>()
        for (event in sales.sortedBy { it.recordedAt }) {
            identify(event.id)
            require(event.itemId in parents)
            val previous = tips[event.saleId]
            event.validateAfter(previous)
            event.saleKey?.let { require(saleKeys.add(event.itemId to it)) }
            event.movement(previous, movements[event.saleId])?.let { expected ->
                require(claimed.add(expected.id) && entries[expected.id] == expected)
                movements[event.saleId] = expected.id
            }
            tips[event.saleId] = event
        }
        // Legacy ledgers predate sale details. Never manufacture settlement facts.
        if (sales.isNotEmpty()) require(ledger.none { it.kind == "SALE" && it.reason == "manual_sale" && it.id !in claimed })
        val images = media.associateBy { it.id }
        require(media.groupingBy { it.itemId }.eachCount().values.all { it <= 12 })
        require(media.distinctBy { it.itemId to it.sourceSha256 }.size == media.size)
        val positions = HashSet<Pair<String, Int>>()
        val metadata = mutableMapOf<String, List<Any>>()
        media.forEach { m ->
            identify(m.id)
            require(m.itemId in parents && m.position in 0..99 && positions.add(m.itemId to m.position))
            require(m.width in 1..8000 && m.height in 1..8000 && m.width * m.height <= 32000000)
            require(m.byteLength in 1L..15L * MIB && m.mimeType in setOf("image/jpeg", "image/png"))
            val hash = requireNotNull(m.sha256)
            require(hash.matches(digestPattern) && m.sourceSha256.matches(digestPattern))
            val info = listOf(requireNotNull(m.mimeType), m.width, m.height, m.byteLength)
            require(metadata.getOrPut(hash) { info } == info)
        }
        val localized = content.associateBy { it.id }
        require(content.distinctBy { it.itemId to it.locale }.size == content.size)
        content.forEach {
            identify(it.id)
            require(it.itemId in parents && it.locale in languages && it.revision in 1L..PricingInputs.MAX_MINOR)
            it.title.field(200)
            it.description.field(10000)
        }
        require(channels.distinctBy { it.contentId to it.channel }.size == channels.size)
        channels.forEach {
            identify(it.id)
            val base = localized.getValue(it.contentId)
            require(it.channel in setOf("EBAY", "CLASSIFIEDS") && it.revision in 1L..PricingInputs.MAX_MINOR)
            it.title.field(200)
            it.description.field(10000)
            if (it.marketplaceSite != null) {
                it.marketplaceSite.field(32)
                require(requireNotNull(it.snapshotPrice) in 0L..PricingInputs.MAX_MINOR && requireNotNull(it.snapshotQuantity) > 0)
                CurrencyUnit.valueOf(requireNotNull(it.snapshotCurrency))
                val refs = it.snapshotMedia.orEmpty().split(',').filter(String::isNotEmpty)
                require(refs.size <= 100 && refs.distinct().size == refs.size && refs.all { id -> images[id]?.itemId == base.itemId })
            }
        }
        return this
    }
}

internal suspend fun PortableDao.snapshot() = PortableData(items(), ledger(), media(), content(), channels(), sales())
