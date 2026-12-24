package com.amaxonia.kiosk.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.amaxonia.kiosk.core.money.Money
import com.amaxonia.kiosk.core.network.KioskChargeDto
import com.amaxonia.kiosk.core.network.KioskCurrencyConfig
import java.math.BigDecimal

/** Symbol of the currency the company's prices are in; provided once at the root from the config. */
val LocalPriceSymbol = staticCompositionLocalOf { DOLLAR_SYMBOL }

private const val DOLLAR_SYMBOL = "$"

/** "USD" (Panamá) is shown as "$"; Venezuela sends the symbol itself ("€", "$"). */
val KioskCurrencyConfig.priceSymbol: String
    get() = if (base.isBlank() || base.equals("USD", ignoreCase = true)) DOLLAR_SYMBOL else base

/** A price in the company's currency ("$5.50", "€5.50"). */
@Composable
fun Money.priceText(): String = toDisplayString(LocalPriceSymbol.current)

/**
 * The amount in the currency it will be charged in ("Bs. 36.50"), or an empty string when prices
 * and charges share the same currency (e.g. Panamá).
 */
fun Money.secondaryText(currency: KioskCurrencyConfig): String {
    val secondary = currency.secondary ?: return ""
    val rate = runCatching { BigDecimal(currency.rate) }.getOrDefault(BigDecimal.ZERO)
    return toSecondaryCurrency(rate, secondary)
}

/** The exact amount the server fixed for this order ("Bs. 11,782.86"). */
fun KioskChargeDto.displayText(): String = Money.fromString(amount).toDisplayString("$currency ")
