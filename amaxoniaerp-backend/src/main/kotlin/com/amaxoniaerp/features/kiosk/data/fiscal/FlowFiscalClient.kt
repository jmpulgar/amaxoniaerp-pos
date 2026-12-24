package com.amaxoniaerp.features.kiosk.data.fiscal

import com.amaxoniaerp.features.kiosk.domain.fiscal.FiscalConfirmation
import com.amaxoniaerp.features.kiosk.domain.fiscal.FiscalJob
import com.amaxoniaerp.features.kiosk.domain.fiscal.FiscalTicket
import com.amaxoniaerp.features.kiosk.domain.fiscal.FlowFiscalException
import com.amaxoniaerp.features.kiosk.domain.fiscal.FlowFiscalGateway
import io.ktor.client.HttpClient
import io.ktor.client.request.forms.submitForm
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.parameters
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.slf4j.LoggerFactory
import java.io.IOException
import java.nio.channels.UnresolvedAddressException

/**
 * Adaptador HTTP de [FlowFiscalGateway] sobre `app/api/kiosco_fiscal.php` de Flow.
 * El boleto viaja en el cuerpo (nunca en la URL) y no se escribe en los logs.
 */
class FlowFiscalClient(
    private val httpClient: HttpClient,
    flowBaseUrl: String,
) : FlowFiscalGateway {
    private val logger = LoggerFactory.getLogger(FlowFiscalClient::class.java)
    private val json = Json { ignoreUnknownKeys = true }
    private val endpoint = flowBaseUrl.trimEnd('/') + PATH

    override suspend fun requestJob(ticket: FiscalTicket): FiscalJob =
        send(ticket, "trabajo", answer = null).let {
            FiscalJob(job = it.job, fiscalNumber = it.number?.ifBlank { null }, message = it.message)
        }

    override suspend fun confirm(
        ticket: FiscalTicket,
        answer: JsonObject,
        readNumber: String?,
    ): FiscalConfirmation =
        send(ticket, "confirmar", answer, readNumber).let {
            FiscalConfirmation(fiscalNumber = it.number?.ifBlank { null }, canRetry = it.canRetry, message = it.message)
        }

    private suspend fun send(
        ticket: FiscalTicket,
        action: String,
        answer: JsonObject?,
        readNumber: String? = null,
    ): FlowReply {
        val form =
            parameters {
                append("accion", action)
                append("bd", ticket.companyDb)
                append("pedido", ticket.orderId)
                append("boleto", ticket.secret)
                answer?.let { append("respuesta", it.toString()) }
                readNumber?.let { append("numero", it) }
            }
        val (status, body) = post(form) { cause -> failure("no contestó (${cause.javaClass.simpleName})", action, ticket, cause) }
        if (status != HttpStatusCode.OK) throw failure("contestó ${status.value}", action, ticket)
        return try {
            json.decodeFromString<FlowReply>(body)
        } catch (e: SerializationException) {
            throw failure("devolvió una respuesta que no se entiende", action, ticket, e)
        }
    }

    private suspend fun post(
        form: Parameters,
        onUnreachable: (Exception) -> FlowFiscalException,
    ): Pair<HttpStatusCode, String> =
        try {
            httpClient.submitForm(url = endpoint, formParameters = form).let { it.status to it.bodyAsText() }
        } catch (e: IOException) {
            throw onUnreachable(e)
        } catch (e: UnresolvedAddressException) {
            throw onUnreachable(e)
        }

    private fun failure(
        what: String,
        action: String,
        ticket: FiscalTicket,
        cause: Exception? = null,
    ): FlowFiscalException {
        logger.warn("[FISCAL] Flow {} a {} del pedido {}", what, action, ticket.orderId)
        return FlowFiscalException("No se pudo completar la factura fiscal: Flow $what", cause)
    }

    @Serializable
    private data class FlowReply(
        @SerialName("trabajo") val job: JsonObject? = null,
        @SerialName("numero") val number: String? = null,
        @SerialName("reintentar") val canRetry: Boolean = false,
        val message: String? = null,
    )

    private companion object {
        const val PATH = "/app/api/kiosco_fiscal.php"
    }
}
