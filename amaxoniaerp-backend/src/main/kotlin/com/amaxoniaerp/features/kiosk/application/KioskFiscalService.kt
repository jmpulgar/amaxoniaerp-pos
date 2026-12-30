package com.amaxoniaerp.features.kiosk.application

import com.amaxoniaerp.core.time.BusinessClock
import com.amaxoniaerp.features.kiosk.application.dispatch.KioskPostSale
import com.amaxoniaerp.features.kiosk.data.KioskOrderRepository
import com.amaxoniaerp.features.kiosk.data.fiscal.KioskFiscalRepository
import com.amaxoniaerp.features.kiosk.domain.KioskOrderEstado
import com.amaxoniaerp.features.kiosk.domain.KioskOrderRecord
import com.amaxoniaerp.features.kiosk.domain.KioskRequestContext
import com.amaxoniaerp.features.kiosk.domain.fiscal.FiscalTicket
import com.amaxoniaerp.features.kiosk.domain.fiscal.FlowFiscalGateway
import com.amaxoniaerp.features.kiosk.domain.fiscal.KioskFiscalConfirmRequest
import com.amaxoniaerp.features.kiosk.domain.fiscal.KioskFiscalConfirmResponse
import com.amaxoniaerp.features.kiosk.domain.fiscal.KioskFiscalJobResponse
import com.amaxoniaerp.features.kiosk.domain.fiscal.KioskFiscalPendingDto
import org.jetbrains.exposed.sql.Database
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant

/**
 * Factura fiscal de las ventas del kiosco.
 *
 *  1. [job]: Flow arma lo que hay que imprimir.
 *  2. El kiosco se lo manda a la máquina, en la red del local.
 *  3. [confirm]: Flow interpreta la respuesta y guarda el número en la factura.
 *
 * La venta ya está registrada: si algo falla queda en [pending] y el personal la imprime después.
 * Ninguna llamada a Flow ocurre dentro de una transacción (ADR-005).
 */
class KioskFiscalService(
    private val databaseResolver: (countryCode: String, companyDb: String) -> Database,
    private val orderRepository: KioskOrderRepository,
    private val fiscalRepository: KioskFiscalRepository,
    private val flow: FlowFiscalGateway,
    private val epochSeconds: () -> Long = { Instant.now().epochSecond },
    private val postSale: KioskPostSale? = null,
) {
    private val random = SecureRandom()

    suspend fun job(
        kioskContext: KioskRequestContext,
        orderId: String,
    ): Result<KioskFiscalJobResponse> =
        runCatching {
            val (database, order) = requireInvoicedOrder(kioskContext, orderId)
            val job = flow.requestJob(issueTicket(database, kioskContext, order))
            KioskFiscalJobResponse(
                orderNumber = order.codigoPedido,
                job = job.job,
                fiscalNumber = job.fiscalNumber,
                message = job.message,
            )
        }

    suspend fun confirm(
        kioskContext: KioskRequestContext,
        orderId: String,
        request: KioskFiscalConfirmRequest,
    ): Result<KioskFiscalConfirmResponse> =
        runCatching {
            val (database, order) = requireInvoicedOrder(kioskContext, orderId)
            val ticket = issueTicket(database, kioskContext, order)
            val confirmation = flow.confirm(ticket, request.answer, request.fiscalNumber?.trim()?.ifEmpty { null })
            if (confirmation.fiscalNumber != null) order.idFactura?.let { postSale?.invoicePrinted(database, kioskContext, it) }
            KioskFiscalConfirmResponse(
                orderNumber = order.codigoPedido,
                fiscalNumber = confirmation.fiscalNumber,
                canRetry = confirmation.canRetry,
                message = confirmation.message,
            )
        }

    /** Vacío si la caja no tiene máquina fiscal. */
    suspend fun pending(kioskContext: KioskRequestContext): Result<List<KioskFiscalPendingDto>> =
        runCatching {
            val database = databaseResolver(kioskContext.countryCode, kioskContext.companyDb)
            if (!fiscalRepository.hasPrinter(database, kioskContext.countryCode, kioskContext.idCaja)) return@runCatching emptyList()
            fiscalRepository.pending(
                database = database,
                countryCode = kioskContext.countryCode,
                deviceId = kioskContext.deviceId,
                since = BusinessClock.todayForCountry(kioskContext.countryCode).minusDays(PENDING_DAYS),
            )
        }

    private suspend fun requireInvoicedOrder(
        kioskContext: KioskRequestContext,
        orderId: String,
    ): Pair<Database, KioskOrderRecord> {
        val database = databaseResolver(kioskContext.countryCode, kioskContext.companyDb)
        check(fiscalRepository.hasPrinter(database, kioskContext.countryCode, kioskContext.idCaja)) {
            "Esta caja no tiene impresora fiscal (Flow › Caja › Impresora fiscal)"
        }
        val order = requireNotNull(orderRepository.findOrderRecordById(database, orderId)) { "Pedido $orderId no encontrado" }
        require(order.idDispositivo == kioskContext.deviceId) { "El pedido no pertenece a este dispositivo" }
        check(order.estado == KioskOrderEstado.FACTURADO && order.idFactura != null) {
            "El pedido ${order.codigoPedido} todavía no está facturado"
        }
        return database to order
    }

    /** Flow sólo guarda el resumen del boleto: leer la base no basta para usarlo. */
    private suspend fun issueTicket(
        database: Database,
        kioskContext: KioskRequestContext,
        order: KioskOrderRecord,
    ): FiscalTicket {
        val secret = ByteArray(SECRET_BYTES).also(random::nextBytes).toHex()
        val hash = MessageDigest.getInstance("SHA-256").digest(secret.toByteArray()).toHex()
        fiscalRepository.saveTicket(database, order.id, hash, epochSeconds() + TICKET_SECONDS)
        return FiscalTicket(companyDb = kioskContext.companyDb, orderId = order.id, secret = secret)
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private companion object {
        const val SECRET_BYTES = 32
        const val TICKET_SECONDS = 120L
        const val PENDING_DAYS = 30L
    }
}
