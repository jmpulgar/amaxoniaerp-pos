package com.amaxonia.kiosk.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import com.amaxonia.kiosk.core.money.Money
import com.amaxonia.kiosk.core.money.UnitPrice
import com.amaxonia.kiosk.core.network.KioskChargeDto
import com.amaxonia.kiosk.core.network.KioskCurrencyConfig
import java.math.BigDecimal

/** Symbol of the currency the company's prices are in; provided once at the root from the config. */
val LocalPriceSymbol = staticCompositionLocalOf { DOLLAR_SYMBOL }

/** Decimals of the company's unit prices; provided once at the root from the config. */
val LocalPriceDecimals = staticCompositionLocalOf { UnitPrice.MIN_DECIMALS }

private const val DOLLAR_SYMBOL = "$"

/** "USD" (Panamá) is shown as "$"; Venezuela sends the symbol itself ("€", "$"). */
val KioskCurrencyConfig.priceSymbol: String
    get() = if (base.isBlank() || base.equals("USD", ignoreCase = true)) DOLLAR_SYMBOL else base

/** A price in the company's currency ("$5.50", "€5.50"). */
@Composable
fun Money.priceText(): String = toDisplayString(LocalPriceSymbol.current)

/** A unit price in the company's currency and price decimals ("$5.50", "$0.014"). */
@Composable
fun UnitPrice.priceText(): String = toDisplayString(LocalPriceSymbol.current, LocalPriceDecimals.current)

/**
 * The amount in the currency it will be charged in ("Bs. 36.50"), or an empty string when prices
 * and charges share the same currency (e.g. Panamá).
 */
fun Money.secondaryText(currency: KioskCurrencyConfig): String {
    val secondary = currency.secondary ?: return ""
    val rate = runCatching { BigDecimal(currency.rate) }.getOrDefault(BigDecimal.ZERO)
    return toSecondaryCurrency(rate, secondary)
}

/** Same as [Money.secondaryText] for a unit price, keeping the company's price decimals. */
fun UnitPrice.secondaryText(
    currency: KioskCurrencyConfig,
    decimals: Int,
): String {
    val secondary = currency.secondary ?: return ""
    val rate = runCatching { BigDecimal(currency.rate) }.getOrDefault(BigDecimal.ZERO)
    return toSecondaryCurrency(rate, secondary, decimals)
}

/** The exact amount the server fixed for this order ("Bs. 11,782.86"). */
fun KioskChargeDto.displayText(): String = Money.fromString(amount).toDisplayString("$currency ")
