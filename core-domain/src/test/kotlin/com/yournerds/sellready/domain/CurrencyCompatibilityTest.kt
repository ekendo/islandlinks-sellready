package com.yournerds.sellready.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class CurrencyCompatibilityTest {
    @Test fun preservesAllPreviouslyStoredCurrencyScales() {
        val expected = requireNotNull(javaClass.getResourceAsStream("/currency-scales-v1.txt"))
            .bufferedReader().use { it.readLines() }
        assertEquals(expected, CurrencyUnit.entries.map { "${it.code}|${it.decimals}" })
        assertEquals("XAD", CurrencyUnit.valueOf("XAD").fallbackName)
    }
}
