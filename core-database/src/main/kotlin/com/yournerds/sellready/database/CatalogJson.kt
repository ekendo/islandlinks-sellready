package com.yournerds.sellready.database

import com.yournerds.sellready.domain.CurrencyUnit
import com.yournerds.sellready.domain.normalizedSku
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID

internal fun obj(vararg fields: Pair<String, Any?>) = JSONObject().apply {
    fields.forEach { (key, value) -> if (value != null) put(key, value) }
}

private fun money(code: String?, minor: Long?) = minor?.let {
    obj("currency" to requireNotNull(code), "minorUnits" to it)
}

private fun JSONObject.amount(key: String): Pair<String, Long>? {
    if (!has(key)) return null
    val amount = getJSONObject(key)
    amount.only("currency minorUnits")
    return amount.str("currency") to amount.num("minorUnits")
}

private fun JSONObject.item(): CatalogItemEntity {
    only("id sku name updatedAt archived askingPrice acquisitionCostPerUnit currency exponent condition notes specifications barcode rateBasisPoints fixedFeeMinor buyerShippingMinor shippingCostMinor otherCostMinor")
    val asking = amount("askingPrice")
    val cost = amount("acquisitionCostPerUnit")
    val code = maybe("currency") ?: asking?.first ?: cost?.first ?: "USD"
    require(listOfNotNull(asking, cost).all { it.first == code })
    if (has("exponent")) require(int("exponent") == CurrencyUnit.valueOf(code).decimals)
    return CatalogItemEntity(str("id"), str("sku"), normalizedSku(str("sku")), str("name"),
        maybe("condition").orEmpty(), maybe("notes").orEmpty(), code, cost?.second, asking?.second,
        Math.toIntExact(defaultLong("rateBasisPoints")), defaultLong("fixedFeeMinor"), defaultLong("buyerShippingMinor"),
        defaultLong("shippingCostMinor"), defaultLong("otherCostMinor"), timestamp(str("updatedAt")),
        get("archived") as Boolean, maybe("barcode"), maybe("specifications"))
}

private fun JSONObject.entry(): InventoryLedgerEntryEntity {
    only("id itemId occurredAt kind quantityDelta reason correctsEntryId actualNet")
    val net = amount("actualNet")
    val kind = str("kind")
    require(kind.matches(Regex("[a-z]+")))
    return InventoryLedgerEntryEntity(str("id"), str("itemId"), timestamp(str("occurredAt")), kind.uppercase(),
        int("quantityDelta"), str("reason"), maybe("correctsEntryId"), net?.second, net?.first)
}

private fun JSONObject.asset(): MediaAsset {
    only("id itemId sha256 mimeType byteLength width height position sourceSha256 privateOriginal")
    val hash = str("sha256")
    val original = if (has("privateOriginal")) get("privateOriginal") as Boolean else false
    if (original) require(has("sourceSha256"))
    return MediaAsset(str("id"), str("itemId"), int("position"), maybe("sourceSha256") ?: hash,
        hash, str("mimeType"), num("byteLength"), int("width"), int("height"), original)
}

private fun JSONObject.localized(): LocalizedContent {
    only("id itemId locale title description revision")
    return LocalizedContent(str("id"), str("itemId"), str("locale"), str("title"), str("description"), defaultLong("revision", 1))
}

// Older v1 files can contain a standalone eBay snapshot without common text.
// Derive its parent deterministically so importing the same file is idempotent.
private fun parentId(item: String, locale: String): String {
    val hash = MessageDigest.getInstance("SHA-256").digest("sellready:$item:$locale".toByteArray())
    val bytes = java.nio.ByteBuffer.wrap(hash)
    val high = (bytes.long and -61441L) or 0x4000L
    return UUID(high, (bytes.long and 0x3fffffffffffffffL) or Long.MIN_VALUE).toString()
}

private fun JSONObject.channel(parent: LocalizedContent): ChannelDraft {
    only("id itemId locale title description revision marketplace marketplaceSite price quantity mediaIds projectionOnly")
    val channel = str("marketplace")
    require(channel in setOf("ebay", "classifieds"))
    val projection = has("projectionOnly")
    if (projection) require(get("projectionOnly") == true && !has("marketplaceSite") && !has("price") && !has("quantity"))
    val price = amount("price")
    val media = getJSONArray("mediaIds")
    val ids = (0 until media.length()).map { media.get(it) as String }
    require(ids.all { it.matches(Regex(UUID4)) })
    if (!projection) require(price != null) else require(ids.isEmpty())
    return ChannelDraft(str("id"), parent.id, channel.uppercase(), str("title"), str("description"),
        defaultLong("revision", 1), if (projection) null else str("marketplaceSite"), price?.second,
        price?.first, if (projection) null else int("quantity"), if (projection) null else ids.joinToString(","))
}

private fun JSONObject.sale(): SaleEvent {
    only("id saleId itemId previousId movementId kind recordedAt marketplace reference saleDate currency quantity returned grossMinor feeMinor shippingMinor refundedMinor unitCostMinor reason")
    val kind = str("kind")
    require(kind in setOf("sale", "refund", "return", "correction"))
    val market = str("marketplace")
    val ref = str("reference")
    return SaleEvent(str("id"), str("saleId"), str("itemId"), maybe("previousId"), maybe("movementId"),
        if (kind == "sale") saleKey(market, ref) else null, kind.uppercase(), timestamp(str("recordedAt")),
        market, ref, str("saleDate"), str("currency"), int("quantity"), int("returned"), num("grossMinor"),
        num("feeMinor"), num("shippingMinor"), num("refundedMinor"),
        if (has("unitCostMinor")) num("unitCostMinor") else null, str("reason"))
}

