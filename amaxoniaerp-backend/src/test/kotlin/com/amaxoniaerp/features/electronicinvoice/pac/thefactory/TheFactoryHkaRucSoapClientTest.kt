package com.amaxoniaerp.features.electronicinvoice.pac.thefactory

import com.amaxoniaerp.features.clients.domain.HkaRucCredentials
import com.amaxoniaerp.features.clients.domain.RucDvResult
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class TheFactoryHkaRucSoapClientTest {
    private val credentials =
        HkaRucCredentials(
            serviceUrl = "https://demoemision.thefactoryhka.com.pa/ws/obj/v1.0/Service.svc?wsdl",
            tokenEmpresa = "empresa&co",
            tokenPassword = "clave<1>",
        )

    private var captured: HttpRequestData? = null

    private fun client(
        status: HttpStatusCode = HttpStatusCode.OK,
        body: String,
    ): TheFactoryHkaRucSoapClient =
        TheFactoryHkaRucSoapClient(
            HttpClient(
                MockEngine { request ->
                    captured = request
                    respond(body, status, headersOf(HttpHeaders.ContentType, "text/xml; charset=utf-8"))
                },
            ) {
                install(HttpTimeout)
            },
        )

    private fun soapResponse(
        codigo: String,
        resultado: String,
        dv: String? = null,
        razonSocial: String? = null,
        mensaje: String? = null,
    ): String =
        """
        <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/">
          <s:Body>
            <ConsultarRucDVResponse xmlns="http://tempuri.org/">
              <ConsultarRucDVResult xmlns:a="http://schemas.datacontract.org/2004/07/Services.Response">
                <a:codigo>$codigo</a:codigo>
                ${mensaje?.let { "<a:mensaje>$it</a:mensaje>" }.orEmpty()}
                <a:resultado>$resultado</a:resultado>
                <a:infoRuc>
                  ${dv?.let { "<a:dv>$it</a:dv>" }.orEmpty()}
                  ${razonSocial?.let { "<a:razonSocial>$it</a:razonSocial>" }.orEmpty()}
                </a:infoRuc>
              </ConsultarRucDVResult>
            </ConsultarRucDVResponse>
          </s:Body>
        </s:Envelope>
        """.trimIndent()

    @Test
    fun `RUC encontrado devuelve DV y razon social`() =
        runBlocking {
            val result =
                client(body = soapResponse("200", "procesado", dv = "45", razonSocial = "EMPRESA DEMO, S.A."))
                    .consultarRucDv(credentials, 2, " 155612345-2-2019 ")
                    .getOrThrow()

            val found = assertIs<RucDvResult.Found>(result)
            assertEquals("45", found.dv)
            assertEquals("EMPRESA DEMO, S.A.", found.razonSocial)
        }

    @Test
    fun `envia el sobre SOAP al endpoint de la empresa con tokens escapados`() =
        runBlocking {
            client(body = soapResponse("200", "procesado", dv = "45", razonSocial = "X"))
                .consultarRucDv(credentials, 1, "8-123-456")

            val request = requireNotNull(captured)
            assertEquals("https://demoemision.thefactoryhka.com.pa/ws/obj/v1.0/Service.svc", request.url.toString())
            assertEquals("\"http://tempuri.org/IService/ConsultarRucDV\"", request.headers["SOAPAction"])
            val body = (request.body as TextContent).text
            assertTrue(body.contains("<ser:tokenEmpresa>empresa&amp;co</ser:tokenEmpresa>"))
            assertTrue(body.contains("<ser:tokenPassword>clave&lt;1&gt;</ser:tokenPassword>"))
            assertTrue(body.contains("<ser:tipoRuc>1</ser:tipoRuc>"))
            assertTrue(body.contains("<ser:ruc>8-123-456</ser:ruc>"))
        }

    @Test
    fun `RUC inexistente devuelve NotFound con el mensaje del PAC`() =
        runBlocking {
            val result =
                client(body = soapResponse("100", "error", mensaje = "El RUC no existe"))
                    .consultarRucDv(credentials, 2, "123")
                    .getOrThrow()

            assertEquals(RucDvResult.NotFound("El RUC no existe"), result)
        }

    @Test
    fun `HTTP de error o cuerpo ilegible es un fallo`() =
        runBlocking {
            val httpError =
                client(status = HttpStatusCode.InternalServerError, body = "boom")
                    .consultarRucDv(credentials, 2, "123")
            assertTrue(httpError.isFailure)

            val garbage = client(body = "<<no es xml").consultarRucDv(credentials, 2, "123")
            assertTrue(garbage.isFailure)
        }
}
