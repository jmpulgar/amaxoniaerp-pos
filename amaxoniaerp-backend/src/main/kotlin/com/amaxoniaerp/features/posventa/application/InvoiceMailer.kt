package com.amaxoniaerp.features.posventa.application

import com.amaxoniaerp.features.posventa.domain.PostSaleAction
import com.amaxoniaerp.features.posventa.domain.PostSaleException
import com.amaxoniaerp.features.posventa.domain.PostSaleGateway
import com.amaxoniaerp.features.sales.domain.ProcessSaleRequest
import com.amaxoniaerp.features.sales.domain.ProcessSaleResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.exposed.sql.Database
import org.slf4j.LoggerFactory
import java.sql.SQLException

/**
 * Pide a Flow que mande la factura por correo, con copia a los de Parámetros generales › Correo.
 *
 * Va en segundo plano y nunca afecta la venta. Flow la envía una sola vez por factura, así que
 * pedirlo de más no repite el correo.
 */
class InvoiceMailer(
    private val tickets: PostSaleTickets,
    private val gateway: PostSaleGateway,
    private val scope: CoroutineScope,
    private val retryDelaysMs: List<Long> = listOf(RETRY_SOON_MS, RETRY_LATER_MS),
) {
    private val logger = LoggerFactory.getLogger(InvoiceMailer::class.java)

    /**
     * Factura recién hecha en el POS móvil. No se envía todavía si le falta la numeración fiscal:
     * con la factura electrónica rechazada sale al reenviarla y con la HKA20 al confirmar la impresión.
     */
    fun afterSale(
        database: Database,
        companyDb: String,
        countryCode: String,
        request: ProcessSaleRequest,
        sale: ProcessSaleResponse,
    ) {
        val invoiced = sale.success && sale.codEstatus == INVOICED && !request.esCobroCreditoPrevio
        val waitsForPrinter = countryCode.equals("VE", ignoreCase = true) && request.useHka20 == true
        if (invoiced && sale.feError == null && !waitsForPrinter) send(database, companyDb, sale.idFactura)
    }

    fun send(
        database: Database,
        companyDb: String,
        invoiceId: String,
    ) {
        scope.launch {
            for (wait in retryDelaysMs + null) {
                val error = attempt(database, companyDb, invoiceId) ?: return@launch
                if (wait == null) {
                    logger.warn("[CORREO] La factura {} de {} no se envió por correo: {}", invoiceId, companyDb, error)
                } else {
                    delay(wait)
                }
            }
        }
    }

    /** null si Flow la recibió o si la empresa no tiene este envío. */
    private suspend fun attempt(
        database: Database,
        companyDb: String,
        invoiceId: String,
    ): String? =
        try {
            tickets.issue(database, companyDb, PostSaleAction.MAIL, invoiceId)?.let { gateway.mailInvoice(it) }
            null
        } catch (e: PostSaleException) {
            e.message.orEmpty()
        } catch (e: SQLException) {
            e.javaClass.simpleName
        }

    private companion object {
        /** `factura.cod_estatus` de una venta facturada. */
        const val INVOICED = 2
        const val RETRY_SOON_MS = 30_000L
        const val RETRY_LATER_MS = 300_000L
    }
}
