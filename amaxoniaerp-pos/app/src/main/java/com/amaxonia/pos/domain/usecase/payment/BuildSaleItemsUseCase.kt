package com.amaxonia.pos.domain.usecase.payment

import com.amaxonia.pos.domain.model.CartItem
import com.amaxonia.pos.domain.model.SaleLineMath
import com.amaxonia.pos.domain.model.money.Money
import com.amaxonia.pos.domain.model.options.ProductComposition
import com.amaxonia.pos.domain.model.options.SelectedOption
import com.amaxonia.pos.domain.model.sales.SaleItemDto
import com.amaxonia.pos.domain.model.sales.SaleLotDto
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

data class BuildSaleItemsInput(
    val cartItems: List<CartItem>,
    val warehouseId: Int,
    val sellerId: Int,
    val defaultTaxRate: Double,
)

/**
 * Per-line sale math ([SaleLineMath]): amounts at the same [Money.SCALE]
 * used by the rest of the money flow, unit price at the company price scale
 * ([CartItem.priceDecimals]). Keeping these intermediate values
 * exact prevents the kind of upstream IEEE-754 residue (e.g.
 * `6.8999999999999995` for a $6.90 line) that previously propagated into
 * [CalculateSaleTotalsUseCase] and crashed [MinorUnitMoney] at persistence
 * time.
 *
 * Monetary outputs (precio, descuento monto, total sin/con iva) are emitted
 * as `Double` because [SaleItemDto] is the wire contract of an installed
 * backend; each Double is the lossless representation of its scaled
 * BigDecimal. Quantity and tax-rate fields stay `Double` because they are
 * not monetary magnitudes.
 */
class BuildSaleItemsUseCase {
    operator fun invoke(input: BuildSaleItemsInput): List<SaleItemDto> = input.cartItems.map { item -> item.toSaleItem(input) }

    private fun CartItem.toSaleItem(input: BuildSaleItemsInput): SaleItemDto {
        val amounts = SaleLineMath.amounts(this, input.defaultTaxRate)
        return SaleItemDto(
            idItem = product.id.toInt(),
            codVendedor = codVendedor.takeIf { it > 0 } ?: input.sellerId,
            itemAlmacen = input.warehouseId,
            itemDescripcion = product.description,
            itemCantidad = quantityDecimal,
            itemPrecioSinIva = amounts.unitWithoutTax,
            itemDescuento = amounts.discount,
            itemMontoDescuento = amounts.discountAmount,
            itemPIva = amounts.tax,
            itemTotalSinIva = amounts.totalWithoutTax,
            itemTotalConIva = amounts.totalWithTax,
            itemCantidadTotal = quantityTotal,
            cantidadBulto = bulkQuantity.toInt().coerceAtLeast(1),
            unidadEmpaque = product.packageLabel,
            itemUnidadEmpaque = itemUnitPackage,
            esProductoFisico = !product.isService,
            itemCodigo = product.code,
            itemReferencia = product.reference,
            idSegmento = product.gobSegment.toIntOrNull(),
            idFamilia = product.gobFamily.toIntOrNull(),
            poseeConfiguracionLote = if (hasLotConfig) "si" else "no",
            codigosLote = toSaleLots(),
            promocionTipo = promocionTipo,
            promocionId = promocionId.orEmpty(),
            promocionCantidad = if (isPromotionLine) promocionVeces.toDouble() else 0.0,
            promocionCodigo = promocionCodigo,
            promocionNombre = promocionNombre,
            promocionGrupo = promocionGrupo,
            promocionDetalleId = promocionDetalleId,
            composicion = serializeComposition(composition),
        )
    }

    private fun serializeComposition(composition: ProductComposition?): String =
        composition?.takeIf { it.opciones.isNotEmpty() }?.let { comp ->
            Json.encodeToString(
                ListSerializer(SelectedOption.serializer()),
                comp.opciones,
            )
        }.orEmpty()

    private fun CartItem.toSaleLots(): List<SaleLotDto> =
        lotAssignments.map { lot ->
            SaleLotDto(
                idLoteItem = lot.idLoteItem.toLongOrNull() ?: 0L,
                codigoLoteItem = lot.codigoLote,
                cantidad = lot.cantidad,
                idAlmacen = lot.almacen,
            )
        }
}
