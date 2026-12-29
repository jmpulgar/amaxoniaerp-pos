package com.amaxoniaerp.features.items.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ItemsTaxRateInferenceTest {
    @Test
    fun `cheap Panama item whose rounded prices look like 8 percent resolves to legal 7 percent`() {
        // 0.50 * 1.07 = 0.535 -> 0.54; derivar de los precios daría un 8 % ilegal.
        assertEquals(7.0, inferLegalTaxRate(listOf(0.50 to 0.54), "PA"))
    }

    @Test
    fun `all price levels must agree on the inferred rate`() {
        assertEquals(10.0, inferLegalTaxRate(listOf(1.00 to 1.10, 20.00 to 22.00), "PA"))
    }

    @Test
    fun `when no legal rate reproduces the prices the closest to the derived rate wins`() {
        // 9.30 -> 10.05 son 8.06 %: no cuadra exacto con ninguna; la más cercana en PA es 7 %.
        assertEquals(7.0, inferLegalTaxRate(listOf(9.30 to 10.05), "PA"))
    }

    @Test
    fun `Venezuela uses its own legal rates`() {
        assertEquals(16.0, inferLegalTaxRate(listOf(10.00 to 11.60), "VE"))
        assertEquals(8.0, inferLegalTaxRate(listOf(10.00 to 10.80), "VE"))
    }

    @Test
    fun `no taxed price levels means nothing to infer`() {
        assertNull(inferLegalTaxRate(emptyList(), "PA"))
    }

    @Test
    fun `with 3 decimals tiny prices still resolve to the legal rate`() {
        // 0.014 * 1.16 = 0.01624 -> 0.016; 0.100 * 1.08 = 0.108.
        assertEquals(16.0, inferLegalTaxRate(listOf(0.014 to 0.016), "VE", priceDecimals = 3))
        assertEquals(8.0, inferLegalTaxRate(listOf(0.100 to 0.108), "VE", priceDecimals = 3))
    }
}
