package com.amaxoniaerp.features.kiosk.application.dispatch

import com.amaxoniaerp.features.kiosk.data.fiscal.KioskFiscalRepository
import com.amaxoniaerp.features.kiosk.domain.KioskKitchenTicketDto
import com.amaxoniaerp.features.kiosk.domain.KioskOrderRecord
import com.amaxoniaerp.features.kiosk.domain.KioskRequestContext
import com.amaxoniaerp.features.kiosk.domain.KioskSalePrerequisites
import com.amaxoniaerp.features.posventa.application.InvoiceMailer
import com.amaxoniaerp.features.posventa.application.PostSaleTickets
import com.amaxoniaerp.features.posventa.domain.KitchenPrintGroup
import com.amaxoniaerp.features.posventa.domain.KitchenSale
import com.amaxoniaerp.features.posventa.domain.PostSaleAction
import com.amaxoniaerp.features.posventa.domain.PostSaleException
import com.amaxoniaerp.features.posventa.domain.PostSaleGateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.exposed.sql.Database
import org.slf4j.LoggerFactory
import java.sql.SQLException
import java.util.Base64

/**
 * Lo que sigue a cobrar un pedido del kiosco: mandarlo a cocina y enviar la factura por correo.
 *
 * Flow decide las estaciones y crea las comandas de la pantalla. Las impresas las devuelve la
 * respuesta del pago y las imprime el kiosco: este servidor no llega a las impresoras del local.
 */
class KioskPostSale(
    private val tickets: PostSaleTickets,
    private val gateway: PostSaleGateway,
    private val mailer: InvoiceMailer,
    private val fiscalRepository: KioskFiscalRepository,
    private val scope: CoroutineScope,
    private val timeoutMs: Long = KITCHEN_TIMEOUT_MS,
    private val retryDelayMs: Long = KITCHEN_RETRY_MS,
) {
    private val logger = LoggerFactory.getLogger(KioskPostSale::class.java)

    /** Con máquina fiscal la factura todavía no tiene número: se envía al confirmarlo ([invoicePrinted]). */
    suspend fun invoiced(
        database: Database,
        kioskContext: KioskRequestContext,
        invoiceId: String,
    ) {
        if (!fiscalRepository.hasPrinter(database, kioskContext.countryCode, kioskContext.idCaja)) {
            mailer.send(database, kioskContext.companyDb, invoiceId)
        }
    }

    fun invoicePrinted(
        database: Database,
        kioskContext: KioskRequestContext,
        invoiceId: String,
    ) = mailer.send(database, kioskContext.companyDb, invoiceId)

    /**
     * Comandas que debe imprimir el kiosco. El cliente espera esta respuesta: si Flow tarda, las de la
     * pantalla se reintentan en segundo plano y, si hay impresora de cocina, el pedido sale completo ahí.
     */
    suspend fun sendToKitchen(
        database: Database,
        kioskContext: KioskRequestContext,
        order: KioskOrderRecord,
        prereqs: KioskSalePrerequisites,
        idCajaSecuencia: String = "",
    ): List<KioskKitchenTicketDto> {
        val sale = KitchenSale(kioskContext.idSucursal, kioskContext.codVendedor, kioskContext.idAlmacen, idCajaSecuencia)
        val groups =
            withTimeoutOrNull(timeoutMs) { request(database, kioskContext, order, sale) }
                ?: wholeOrder(order, prereqs).also { retryLater(database, kioskContext, order, sale) }
        val names = prereqs.itemDetails.mapValues { it.value.description }
        return groups.mapNotNull { group ->
            val items = order.items.filter { it.linea in group.lines }
            if (items.isEmpty()) return@mapNotNull null
            val bytes = EscPosKitchenTicketBuilder.buildTicket(order.copy(items = items), names, group.station)
            KioskKitchenTicketDto(
                station = group.station,
                host = group.printerIp,
                port = PRINTER_PORT,
                data = Base64.getEncoder().encodeToString(bytes),
            )
        }
    }

    /** null si Flow no pudo atenderlo; la empresa sin la migración sólo tiene la impresora de cocina. */
    private suspend fun request(
        database: Database,
        kioskContext: KioskRequestContext,
        order: KioskOrderRecord,
        sale: KitchenSale,
    ): List<KitchenPrintGroup>? =
        try {
            tickets
                .issue(database, kioskContext.companyDb, PostSaleAction.KITCHEN, order.id)
                ?.let { gateway.sendToKitchen(it, sale) }
        } catch (e: PostSaleException) {
            logger.warn("[COMANDA] El pedido {} no llegó a Flow: {}", order.codigoPedido, e.message)
            null
        } catch (e: SQLException) {
            logger.warn("[COMANDA] Sin boleto para el pedido {}: {}", order.codigoPedido, e.javaClass.simpleName)
            null
        }

    private fun retryLater(
        database: Database,
        kioskContext: KioskRequestContext,
        order: KioskOrderRecord,
        sale: KitchenSale,
    ) {
        scope.launch {
            repeat(KITCHEN_RETRIES) {
                delay(retryDelayMs)
                if (request(database, kioskContext, order, sale) != null) return@launch
            }
        }
    }

    private fun wholeOrder(
        order: KioskOrderRecord,
        prereqs: KioskSalePrerequisites,
    ): List<KitchenPrintGroup> {
        val ip = prereqs.kitchenPrinterIp?.trim().orEmpty()
        if (prereqs.dispatchDestination != KITCHEN_PRINTER || ip.isEmpty()) return emptyList()
        return listOf(KitchenPrintGroup(station = "", printerIp = ip, lines = order.items.map { it.linea }))
    }

    private companion object {
        /** `parametros_generales.kiosco_destino_pedido`. */
        const val KITCHEN_PRINTER = "IMPRESORA_COCINA"
        const val PRINTER_PORT = 9100
        const val KITCHEN_TIMEOUT_MS = 6_000L
        const val KITCHEN_RETRY_MS = 20_000L
        const val KITCHEN_RETRIES = 3
    }
}
