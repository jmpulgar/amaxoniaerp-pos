package com.amaxoniaerp.features.kiosk.domain.fiscal

import com.amaxoniaerp.features.kiosk.domain.KioskChargeDto
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/**
 * Lo que el kiosco le manda a la máquina fiscal ([job] es el `TrabajoFiscal` de Flow sin tocar).
 * null = no hay nada que imprimir: ya tiene [fiscalNumber] o la caja no usa máquina ([message]).
 */
@Serializable
data class KioskFiscalJobResponse(
    val orderNumber: String,
    val job: JsonObject? = null,
    val fiscalNumber: String? = null,
    val message: String? = null,
)

/**
 * [answer] es la `RespuestaAgente` de Flow: lo que contestó la máquina, sin interpretar.
 * [fiscalNumber] sólo viaja si el personal lo leyó en el papel porque la respuesta se perdió.
 */
@Serializable
data class KioskFiscalConfirmRequest(
    val answer: JsonObject,
    val fiscalNumber: String? = null,
)

/** Sin [fiscalNumber] la factura sigue pendiente; [canRetry] = seguro que no se imprimió. */
@Serializable
data class KioskFiscalConfirmResponse(
    val orderNumber: String,
    val fiscalNumber: String? = null,
    val canRetry: Boolean = false,
    val message: String? = null,
)

/** Venta de esta caja cuya factura todavía no tiene número fiscal. */
@Serializable
data class KioskFiscalPendingDto(
    val orderId: String,
    val orderNumber: String,
    val total: String,
    val charge: KioskChargeDto? = null,
    /** Instante UTC ISO-8601. */
    val createdAt: String,
)
