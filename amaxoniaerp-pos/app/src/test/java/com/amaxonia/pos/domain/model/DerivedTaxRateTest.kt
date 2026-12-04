package com.amaxonia.pos.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DerivedTaxRateTest {
    private fun level(
        price: Double,
        plusTax: Double,
    ) = PriceLevel(label = "A", price = price, pricePlusTax = plusTax)

    @Test
    fun `rounded prices snap to the legal rate instead of 7_06 percent`() {
        // Caso real rechazado por la DGI (2152): COCA COLA LATA 0.85 -> 0.91.
        assertEquals(7.0, DerivedTaxRate.fromPrices(listOf(level(0.85, 0.91)))!!, 0.0)
    }

    @Test
    fun `largest price level is used and snapped`() {
        assertEquals(10.0, DerivedTaxRate.fromPrices(listOf(level(0.33, 0.37), level(12.0, 13.2)))!!, 0.0)
    }

    @Test
    fun `no taxed level returns null`() {
        assertNull(DerivedTaxRate.fromPrices(listOf(level(1.0, 1.0))))
    }
}
