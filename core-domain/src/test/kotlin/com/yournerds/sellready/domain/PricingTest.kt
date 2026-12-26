package com.yournerds.sellready.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PricingTest {
    @Test fun feesShippingAndAcquisitionCostAreSeparate() {
        val inputs = PricingInputs(CurrencyUnit.USD, 800, 2500, 1000, 30, 0, 500, 100)
        assertEquals(ProceedsEstimate(1620, 820), estimate(inputs))
        assertEquals(ProceedsEstimate(1620, null), estimate(inputs.copy(acquisitionMinor = null)))
        assertNull(estimate(inputs.copy(targetMinor = null)))
    }

    @Test fun feeUsesGrossWithHalfUpRoundingAndAllowsLosses() {
        val inputs = PricingInputs(CurrencyUnit.USD, 5, 5, 1000, 0, 10, 16)
        assertEquals(ProceedsEstimate(-3, -8), estimate(inputs))
    }

    @Test fun largeInputsDoNotOverflowPercentageCalculation() {
        val max = PricingInputs.MAX_MINOR
        val inputs = PricingInputs(CurrencyUnit.KWD, 0, max, 10000, buyerShippingMinor = max)
        assertEquals(ProceedsEstimate(0, 0), estimate(inputs))
    }
}
