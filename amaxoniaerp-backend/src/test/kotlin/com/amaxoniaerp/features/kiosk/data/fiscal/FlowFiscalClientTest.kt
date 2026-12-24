package com.amaxoniaerp.features.kiosk.data.fiscal

import com.amaxoniaerp.features.kiosk.domain.fiscal.FiscalConfirmation
import com.amaxoniaerp.features.kiosk.domain.fiscal.FiscalTicket
import com.amaxoniaerp.features.kiosk.domain.fiscal.FlowFiscalException
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.parseQueryString
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class FlowFiscalClientTest {
    private val ticket = FiscalTicket(companyDb = "empresa_ve", orderId = "order-1", secret = "s3cr3t")
    private var request: HttpRequestData? = null
    private var form: Parameters = Parameters.Empty

    @Test
    fun `pide el trabajo con el boleto en el cuerpo y nunca en la direccion`() =
        runBlocking {
            val job = client("""{"success":true,"trabajo":{"protocolo":"pnp-http"},"numero":""}""").requestJob(ticket)

            assertEquals(buildJsonObject { put("protocolo", "pnp-http") }, job.job)
            assertNull(job.fiscalNumber)
            assertEquals("https://flow.example/app/api/kiosco_fiscal.php", request?.url.toString())
            assertEquals(listOf("trabajo", "empresa_ve", "order-1", "s3cr3t"), listOf("accion", "bd", "pedido", "boleto").map { form[it] })
        }

    @Test
    fun `una factura que ya tiene numero no trae trabajo`() =
        runBlocking {
            val job = client("""{"success":true,"trabajo":null,"numero":"00000321"}""").requestJob(ticket)
            assertNull(job.job)
            assertEquals("00000321", job.fiscalNumber)
        }

    @Test
    fun `entrega la respuesta de la maquina y entiende si se puede reintentar`() =
        runBlocking {
            val answer = buildJsonObject { put("message", "año & ñandú") }
            val confirmation = client("""{"success":false,"message":"Sin papel","reintentar":true}""").confirm(ticket, answer)

            assertEquals(FiscalConfirmation(fiscalNumber = null, canRetry = true, message = "Sin papel"), confirmation)
            assertEquals("confirmar", form["accion"])
            assertEquals(answer.toString(), form["respuesta"])
            assertNull(form["numero"])
        }

    @Test
    fun `el numero leido en el papel viaja aparte`() =
        runBlocking {
            client("""{"success":true,"numero":"00000321"}""").confirm(ticket, buildJsonObject {}, readNumber = "321")
            assertEquals("321", form["numero"])
        }

    @Test
    fun `un rechazo una respuesta ilegible y la red caida son fallas de comunicacion`() {
        runBlocking {
            assertFailsWith<FlowFiscalException> { client("{}", HttpStatusCode.Forbidden).requestJob(ticket) }
            assertFailsWith<FlowFiscalException> { client("Could not connect to server.").requestJob(ticket) }
            val offline = FlowFiscalClient(HttpClient(MockEngine { throw IOException("sin red") }), "https://flow.example")
            assertFailsWith<FlowFiscalException> { offline.requestJob(ticket) }
        }
    }

    private fun client(
        body: String,
        status: HttpStatusCode = HttpStatusCode.OK,
    ): FlowFiscalClient =
        FlowFiscalClient(
            HttpClient(
                MockEngine {
                    request = it
                    form = parseQueryString(it.body.toByteArray().decodeToString())
                    respond(body, status)
                },
            ),
            "https://flow.example/",
        )
}
