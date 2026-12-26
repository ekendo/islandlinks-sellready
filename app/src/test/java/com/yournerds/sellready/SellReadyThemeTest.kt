package com.yournerds.sellready

import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class SellReadyThemeTest {
    @Test
    fun dayAndNightSetPrimaryTextApartFromTheBackground() {
        val day = sellReadyColorScheme(dark = false)
        val night = sellReadyColorScheme(dark = true)

        assertTrue(day.background.luminance() > day.primary.luminance())
        assertTrue(night.background.luminance() < night.primary.luminance())
    }
}
