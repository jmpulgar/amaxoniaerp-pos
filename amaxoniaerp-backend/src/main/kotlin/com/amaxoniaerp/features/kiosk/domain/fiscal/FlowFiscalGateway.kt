package com.amaxoniaerp.features.kiosk.domain.fiscal

import kotlinx.serialization.json.JsonObject

/**
 * Módulo de impresoras fiscales de Flow (`app/api/module/fiscal`), único dueño de los protocolos:
 * decide qué se le manda a la máquina y qué significa lo que contesta. La API del kiosco sólo lleva
 * y trae; el kiosco es quien alcanza la impresora, que está en la red del local.
 */
interface FlowFiscalGateway {
    /** @throws FlowFiscalException si Flow no contesta o no acepta el boleto. */
    suspend fun requestJob(ticket: FiscalTicket): FiscalJob

    /**
     * Entrega lo que contestó la máquina; Flow guarda el número en la factura. [readNumber] es el que
     * el personal leyó en el papel cuando la respuesta no basta para saberlo.
     * @throws FlowFiscalException si Flow no contesta o no acepta el boleto.
     */
    suspend fun confirm(
        ticket: FiscalTicket,
        answer: JsonObject,
        readNumber: String? = null,
    ): FiscalConfirmation
}

/** Permiso de un solo uso para un pedido; ver `KioskFiscalTicketStore`. */
data class FiscalTicket(
    val companyDb: String,
    val orderId: String,
    val secret: String,
)

/** @property job lo que hay que mandarle a la máquina, tal cual lo arma Flow; null si no hay nada que imprimir. */
data class FiscalJob(
    val job: JsonObject?,
    val fiscalNumber: String?,
    val message: String?,
)

/** @property canRetry la máquina demostró que no imprimió: se puede mandar otra vez sin duplicar. */
data class FiscalConfirmation(
    val fiscalNumber: String?,
    val canRetry: Boolean,
    val message: String?,
)

/** No se pudo hablar con Flow: no dice nada sobre si la factura se imprimió. */
class FlowFiscalException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)
