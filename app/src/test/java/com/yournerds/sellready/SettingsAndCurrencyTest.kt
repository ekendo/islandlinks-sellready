package com.yournerds.sellready

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.yournerds.sellready.domain.CurrencyUnit
import com.yournerds.sellready.i18n.AppLanguage
import com.yournerds.sellready.i18n.R
import com.yournerds.sellready.i18n.SellReadyPreferences
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class SettingsAndCurrencyTest {
    @Test fun arabicAmountsAndDirectionalBoundaries() {
        assertEquals(125L, saleMinor("١٫٢٥", CurrencyUnit.USD, '٫'))
        assertEquals("\u2066AB-12\u2069", isolate("AB-\u202E12"))
        assertEquals(androidx.compose.ui.text.style.TextDirection.Rtl, draftDirection("ar"))
    }

    @Test fun saleAmountsRespectCurrencyPrecisionAndDecimalSeparator() {
        assertEquals(2500L, saleMinor("2,500", CurrencyUnit.KWD, ','))
        assertEquals(2500L, saleMinor("2500", CurrencyUnit.JPY, '.'))
        assertTrue(runCatching { saleMinor("1.01", CurrencyUnit.JPY, '.') }.isFailure)
        assertTrue(runCatching { saleMinor("2.001", CurrencyUnit.USD, '.') }.isFailure)
    }

    private val context = ApplicationProvider.getApplicationContext<Context>()
    @Test fun switchLanguagesAcrossPreferenceReloads() {
        val preferences = SellReadyPreferences(context)
        try {
            assertEquals("简体中文", AppLanguage.CHINESE_SIMPLIFIED.endonym)
            for (language in AppLanguage.entries.reversed()) {
                preferences.language = language
                assertEquals(language, SellReadyPreferences(context).language)
                val localized = SellReadyPreferences.localizedContext(context)
                if (language == AppLanguage.SYSTEM) {
                    assertSame(context, localized)
                } else {
                    assertEquals(language.tag, localized.resources.configuration.locales[0].toLanguageTag())
                    if (language == AppLanguage.ARABIC) {
                        assertEquals("الإعدادات", localized.getString(R.string.open_settings))
                        assertEquals(android.view.View.LAYOUT_DIRECTION_RTL, localized.resources.configuration.layoutDirection)
                    }
                    if (language == AppLanguage.CHINESE_SIMPLIFIED) {
                        assertEquals("设置", localized.getString(R.string.open_settings))
                        assertEquals("商品目录", localized.getString(R.string.catalog_title))
                        assertEquals("扫描条形码", localized.getString(R.string.scan_code))
                    } else {
                        assertTrue(localized.getString(R.string.open_settings) != "设置")
                    }
                }
            }
        } finally {
            preferences.language = AppLanguage.SYSTEM
        }
    }


    @Test fun activeCurrenciesAndMinorUnitsCoverTheSelectedRegions() {
        assertTrue(CurrencyUnit.entries.size > 140)
        assertEquals(2, CurrencyUnit.valueOf("HTG").decimals)
        assertEquals(2, CurrencyUnit.valueOf("XCG").decimals)
        assertEquals(0, CurrencyUnit.valueOf("XOF").decimals)
        assertEquals(3, CurrencyUnit.valueOf("KWD").decimals)
        assertEquals("XAF", CurrencyUnit.search("xaf", Locale.FRENCH).single().code)
        assertTrue(CurrencyUnit.search("euro", Locale.FRENCH).any { it.code == "EUR" })
    }

    @Test fun currencyChangeClearsAmountsAndUsesNewPrecision() {
        val values = mapOf(EditorField.TARGET to "100.25", EditorField.SKU to "SYN-01", EditorField.FEE_RATE to "10")
        val initial = EditorState(values = values)
        assertSame(initial, initial.changeCurrency(CurrencyUnit.USD))
        val changed = initial.changeCurrency(CurrencyUnit.JPY)
        assertEquals("SYN-01", changed[EditorField.SKU])
        assertEquals("10", changed[EditorField.FEE_RATE])
        assertEquals("", changed[EditorField.TARGET])
        assertNull(changed.copy(values = values).pricingPreview('.'))
        val dinar = initial.changeCurrency(CurrencyUnit.KWD)
        assertEquals(1234L, dinar.copy(values = mapOf(EditorField.TARGET to "1,234")).pricingPreview(',')?.targetMinor)
    }

    @Test fun languageAndCurrencySurvivePreferenceReloadAndHaitianResourcesResolve() {
        val preferences = SellReadyPreferences(context)
        preferences.currencyCode = "XOF"
        preferences.language = AppLanguage.HAITIAN
        val reopened = SellReadyPreferences(context)
        assertEquals("XOF", reopened.currencyCode)
        assertEquals(AppLanguage.HAITIAN, reopened.language)
        val localized = SellReadyPreferences.localizedContext(context)
        assertEquals("ht", localized.resources.configuration.locales[0].language)
        assertEquals("Paramèt", localized.getString(R.string.open_settings))
        reopened.language = AppLanguage.SYSTEM
        assertSame(context, SellReadyPreferences.localizedContext(context))
        assertNotNull(CurrencyUnit.find(reopened.currencyCode))
    }
}
