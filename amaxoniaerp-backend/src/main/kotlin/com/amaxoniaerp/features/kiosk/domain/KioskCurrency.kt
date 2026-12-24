package com.amaxoniaerp.features.kiosk.domain

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Monedas con que vende el kiosco.
 *
 * Sin multimoneda sólo hay [priceSymbol]: los precios y el cobro son en la misma moneda. Con
 * multimoneda (Venezuela) los precios están en una moneda de referencia ([priceSymbol], p. ej. "€")
 * y se cobra y se factura en la moneda base ([chargeSymbol], "Bs.") a la tasa de [exchange].
 */
data class KioskCurrency(
    val priceSymbol: String,
    val chargeSymbol: String? = null,
    val exchange: KioskExchangeRate? = null,
) {
    /** Monto a cobrar por un total en la moneda de los precios; null si se cobra en esa misma moneda. */
    fun chargeFor(total: BigDecimal): KioskCharge? {
        if (chargeSymbol == null) return null
        checkNotNull(exchange) { "No hay tasa de cambio cargada. Avise al personal." }
        return KioskCharge(
            amount = exchange.convert(total),
            currency = chargeSymbol,
            rate = exchange.rate,
            idTasa = exchange.idTasa,
        )
    }
}

/** Fila de `tasas_cambio`: unidades de la moneda base por una de la moneda de los precios. */
data class KioskExchangeRate(
    val idTasa: Int,
    val rate: BigDecimal,
) {
    /** Misma cuenta que la factura (`MonetaryContext.toBase`): así cobro y factura dan lo mismo. */
    fun convert(total: BigDecimal): BigDecimal =
        total
            .setScale(MONEY_SCALE, RoundingMode.HALF_UP)
            .multiply(rate.setScale(RATE_SCALE, RoundingMode.HALF_UP))
            .setScale(MONEY_SCALE, RoundingMode.HALF_UP)

    private companion object {
        const val MONEY_SCALE = 2
        const val RATE_SCALE = 8
    }
}

/** Monto a cobrar de un pedido, congelado al cotizar (`kiosco_pedido.total_cobro` y compañía). */
data class KioskCharge(
    val amount: BigDecimal,
    val currency: String,
    val rate: BigDecimal,
    val idTasa: Int,
) {
    fun toDto(): KioskChargeDto =
        KioskChargeDto(
            amount = amount.toPlainString(),
            currency = currency,
            rate = rate.stripTrailingZeros().toPlainString(),
        )
}
