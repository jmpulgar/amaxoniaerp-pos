package com.amaxonia.pos.domain.model

import com.amaxonia.pos.domain.model.money.Money
import com.amaxonia.pos.domain.model.money.PriceScale
import java.math.BigDecimal

/** Importes de una línea de venta, pedido o mesa, listos para el contrato del backend. */
data class SaleLineAmounts(
    val tax: Double,
    val unitWithoutTax: Double,
    val discount: Double,
    val discountAmount: Double,
    val totalWithoutTax: Double,
    val totalWithTax: Double,
)

/**
 * Matemática única de las líneas: el unitario va con los decimales de precio de la empresa y los
 * importes siempre a [Money.SCALE].
 */
object SaleLineMath {
    // Tax percentage division needs extra precision to avoid rounding
    // the divisor (1 + tax/100) before multiplying back. 6 fractional
    // digits on a percent is sub-microcent and never affects a scale-2
    // monetary output.
    private const val MATH_SCALE = 6

    // Tres decimales es lo que guarda el backend; con precios a 2 se conserva la escala histórica.
    private const val EXTENDED_QUANTITY_SCALE = 3
    private const val MAX_DISCOUNT = 100.0
    private val PERCENT_BASE: BigDecimal = BigDecimal.valueOf(MAX_DISCOUNT)
    private val MODE = Money.ROUNDING_MODE

    fun unitWithoutTax(
        unitPriceWithTax: Double,
        tax: Double,
        priceDecimals: Int,
    ): BigDecimal {
        val unitWithTax = PriceScale.round(unitPriceWithTax, priceDecimals)
        return if (tax <= 0.0) unitWithTax else unitWithTax.divide(taxDivisor(tax), priceDecimals, MODE)
    }

    fun amounts(
        item: CartItem,
        defaultTaxRate: Double,
    ): SaleLineAmounts {
        val product = item.product
        val tax = if (product.isExempt) 0.0 else product.taxRate.takeIf { it > 0.0 } ?: defaultTaxRate
        val unit = unitWithoutTax(item.unitPriceWithTax, tax, item.priceDecimals)
        val quantityScale = if (item.priceDecimals > PriceScale.DEFAULT) EXTENDED_QUANTITY_SCALE else Money.SCALE
        val quantity = BigDecimal.valueOf(item.quantityDecimal).setScale(quantityScale, MODE)
        val subtotal = money(unit.multiply(quantity))
        val discount = item.discountPercent.coerceIn(0.0, MAX_DISCOUNT)
        val discountAmount = money(subtotal.multiply(percent(discount)))
        val totalWithoutTax = money(subtotal - discountAmount).max(BigDecimal.ZERO)
        val totalWithTax = if (tax <= 0.0) totalWithoutTax else money(totalWithoutTax.multiply(taxDivisor(tax)))
        return SaleLineAmounts(
            tax = tax,
            unitWithoutTax = unit.toDouble(),
            discount = discount,
            discountAmount = discountAmount.toDouble(),
            totalWithoutTax = totalWithoutTax.toDouble(),
            totalWithTax = totalWithTax.toDouble(),
        )
    }

    private fun money(value: BigDecimal): BigDecimal = value.setScale(Money.SCALE, MODE)

    private fun percent(value: Double): BigDecimal = money(BigDecimal.valueOf(value)).divide(PERCENT_BASE, MATH_SCALE, MODE)

    private fun taxDivisor(tax: Double): BigDecimal = BigDecimal.ONE.add(percent(tax))
}
