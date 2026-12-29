package com.amaxonia.pos.domain.usecase.mesas

import com.amaxonia.pos.domain.model.CartItem
import com.amaxonia.pos.domain.model.SaleLineMath
import com.amaxonia.pos.domain.model.mesas.CrearPedidoMesaItemRequest

data class BuildPedidoMesaItemsInput(
    val cartItems: List<CartItem>,
    val warehouseId: Int,
    val sellerId: Int,
    val defaultTaxRate: Double,
)

/**
 * Convierte [CartItem] del carrito compartido a [CrearPedidoMesaItemRequest]. Replica el mapping
 * de [com.amaxonia.pos.domain.usecase.payment.BuildSaleItemsUseCase] porque el backend valida los
 * mismos campos (`_item_*`, `_cantidad_bulto`, `unidad_empaque`, promocion_*). No se duplica el
 * carrito: solo se transforma su contenido para serializarlo como líneas de pedido de mesa.
 *
 * Notas fiscales del dominio:
 * - El pedido se almacena con `precioSinIva` y se recalcula en facturación; aquí usamos la misma
 *   matemática del flujo de venta ([SaleLineMath]) para evitar residuos IEEE-754.
 * - El almacén (`itemAlmacen`) y el vendedor provienen de la caja activa: el backend no los acepta
 *   nulos y se reproducen tal cual SaleItemDto.
 */
class BuildPedidoMesaItemsUseCase {
    operator fun invoke(input: BuildPedidoMesaItemsInput): List<CrearPedidoMesaItemRequest> =
        input.cartItems.map { item -> item.toPedidoItem(input) }

    private fun CartItem.toPedidoItem(input: BuildPedidoMesaItemsInput): CrearPedidoMesaItemRequest {
        val amounts = SaleLineMath.amounts(this, input.defaultTaxRate)

        return CrearPedidoMesaItemRequest(
            productoId = product.id.toInt(),
            itemAlmacen = input.warehouseId,
            itemCodigo = product.code,
            itemDescripcion = product.description,
            itemCantidad = quantityDecimal,
            itemPrecioSinIva = amounts.unitWithoutTax,
            itemDescuento = amounts.discount,
            itemMontoDescuento = amounts.discountAmount,
            itemPIva = amounts.tax,
            itemTotalSinIva = amounts.totalWithoutTax,
            itemTotalConIva = amounts.totalWithTax,
            cantidadBulto = bulkQuantity.toInt().coerceAtLeast(1),
            unidadEmpaque = itemUnitPackage,
            notas = null,
            promocionId = promocionId,
            promocionTipo = promocionTipo.ifBlank { null },
            promocionDetalleId = promocionDetalleId.ifBlank { null },
        )
    }
}
