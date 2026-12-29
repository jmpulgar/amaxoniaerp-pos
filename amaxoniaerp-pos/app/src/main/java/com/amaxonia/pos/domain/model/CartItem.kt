package com.amaxonia.pos.domain.model

import com.amaxonia.pos.domain.model.money.Money
import com.amaxonia.pos.domain.model.money.PriceScale
import com.amaxonia.pos.domain.model.options.ProductComposition
import kotlinx.serialization.Serializable

private const val COD_TIPO_PRECIO_B = 3
private const val COD_TIPO_PRECIO_C = 4
private const val COD_TIPO_PRECIO_D = 5
private const val COD_TIPO_PRECIO_E = 6
private const val COD_TIPO_PRECIO_F = 7

@Serializable
data class LotAssignment(
    val idLoteItem: String,
    val codigoLote: String,
    val vencimiento: String? = null,
    val cantidad: Int,
    val almacen: Int = 0,
)

data class CartItem(
    val product: Product,
    val quantity: Int = 1,
    val codVendedor: Int = 0,
    val unitPriceWithTax: Double = product.prices.firstOrNull()?.pricePlusTax ?: 0.0,
    val quantityDecimal: Double = quantity.toDouble(),
    val itemUnitPackage: String = if (product.bulkQuantity > 1.0) "EMPAQUE" else "UNIDAD",
    val discountPercent: Double = 0.0,
    val hasLotConfig: Boolean = false,
    val lotAssignments: List<LotAssignment> = emptyList(),
    val promocionId: String? = null,
    val promocionCodigo: String = "",
    val promocionNombre: String = "",
    val promocionTipo: String = "",
    val promocionGrupo: String = "",
    val promocionDetalleId: String = "",
    val promocionVeces: Int = 1,
    val selectedPriceLabel: String = "A",
    val isManualPrice: Boolean = false,
    val composition: ProductComposition? = null,
    /** Decimales del precio unitario de la empresa; los asigna el carrito. */
    val priceDecimals: Int = PriceScale.DEFAULT,
) {
    /**
     * Con más de 2 decimales las cantidades son grandes (gramos) y recortar tarde descuadra: el
     * unitario se redondea a su escala y cada importe a centavos, igual que `BuildSaleItemsUseCase`.
     * Con 2 se conserva el cálculo histórico, que solo redondea al totalizar.
     */
    private val hasExtendedPrice: Boolean get() = priceDecimals > PriceScale.DEFAULT

    private fun amount(value: Double): Double = if (hasExtendedPrice) Money.fromDouble(value).toDouble() else value

    val isPromotionLine: Boolean get() = !promocionId.isNullOrBlank()
    val hasComposition: Boolean get() = composition != null && composition.opciones.isNotEmpty()

    val taxRate: Double
        get() {
            if (product.isExempt) return 0.0
            if (product.taxRate > 0.0) return product.taxRate
            val priceDerivedTax = DerivedTaxRate.fromPrices(product.prices)
            if (priceDerivedTax != null && priceDerivedTax > 0.0) return priceDerivedTax
            return 7.0
        }

    val bulkQuantity: Double
        get() = product.bulkQuantity.takeIf { it > 0.0 } ?: 1.0

    val quantityTotal: Double
        get() = if (itemUnitPackage == "EMPAQUE") quantityDecimal * bulkQuantity else quantityDecimal

    val displayUnitLabel: String
        get() = if (itemUnitPackage == "EMPAQUE") product.packageLabel else "UNIDAD"

    val unitPriceWithoutTax: Double
        get() {
            if (hasExtendedPrice) return SaleLineMath.unitWithoutTax(unitPriceWithTax, taxRate, priceDecimals).toDouble()
            return if (taxRate <= 0.0) unitPriceWithTax else unitPriceWithTax / (1.0 + (taxRate / 100.0))
        }

    val subtotalWithoutTax: Double
        get() = amount(unitPriceWithoutTax * quantityDecimal)

    val discountAmountWithoutTax: Double
        get() = amount(subtotalWithoutTax * (discountPercent.coerceIn(0.0, 100.0) / 100.0))

    val totalWithoutTax: Double
        get() = amount((subtotalWithoutTax - discountAmountWithoutTax).coerceAtLeast(0.0))

    val totalWithTax: Double
        get() = if (taxRate <= 0.0) totalWithoutTax else amount(totalWithoutTax * (1.0 + (taxRate / 100.0)))

    val total: Double
        get() = totalWithTax
}

