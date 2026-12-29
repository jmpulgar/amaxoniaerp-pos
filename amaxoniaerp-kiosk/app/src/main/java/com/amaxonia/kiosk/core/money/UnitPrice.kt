package com.amaxonia.kiosk.core.money

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/**
 * Precio unitario (o extra de combo) con los decimales que usa la empresa: 2 a 5. Solo el unitario
 * lleva más de 2; al multiplicar por la cantidad se obtiene un importe ([Money], siempre a 2).
 */
class UnitPrice private constructor(
    val amount: BigDecimal,
) {
    operator fun plus(other: UnitPrice): UnitPrice = UnitPrice(amount.add(other.amount))

    operator fun times(quantity: Int): Money = Money(amount.multiply(BigDecimal(quantity)).setScale(MIN_DECIMALS, RoundingMode.HALF_UP))

    /** Nunca oculta decimales que el precio sí trae, aunque [decimals] sea menor. */
    fun toDisplayString(
        symbol: String = "$",
        decimals: Int = MIN_DECIMALS,
    ): String {
        val shown = maxOf(normalizeDecimals(decimals), amount.stripTrailingZeros().scale())
        return symbol + format(amount, shown)
    }

    /** Unitario en la moneda de cobro ("Bs. 4.219"), o vacío si no hay tasa. */
    fun toSecondaryCurrency(
        rate: BigDecimal,
        symbol: String,
        decimals: Int = MIN_DECIMALS,
    ): String = if (rate.signum() <= 0) "" else "$symbol ${format(amount.multiply(rate), normalizeDecimals(decimals))}"

    override fun equals(other: Any?): Boolean = other is UnitPrice && amount.compareTo(other.amount) == 0

    override fun hashCode(): Int = amount.stripTrailingZeros().hashCode()

    override fun toString(): String = toDisplayString()

    companion object {
        const val MIN_DECIMALS = 2
        const val MAX_DECIMALS = 5
        val ZERO = UnitPrice(BigDecimal.ZERO)

        fun normalizeDecimals(decimals: Int): Int = decimals.coerceIn(MIN_DECIMALS, MAX_DECIMALS)

        fun fromString(value: String): UnitPrice {
            val clean = value.replace(",", "").trim()
            val parsed = if (clean.isBlank()) BigDecimal.ZERO else BigDecimal(clean)
            return UnitPrice(parsed.setScale(MAX_DECIMALS, RoundingMode.HALF_UP))
        }

        private fun format(
            value: BigDecimal,
            decimals: Int,
        ): String = String.format(Locale.US, "%,.${decimals}f", value.setScale(decimals, RoundingMode.HALF_UP))
    }
}
