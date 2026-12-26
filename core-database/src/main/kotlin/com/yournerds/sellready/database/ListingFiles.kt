package com.yournerds.sellready.database

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private fun markdownText(text: String) = text.lineSequence().joinToString("  \n") { line ->
    line.map { if (it in "\\`*_{}[]<>()#+-.!|~&") "\\$it" else it.toString() }.joinToString("")
}

internal fun writeListing(kind: ExportKind, target: File, data: PortableData, root: File, template: File?, draftId: String) {
    val channel = data.channels.singleOrNull { it.id == draftId }
    val base = data.content.single { it.id == (channel?.contentId ?: draftId) }
    val item = data.items.single { it.id == base.itemId }
    require(!item.archived)
    val title = channel?.title ?: base.title
    val description = channel?.description ?: base.description
    val price = displayPrice(item)
    val markdown = "# " + markdownText(title) + "\n\n" + markdownText(description) + "\n" +
        if (price.isEmpty()) "" else "\n${item.currency} $price\n"
    when (kind) {
        ExportKind.MARKDOWN -> target.writeText(markdown)
        ExportKind.LISTING -> ZipOutputStream(target.outputStream().buffered()).use { zip ->
            zip.putNextEntry(ZipEntry("listing.md"))
            zip.write(markdown.toByteArray())
            zip.closeEntry()
            data.media.filter { it.itemId == item.id }.forEachIndexed { i, photo ->
                val jpeg = PhotoStore(root).shareable(photo.photo())
                zip.putNextEntry(ZipEntry("photo-${i + 1}.jpg"))
                jpeg.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        ExportKind.EBAY -> {
            require(channel?.channel == "EBAY")
            val quantity = data.ledger.filter { it.itemId == item.id }.sumOf { it.quantityDelta.toLong() }
            writeSellerCsv(requireNotNull(template), target, item, title, description, quantity)
        }
        else -> error("Invalid listing format")
    }
}

internal fun writeSellerCsv(template: File, target: File, item: CatalogItemEntity, title: String,
                            description: String, quantity: Long) {
    val rows = csvRows(template, 100)
    val headerIndex = rows.indexOfFirst { it.first().trim().removePrefix("*").startsWith("Action", true) }
    require(headerIndex >= 0 && title.length <= 80 && item.sku.length <= 50)
    val prefix = rows.take(headerIndex)
    require(prefix.all { fields -> fields.first().startsWith("#") || fields.all(String::isBlank) })
    val header = rows[headerIndex]
    require((prefix + listOf(header)).flatten().none(::suspicious))
    val names = header.map { it.trim().removePrefix("*").lowercase() }
    require(names.distinct().size == names.size && "title" in names && "description" in names)
    require(names.first() == "action" || names.first().matches(Regex("action\\([^()]+\\)")))
    val currency = Regex("Currency=([A-Z]{3})", RegexOption.IGNORE_CASE).find(header.first())
    require(currency == null || currency.groupValues[1].uppercase() == item.currency)
    val values = names.mapIndexed { i, name ->
        val value = when {
            i == 0 -> "Draft"
            name in setOf("custom label (sku)", "customlabel", "sku") -> item.sku
            name == "title" -> title
            name == "description" -> description.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            name in setOf("price", "startprice", "start price") -> displayPrice(item)
            name == "quantity" -> quantity.takeIf { it > 0 }?.toString().orEmpty()
            name == "currency" -> item.currency
            else -> ""
        }
        require(!suspicious(value) && (!header[i].trimStart().startsWith("*") || value.isNotBlank()))
        value
    }
    // Keep the selected template's metadata and header bytes. Drop all sample rows.
    val raw = template.readBytes().decodeToString(throwOnInvalidSequence = true)
    var quoted = false
    var lines = 0
    var end = raw.length
    for (i in raw.indices) {
        if (raw[i] == '"') quoted = !quoted
        if (!quoted && raw[i] == '\n' && ++lines == headerIndex + 1) {
            end = i + 1
            break
        }
    }
    val eol = if ("\r\n" in raw) "\r\n" else "\n"
    val preamble = raw.substring(0, end)
    target.writeText(preamble + (if (preamble.endsWith('\n')) "" else eol) + row(values).removeSuffix("\r\n") + eol)
}
