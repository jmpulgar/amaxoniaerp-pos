package com.amaxonia.pos.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import com.amaxonia.pos.domain.model.money.PriceScale
import java.util.Locale

/** Decimales del precio unitario de la empresa; se provee en la raíz desde la caja activa. */
val LocalPriceDecimals = compositionLocalOf { PriceScale.DEFAULT }

/** Precio unitario con los decimales de la empresa. Los importes siguen a 2. */
@Composable
@ReadOnlyComposable
fun unitPriceText(
    price: Double,
    locale: Locale = Locale.getDefault(),
): String = PriceScale.format(price, LocalPriceDecimals.current, locale)
