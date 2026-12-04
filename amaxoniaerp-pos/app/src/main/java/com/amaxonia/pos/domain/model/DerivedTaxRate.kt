package com.amaxonia.pos.domain.model

import kotlin.math.abs

/**
 * Tasa de impuesto deducida de los precios de un producto cuando el catálogo no la trae.
 *
 * Derivar `(precioConImpuesto - precio) / precio` sobre montos redondeados a centavos nunca da
 * la tasa exacta (0.91 / 0.85 = 7.06 %), y la DGI rechaza cualquier tasa que no sea legal
 * (error 2152). Por eso el resultado se ajusta a la tasa legal más cercana (Panamá 7/10/15 %,
 * Venezuela 8/16 %); sólo si ninguna está cerca se conserva la derivada.
 */
object DerivedTaxRate {
    private val LEGAL_RATES = listOf(7.0, 8.0, 10.0, 15.0, 16.0)
    private const val MAX_ROUNDING_DRIFT = 0.5
    private const val PERCENT = 100.0

    fun fromPrices(prices: List<PriceLevel>): Double? {
        // El nivel de mayor precio es el que menos distorsiona el redondeo a centavos.
        val level =
            prices
                .filter { it.price > 0.0 && it.pricePlusTax > it.price }
                .maxByOrNull { it.price } ?: return null
        val derived = (level.pricePlusTax - level.price) / level.price * PERCENT
        val closest = LEGAL_RATES.minBy { abs(it - derived) }
        return if (abs(closest - derived) <= MAX_ROUNDING_DRIFT) closest else derived
    }
}
