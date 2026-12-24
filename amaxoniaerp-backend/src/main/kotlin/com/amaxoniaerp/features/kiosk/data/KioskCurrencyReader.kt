package com.amaxoniaerp.features.kiosk.data

import com.amaxoniaerp.features.companies.data.ParametrosGeneralesTableFactory
import com.amaxoniaerp.features.companies.data.ParametrosGeneralesTableVE
import com.amaxoniaerp.features.companies.data.TasasCambioTableFactory
import com.amaxoniaerp.features.companies.data.TasasCambioTableVE
import com.amaxoniaerp.features.kiosk.domain.KioskCurrency
import com.amaxoniaerp.features.kiosk.domain.KioskExchangeRate
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.selectAll
import java.math.BigDecimal

/**
 * Única lectura de las monedas del kiosco; la usan `/config` (lo que se muestra) y la cotización
 * (lo que se cobra). Mismas reglas que la venta (`resolveMonetaryContext`): con multimoneda los
 * precios van en la moneda secundaria y se cobra en la base. Se llama dentro de una transacción.
 */
internal object KioskCurrencyReader {
    private const val DEFAULT_CURRENCY = "USD"

    fun read(countryCode: String): KioskCurrency {
        val params = ParametrosGeneralesTableFactory.forCountry(countryCode)
        val row =
            if (params is ParametrosGeneralesTableVE) {
                params
                    .selectAll()
                    .orderBy(params.codEmpresa)
                    .limit(1)
                    .singleOrNull()
            } else {
                null
            }
        if (row == null || params !is ParametrosGeneralesTableVE) return KioskCurrency(DEFAULT_CURRENCY)

        val base = row[params.abrMonedaBase].trim().ifBlank { DEFAULT_CURRENCY }
        if (!params.usaMultimoneda(row)) return KioskCurrency(base)

        return KioskCurrency(
            priceSymbol = row[params.abrMonedaSecundaria].trim().ifBlank { DEFAULT_CURRENCY },
            chargeSymbol = base,
            exchange = latestRate(row[params.monedaSecundaria], row[params.monedaBase] ?: 1),
        )
    }

    private fun latestRate(
        monedaSecundaria: Int,
        monedaBase: Int,
    ): KioskExchangeRate? {
        val rates = TasasCambioTableFactory.forCountry("VE") as TasasCambioTableVE
        return rates
            .selectAll()
            .where { (rates.divisa eq monedaSecundaria) and (rates.monedabase eq monedaBase) }
            .orderBy(rates.id to SortOrder.DESC)
            .limit(1)
            .singleOrNull()
            ?.takeIf { it[rates.tasaInversa] > BigDecimal.ZERO }
            ?.let { KioskExchangeRate(idTasa = it[rates.id].toInt(), rate = it[rates.tasaInversa]) }
    }
}
