package com.yournerds.sellready.domain

import java.text.Normalizer
import java.util.Currency
import java.util.Locale

data class CurrencyUnit private constructor(val code: String, val decimals: Int, val fallbackName: String) {
    fun localizedName(locale: Locale): String = try {
        Currency.getInstance(code).getDisplayName(locale).takeUnless { it == code || it.isBlank() } ?: fallbackName
    } catch (_: IllegalArgumentException) {
        fallbackName
    }

    companion object {
        val entries: List<CurrencyUnit> = pinnedCurrencyRows.trim().lineSequence().map { row ->
            val (code, digits, title) = row.split('|', limit = 3)
            CurrencyUnit(code, digits.toInt(), title)
        }.toList()
        private val byCode = entries.associateBy(CurrencyUnit::code)

        fun find(code: String): CurrencyUnit? = byCode[code]
        fun valueOf(code: String): CurrencyUnit = requireNotNull(find(code)) { "Unsupported currency code: $code" }

        val USD get() = valueOf("USD")
        val EUR get() = valueOf("EUR")
        val GBP get() = valueOf("GBP")
        val CAD get() = valueOf("CAD")
        val HTG get() = valueOf("HTG")
        val BRL get() = valueOf("BRL")
        val JPY get() = valueOf("JPY")
        val KWD get() = valueOf("KWD")

        fun search(query: String, locale: Locale): List<CurrencyUnit> {
            val needle = searchable(query.trim())
            if (needle.isEmpty()) return entries
            return entries.filter {
                searchable(it.code).contains(needle) ||
                    searchable(it.localizedName(locale)).contains(needle) || searchable(it.fallbackName).contains(needle)
            }
        }
    }
}

private fun searchable(value: String): String =
    Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFKD).replace(Regex("\\p{M}+"), "")
