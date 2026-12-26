package com.yournerds.sellready.domain

import org.junit.Assert.*
import org.junit.Test

class ListingDraftTest {
    private val item = CatalogItem(
        "one", "PRIVATE-SKU", "Tasse", "Bon état", "À retirer mardi",
        PricingInputs(CurrencyUnit.USD, 123, 234), 1, false, "00423", specifications = "250 ml",
    )

    @Test fun localizedLabelsKeepSellerFactsAndOmitInternalData() {
        val conditions = mapOf(
            "en" to "Condition: ", "es" to "Estado: ", "fr" to "État : ",
            "ht" to "Eta: ", "pt-BR" to "Estado: ", "zh-Hans-CN" to "商品状况：",
            "ar" to "الحالة: ",
        )
        for ((tag, label) in conditions) {
            val result = generateListing(item, tag)
            assertEquals(result, generateListing(item, tag))
            assertTrue(result.title.contains("Tasse") && result.title.contains("Bon état"))
            assertTrue(result.description.contains(label + item.condition))
            assertTrue(result.description.contains("250 ml"))
            assertTrue(result.description.contains("À retirer mardi"))
            for (hidden in listOf(item.sku, item.barcode, "USD", "123", "234")) {
                assertFalse(result.description.contains(hidden))
            }
        }
        assertThrows(IllegalArgumentException::class.java) { DraftKey("one", "de", Channel.COMMON) }
    }

    @Test fun blankFieldsNeverIntroduceClaims() {
        val bare = item.copy(condition = "", specifications = "", notes = "")
        assertEquals(ListingText("Tasse", "Tasse"), generateListing(bare, "es"))
        val long = item.copy(name = "X".repeat(200))
        assertEquals(long.name, generateListing(long, "ht").title)
    }

    @Test fun regenerationIsExplicitAndDoesNotModifySavedText() {
        val key = DraftKey("one", "es", Channel.COMMON)
        val manual = ListingText("Título", "Descripción")
        val saved = SavedDraft(key, "two", 1, manual)
        val session = DraftEditor(key, saved, manual, manual.copy(title = "Cambio"))
        assertSame(session, session.regenerate(item, false))
        val replaced = session.regenerate(item, true)
        assertTrue(replaced.dirty)
        assertEquals(generateListing(item, "es"), replaced.text)
        assertEquals(manual, replaced.saved?.text)
    }
}