fun codTipoPrecioToLabel(codTipoPrecio: Int?): String =
    when (codTipoPrecio) {
        1, 2 -> "A"
        COD_TIPO_PRECIO_B -> "B"
        COD_TIPO_PRECIO_C -> "C"
        COD_TIPO_PRECIO_D -> "D"
        COD_TIPO_PRECIO_E -> "E"
        COD_TIPO_PRECIO_F -> "F"
        else -> "A"
    }

fun List<CartItem>.computeFinancialSnapshot(): SaleFinancialSnapshot {
    if (isEmpty()) {
        return SaleFinancialSnapshot(0.0, 0.0, 0.0, 0.0, 0.0)
    }
    val subtotalGross =
        fold(com.amaxonia.pos.domain.model.money.Money.ZERO) { sum, item ->
            sum +
                com.amaxonia.pos.domain.model.money.Money
                    .fromDouble(item.subtotalWithoutTax)
        }
    val itemDiscounts =
        fold(com.amaxonia.pos.domain.model.money.Money.ZERO) { sum, item ->
            sum +
                com.amaxonia.pos.domain.model.money.Money
                    .fromDouble(item.discountAmountWithoutTax)
        }
    val subtotalNet =
        fold(com.amaxonia.pos.domain.model.money.Money.ZERO) { sum, item ->
            sum +
                com.amaxonia.pos.domain.model.money.Money
                    .fromDouble(item.totalWithoutTax)
        }
    val totalMoney =
        fold(com.amaxonia.pos.domain.model.money.Money.ZERO) { sum, item ->
            sum +
                com.amaxonia.pos.domain.model.money.Money
                    .fromDouble(item.totalWithTax)
        }
    val tax = (totalMoney - subtotalNet).coerceAtLeast(com.amaxonia.pos.domain.model.money.Money.ZERO)

    runCatching {
        forEachIndexed { index, item ->
            com.amaxonia.pos.core.logging.SafeLog.d(
                "POS-TOTALS",
                "Item[$index]: ${item.product.description} | Price: ${item.unitPriceWithTax} (${item.selectedPriceLabel}) " +
                    "| Qty: ${item.quantityDecimal} | TaxRate: ${item.taxRate}% (isExempt=${item.product.isExempt}) " +
                    "| Disc: ${item.discountPercent}% | SubWithoutTax: ${item.subtotalWithoutTax} " +
                    "| DiscAmount: ${item.discountAmountWithoutTax} " +
                    "| TotWithoutTax: ${item.totalWithoutTax} | TotWithTax: ${item.totalWithTax}",
            )
        }
        com.amaxonia.pos.core.logging.SafeLog.d(
            "POS-TOTALS",
            "FinancialSnapshot -> Gross: ${subtotalGross.toDouble()} | Discounts: ${itemDiscounts.toDouble()} " +
                "| Net: ${subtotalNet.toDouble()} | Tax: ${tax.toDouble()} | Total: ${totalMoney.toDouble()}",
        )
    }

    return SaleFinancialSnapshot(
        subtotalGross = subtotalGross.toDouble(),
        itemDiscounts = itemDiscounts.toDouble(),
        subtotalNet = subtotalNet.toDouble(),
        tax = tax.toDouble(),
        total = totalMoney.toDouble(),
    )
}
