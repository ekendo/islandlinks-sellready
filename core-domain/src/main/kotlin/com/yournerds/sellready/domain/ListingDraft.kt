package com.yournerds.sellready.domain

enum class Channel { COMMON, EBAY, CLASSIFIEDS }

data class ListingText(val title: String, val description: String) {
    val valid get() = title.isNotBlank() && title.length <= 200 && description.isNotBlank() && description.length <= 10000
}

data class DraftKey(val itemId: String, val locale: String, val channel: Channel) {
    init { require(locale in templates) }
}

data class SavedDraft(val key: DraftKey, val id: String, val revision: Long, val text: ListingText)

data class DraftEditor(
    val key: DraftKey,
    val saved: SavedDraft?,
    val initial: ListingText,
    val text: ListingText = initial,
) {
    val dirty get() = text != initial

    fun regenerate(item: CatalogItem, confirmed: Boolean): DraftEditor {
        require(item.id == key.itemId)
        return if (confirmed) copy(text = generateListing(item, key.locale)) else this
    }
}

private data class Labels(val condition: String, val specifications: String, val notes: String)
private val templates = mapOf(
    "en" to Labels("Condition", "Specifications", "Seller notes"),
    "es" to Labels("Estado", "Especificaciones", "Notas del vendedor"),
    "fr" to Labels("État", "Caractéristiques", "Notes du vendeur"),
    "ht" to Labels("Eta", "Espesifikasyon", "Nòt vandè a"),
    "pt-BR" to Labels("Estado", "Especificações", "Observações do vendedor"),
    "zh-Hans-CN" to Labels("商品状况", "规格", "卖家备注"),
    "ar" to Labels("الحالة", "المواصفات", "ملاحظات البائع"),
)

fun generateListing(item: CatalogItem, locale: String): ListingText {
    val labels = templates.getValue(locale)
    val separator = if (locale == "zh-Hans-CN") "：" else if (locale == "fr") " : " else ": "
    val title = if (item.condition.isBlank()) item.name else {
        val candidate = item.name + (if (locale == "zh-Hans-CN") "｜" else " — ") + item.condition
        candidate.takeIf { it.length <= 200 } ?: item.name
    }
    val description = buildList {
        add(item.name)
        for ((label, value) in listOf(
            labels.condition to item.condition,
            labels.specifications to item.specifications,
            labels.notes to item.notes,
        )) {
            if (value.isNotBlank()) add(label + separator + value)
        }
    }.joinToString("\n\n")
    return ListingText(title, description)
}
