package com.yournerds.sellready.database

import com.yournerds.sellready.domain.CurrencyUnit
import com.yournerds.sellready.domain.normalizedSku
import java.io.File
import java.math.BigDecimal
import java.time.Instant

internal val csvHeader = "catalog_version,item_id,sku,name,updated_at,archived,asking_currency,asking_price_minor".split(',')
internal fun suspicious(value: String) = value.trimStart { it.isWhitespace() || it.category == CharCategory.FORMAT || it.isISOControl() }
    .firstOrNull()?.let { it in "=+-@" } == true
private fun protect(value: String) = if (value.startsWith("'") || suspicious(value)) "'$value" else value
private fun restore(value: String): String {
    require(!suspicious(value))
    val raw = value.removePrefix("'")
    return if (protect(raw) == value) raw else value
}

internal fun row(fields: List<String>): String = fields.joinToString(",", postfix = "\r\n") {
    if (it.any { char -> char in ",\"\r\n" }) "\"" + it.replace("\"", "\"\"") + "\"" else it
}

internal fun csvRows(file: File, maxRows: Int = 5001): List<List<String>> {
    require(file.length() in 1L..2L * MIB)
    val text = file.readBytes().decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
    require('\u0000' !in text)
    val rows = mutableListOf<List<String>>()
    var i = 0
    while (i < text.length) {
        require(rows.size < maxRows)
        val fields = mutableListOf<String>()
        while (true) {
            require(fields.size < 512)
            val field = StringBuilder()
            if (text.getOrNull(i) == '"') {
                i++
                while (true) {
                    val c = text[i++]
                    if (c == '"') {
                        if (text.getOrNull(i) != '"') break
                        i++
                    }
                    field.append(c)
                }
            } else {
                while (i < text.length && text[i] !in ",\r\n") {
                    require(text[i] != '"')
                    field.append(text[i++])
                }
            }
            fields.add(field.toString())
            if (i == text.length) break
            when (text[i++]) {
                ',' -> continue
                '\r' -> require(text[i++] == '\n')
                '\n' -> Unit
                else -> error("Invalid CSV")
            }
            break
        }
        rows.add(fields)
    }
    return rows
}

internal fun summary(items: List<CatalogItemEntity>) = buildString {
    append(row(csvHeader))
    for (item in items) append(row(listOf(
        "1", item.id, protect(item.sku), protect(item.name), Instant.ofEpochMilli(item.updatedAt).toString(),
        item.archived.toString(), item.targetMinor?.let { item.currency }.orEmpty(), item.targetMinor?.toString().orEmpty(),
    )))
}

internal fun readSummary(file: File): List<CatalogItemEntity> {
    val rows = csvRows(file)
    require(rows.first() == csvHeader)
    return rows.drop(1).map { r ->
        require(r.size == 8 && r[0] == "1" && r[6].isEmpty() == r[7].isEmpty())
        val sku = restore(r[2])
        val price = r[7].takeIf { it.isNotEmpty() }?.also { require(it.matches(Regex("[0-9]+"))) }?.toLong()
        CatalogItemEntity(r[1], sku, normalizedSku(sku), restore(r[3]), "", "", r[6].ifEmpty { "USD" },
            null, price, 0, 0, 0, 0, 0, timestamp(r[4]), r[5].toBooleanStrict(), null)
    }
}

internal fun displayPrice(item: CatalogItemEntity): String = item.targetMinor?.let {
    BigDecimal.valueOf(it, CurrencyUnit.valueOf(item.currency).decimals).toPlainString()
}.orEmpty()
