package com.amaxoniaerp.features.kiosk.application

import com.amaxoniaerp.features.kiosk.data.KioskOrderRepository
import com.amaxoniaerp.features.kiosk.domain.KioskOrderEstado
import com.amaxoniaerp.features.kiosk.domain.KioskOrderRecord
import com.amaxoniaerp.features.kiosk.domain.KioskPaymentReviewResponse
import com.amaxoniaerp.features.kiosk.domain.KioskRequestContext
import org.jetbrains.exposed.sql.Database

/**
 * Cobros con punto de pago cuya respuesta se perdió (red cortada, equipo apagado a mitad del cobro).
 *
 * El kiosco no sabe si el cliente pagó, así que el pedido queda POR_VERIFICAR: ni se factura ni se
 * vuelve a cobrar. El personal mira el punto y decide: si aprobó, el kiosco registra el pago con
 * `/pay`; si no cobró, [discard] anula el pedido.
 */
class KioskPaymentReviewService(
    private val kioskOrderRepository: KioskOrderRepository,
) {
    suspend fun markUnknown(
        database: Database,
        kioskContext: KioskRequestContext,
        orderId: String,
    ): KioskPaymentReviewResponse {
        kioskOrderRepository.changeEstado(
            database = database,
            orderId = requireOwnOrder(database, kioskContext, orderId).id,
            from = setOf(KioskOrderEstado.COTIZADO),
            to = KioskOrderEstado.POR_VERIFICAR,
            motivo = "Se perdió la respuesta del punto de pago. Revise en el punto si el cobro salió aprobado.",
        )
        return review(database, kioskContext, orderId)
    }

    /** @throws IllegalStateException si el pedido ya está pagado. */
    suspend fun discard(
        database: Database,
        kioskContext: KioskRequestContext,
        orderId: String,
    ): KioskPaymentReviewResponse {
        kioskOrderRepository.changeEstado(
            database = database,
            orderId = requireOwnOrder(database, kioskContext, orderId).id,
            from = setOf(KioskOrderEstado.COTIZADO, KioskOrderEstado.POR_VERIFICAR),
            to = KioskOrderEstado.ANULADO,
            motivo = "El personal revisó el punto de pago: no se cobró.",
        )
        return review(database, kioskContext, orderId).also {
            check(it.status == KioskOrderEstado.ANULADO) { "El pedido ${it.orderNumber} ya está pagado" }
        }
    }

    private suspend fun review(
        database: Database,
        kioskContext: KioskRequestContext,
        orderId: String,
    ): KioskPaymentReviewResponse =
        requireOwnOrder(database, kioskContext, orderId).let { KioskPaymentReviewResponse(it.codigoPedido, it.estado) }

    private suspend fun requireOwnOrder(
        database: Database,
        kioskContext: KioskRequestContext,
        orderId: String,
    ): KioskOrderRecord {
        val order = requireNotNull(kioskOrderRepository.findOrderRecordById(database, orderId)) { "Pedido $orderId no encontrado" }
        require(order.idDispositivo == kioskContext.deviceId) { "El pedido no pertenece a este dispositivo" }
        return order
    }
}
