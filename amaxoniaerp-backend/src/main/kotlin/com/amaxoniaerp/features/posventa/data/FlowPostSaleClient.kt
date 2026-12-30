package com.amaxoniaerp.features.posventa.data

import com.amaxoniaerp.features.posventa.domain.KitchenPrintGroup
import com.amaxoniaerp.features.posventa.domain.KitchenSale
import com.amaxoniaerp.features.posventa.domain.PostSaleAction
import com.amaxoniaerp.features.posventa.domain.PostSaleException
import com.amaxoniaerp.features.posventa.domain.PostSaleGateway
import com.amaxoniaerp.features.posventa.domain.PostSaleTicket
import io.ktor.client.HttpClient
import io.ktor.client.request.forms.submitForm
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.ParametersBuilder
import io.ktor.http.parameters
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException
import java.nio.channels.UnresolvedAddressException

/**
 * Adaptador HTTP de [PostSaleGateway] sobre `app/api/posventa.php` de Flow.
 * El boleto viaja en el cuerpo (nunca en la URL) y no se escribe en los logs.
 */
class FlowPostSaleClient(
    private val httpClient: HttpClient,
    flowBaseUrl: String,
) : PostSaleGateway {
    private val json = Json { ignoreUnknownKeys = true }
    private val endpoint = flowBaseUrl.trimEnd('/') + PATH

    override suspend fun sendToKitchen(
        ticket: PostSaleTicket,
        sale: KitchenSale,
    ): List<KitchenPrintGroup> =
        send(PostSaleAction.KITCHEN, ticket) {
            append("sucursal", sale.idSucursal.toString())
            append("vendedor", sale.codVendedor.toString())
            append("almacen", sale.idAlmacen.toString())
            append("secuencia", sale.idCajaSecuencia)
        }.groups.map { KitchenPrintGroup(station = it.station, printerIp = it.ip, lines = it.lines) }

    override suspend fun mailInvoice(ticket: PostSaleTicket) {
        send(PostSaleAction.MAIL, ticket) {}
    }

    private suspend fun send(
        action: PostSaleAction,
        ticket: PostSaleTicket,
        extra: ParametersBuilder.() -> Unit,
    ): FlowReply {
        val form =
            parameters {
                append("accion", action.code)
                append("bd", ticket.companyDb)
                append("id", ticket.documentId)
                append("boleto", ticket.secret)
                extra()
            }
        val (status, body) = post(form)
        val reply =
            try {
                json.decodeFromString<FlowReply>(
                    if (status ==
                        HttpStatusCode.OK
                    ) {
                        body
                    } else {
                        """{"message":"Flow contestó ${status.value}"}"""
                    },
                )
            } catch (e: SerializationException) {
                throw PostSaleException("Flow devolvió una respuesta que no se entiende", e)
            }
        if (!reply.success) throw PostSaleException(reply.message ?: "Flow rechazó la solicitud")
        return reply
    }

    private suspend fun post(form: Parameters): Pair<HttpStatusCode, String> =
        try {
            httpClient.submitForm(url = endpoint, formParameters = form).let { it.status to it.bodyAsText() }
        } catch (e: IOException) {
            throw PostSaleException("Flow no contestó (${e.javaClass.simpleName})", e)
        } catch (e: UnresolvedAddressException) {
            throw PostSaleException("No se encontró el servidor de Flow", e)
        }

    @Serializable
    private data class FlowReply(
        val success: Boolean = false,
        val message: String? = null,
        @SerialName("impresiones") val groups: List<FlowGroup> = emptyList(),
    )

    @Serializable
    private data class FlowGroup(
        @SerialName("estacion") val station: String = "",
        val ip: String,
        @SerialName("lineas") val lines: List<Int>,
    )

    private companion object {
        const val PATH = "/app/api/posventa.php"
    }
}
