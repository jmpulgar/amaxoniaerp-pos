package com.amaxonia.pos.domain.model.money

import java.math.BigDecimal
import java.util.Locale

/**
 * Decimales del precio unitario de la empresa (`decimalesPrecio` de la caja, 2..5). Es aparte de
 * [Money.SCALE]: importes de línea, impuesto, descuentos, totales y pagos van siempre a 2.
 */
object PriceScale {
    const val DEFAULT = Money.SCALE
    const val MAX = 5

    fun normalize(decimals: Int?): Int = decimals?.coerceIn(DEFAULT, MAX) ?: DEFAULT

    fun round(
        price: Double,
        decimals: Int,
    ): BigDecimal = BigDecimal.valueOf(price).setScale(decimals, Money.ROUNDING_MODE)

    /** Decimales que trae un precio ya guardado (mínimo 2): sirve para mostrar documentos anteriores. */
    fun of(price: Double): Int = normalize(BigDecimal.valueOf(price).stripTrailingZeros().scale())

    fun format(
        price: Double,
        decimals: Int,
        locale: Locale = Locale.US,
    ): String = String.format(locale, "%.${decimals}f", price)
}