internal fun decodeCatalog(file: File): PortableData {
    val items = mutableListOf<CatalogItemEntity>()
    val media = mutableListOf<MediaAsset>()
    val content = mutableListOf<LocalizedContent>()
    val drafts = mutableListOf<JSONObject>()
    val entries = mutableListOf<InventoryLedgerEntryEntity>()
    val sales = mutableListOf<SaleEvent>()
    val head = StrictJson(file, 16 * MIB).read(mapOf("items" to 5000, "media" to 10000,
        "localizedContents" to 25000, "listingDrafts" to 10000, "inventoryLedger" to 100000,
        "saleEvents" to 100000), optional = setOf("saleEvents")) { name, record ->
        when (name) {
            "items" -> items.add(record.item())
            "media" -> media.add(record.asset())
            "localizedContents" -> content.add(record.localized())
            "listingDrafts" -> drafts.add(record)
            "inventoryLedger" -> entries.add(record.entry())
            "saleEvents" -> sales.add(record.sale())
        }
    }
    head.only("schemaVersion exportedAt")
    require(head.num("schemaVersion") == 1L)
    timestamp(head.str("exportedAt"))
    val bases = content.associateBy { it.itemId to it.locale }.toMutableMap()
    val channels = drafts.map { draft ->
        val key = draft.str("itemId") to draft.str("locale")
        val parent = bases.getOrPut(key) {
            require(!draft.has("projectionOnly"))
            LocalizedContent(parentId(key.first, key.second), key.first, key.second,
                draft.str("title"), draft.str("description"), 1).also { content.add(it) }
        }
        draft.channel(parent)
    }
    return PortableData(items, entries, media, content, channels, sales, head.str("exportedAt")).checked()
}

internal fun encodeCatalog(data: PortableData, file: File) {
    data.checked()
    val parents = data.content.associateBy { it.id }
    file.bufferedWriter().use { out ->
        out.write("{\"schemaVersion\":1,\"exportedAt\":${JSONObject.quote(data.exportedAt)}")
        fun <T> section(name: String, records: List<T>, encode: (T) -> JSONObject) {
            out.write(",\"${name}\":[")
            records.forEachIndexed { i, record ->
                if (i != 0) out.write(",")
                out.write(encode(record).toString())
                if (i % 128 == 0) require(file.length() <= 16L * MIB)
            }
            out.write("]")
        }
        section("items", data.items) {
            obj("id" to it.id, "sku" to it.sku, "name" to it.name, "updatedAt" to stamp(it.updatedAt),
                "archived" to it.archived, "currency" to it.currency, "exponent" to CurrencyUnit.valueOf(it.currency).decimals,
                "askingPrice" to money(it.currency, it.targetMinor), "acquisitionCostPerUnit" to money(it.currency, it.acquisitionMinor),
                "condition" to it.condition, "notes" to it.notes, "specifications" to it.specifications, "barcode" to it.barcode,
                "rateBasisPoints" to it.rateBasisPoints, "fixedFeeMinor" to it.fixedFeeMinor, "buyerShippingMinor" to it.buyerShippingMinor,
                "shippingCostMinor" to it.shippingCostMinor, "otherCostMinor" to it.otherCostMinor)
        }
        section("media", data.media) {
            obj("id" to it.id, "itemId" to it.itemId, "position" to it.position, "sha256" to it.sha256,
                "mimeType" to it.mimeType, "byteLength" to it.byteLength, "width" to it.width, "height" to it.height,
                "sourceSha256" to it.sourceSha256, "privateOriginal" to it.hasOriginal)
        }
        section("localizedContents", data.content) {
            obj("id" to it.id, "itemId" to it.itemId, "locale" to it.locale, "title" to it.title,
                "description" to it.description, "revision" to it.revision)
        }
        section("listingDrafts", data.channels) {
            val parent = parents.getValue(it.contentId)
            obj("id" to it.id, "itemId" to parent.itemId, "locale" to parent.locale, "title" to it.title,
                "description" to it.description, "revision" to it.revision, "marketplace" to it.channel.lowercase(),
                "marketplaceSite" to it.marketplaceSite, "price" to money(it.snapshotCurrency, it.snapshotPrice),
                "quantity" to it.snapshotQuantity, "projectionOnly" to true.takeIf { _ -> it.marketplaceSite == null },
                "mediaIds" to JSONArray(it.snapshotMedia.orEmpty().split(',').filter(String::isNotEmpty)))
        }
        if (data.sales.isNotEmpty()) section("saleEvents", data.sales) {
            obj("id" to it.id, "saleId" to it.saleId, "itemId" to it.itemId, "previousId" to it.previousId,
                "movementId" to it.movementId, "kind" to it.kind.lowercase(), "recordedAt" to stamp(it.recordedAt),
                "marketplace" to it.marketplace, "reference" to it.reference, "saleDate" to it.saleDate,
                "currency" to it.currency, "quantity" to it.quantity, "returned" to it.returned,
                "grossMinor" to it.grossMinor, "feeMinor" to it.feeMinor, "shippingMinor" to it.shippingMinor,
                "refundedMinor" to it.refundedMinor, "unitCostMinor" to it.unitCostMinor, "reason" to it.reason)
        }
        section("inventoryLedger", data.ledger) {
            obj("id" to it.id, "itemId" to it.itemId, "occurredAt" to stamp(it.occurredAt), "kind" to it.kind.lowercase(),
                "quantityDelta" to it.quantityDelta, "reason" to it.reason, "correctsEntryId" to it.correctsEntryId,
                "actualNet" to money(it.actualNetCurrency, it.actualNetMinor))
        }
        out.write("}")
    }
    require(file.length() <= 16L * MIB)
}
