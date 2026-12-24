package com.amaxonia.kiosk.domain.fiscal

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

private const val DEFAULT_TIMEOUT_SECONDS = 5

/**
 * What Flow wants sent to the fiscal printer (`TrabajoFiscal`, app/api/module/fiscal). Flow owns the
 * printer languages: the kiosk only carries [commands] and [queries] and never looks inside them.
 */
@Serializable
data class FiscalJob(
    @SerialName("protocolo") val protocol: String,
    @SerialName("conexion") val connection: FiscalConnection,
    /** In order; stops at the first one the printer rejects. */
    @SerialName("comandos") val commands: List<String> = emptyList(),
    /** Sent when a command is rejected (e.g. void the open document). */
    @SerialName("al_fallar") val onRejected: List<String> = emptyList(),
    /** Read before and after printing: Flow compares the counters to know whether it was printed. */
    @SerialName("consultas") val queries: List<String> = emptyList(),
    @SerialName("segundos_por_comando") val timeoutSeconds: Int = DEFAULT_TIMEOUT_SECONDS,
)

@Serializable
data class FiscalConnection(
    val host: String = "",
    @SerialName("puerto_tcp") val port: Int = 80,
    @SerialName("ruta") val path: String = "/",
)

/** What the printer answered, for Flow to interpret (`RespuestaAgente`). */
@Serializable
data class FiscalAnswer(
    val success: Boolean,
    val message: String,
    @SerialName("ejecutados") val executed: Int = 0,
    val total: Int = 0,
    @SerialName("respuestas") val replies: List<String> = emptyList(),
    @SerialName("consultas_antes") val before: Map<String, String> = emptyMap(),
    /** Empty until the printer could be read again after printing. */
    @SerialName("consultas_despues") val after: Map<String, String> = emptyMap(),
    @SerialName("fallo") val rejection: FiscalRejection? = null,
)

@Serializable
data class FiscalRejection(
    @SerialName("indice") val index: Int,
    @SerialName("respuesta") val reply: String,
)
