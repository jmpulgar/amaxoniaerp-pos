package com.amaxoniaerp.features.electronicinvoice.pac.thefactory

import com.amaxoniaerp.features.clients.domain.HkaRucCredentials
import com.amaxoniaerp.features.clients.domain.PanamaRucDirectory
import com.amaxoniaerp.features.clients.domain.RucDvResult
import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.content.TextContent
import io.ktor.http.isSuccess
import org.slf4j.LoggerFactory
import org.w3c.dom.Document
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

private const val RUC_LOOKUP_TIMEOUT_MS = 8_000L
private const val SOAP_ACTION = "\"http://tempuri.org/IService/ConsultarRucDV\""
private const val HKA_OK_CODE = "200"
private const val LOG_BODY_PREVIEW = 300

/**
 * Adapter de [PanamaRucDirectory] sobre el servicio SOAP `ConsultarRucDV` de
 * The Factory HKA Panamá (`.../ws/obj/v1.0/Service.svc`), el mismo que usa el
 * ERP administrativo. A diferencia de aquel, usa el endpoint y los tokens de
 * cada empresa (`parametros_generales.direccion_envio/token_empresa/token_password`).
 */
class TheFactoryHkaRucSoapClient(
    private val httpClient: HttpClient,
) : PanamaRucDirectory {
    private val logger = LoggerFactory.getLogger(TheFactoryHkaRucSoapClient::class.java)

    override suspend fun consultarRucDv(
        credentials: HkaRucCredentials,
        taxpayerTypeId: Int,
        ruc: String,
    ): Result<RucDvResult> =
        runCatching {
            val url = credentials.serviceUrl.trim().substringBefore('?')
            val response =
                httpClient.post(url) {
                    timeout {
                        requestTimeoutMillis = RUC_LOOKUP_TIMEOUT_MS
                    }
                    header("SOAPAction", SOAP_ACTION)
                    setBody(
                        TextContent(
                            buildEnvelope(credentials, taxpayerTypeId, ruc),
                            ContentType.Text.Xml.withParameter("charset", "utf-8"),
                        ),
                    )
                }
            val body = response.bodyAsText()
            if (!response.status.isSuccess()) {
                error("ConsultarRucDV HTTP ${response.status.value}: ${body.take(LOG_BODY_PREVIEW)}")
            }
            parseResponse(body)
        }.onFailure { e ->
            logger.warn("[RUC] ConsultarRucDV falló para tipoRuc={}: {}", taxpayerTypeId, e.message)
        }

    private fun buildEnvelope(
        credentials: HkaRucCredentials,
        taxpayerTypeId: Int,
        ruc: String,
    ): String =
        """
        <soapenv:Envelope xmlns:soapenv="http://schemas.xmlsoap.org/soap/envelope/" xmlns:tem="http://tempuri.org/" xmlns:ser="http://schemas.datacontract.org/2004/07/Services.ApiRest">
            <soapenv:Header/>
            <soapenv:Body>
                <tem:ConsultarRucDV>
                    <tem:consultarRucDVRequest>
                        <ser:tokenEmpresa>${credentials.tokenEmpresa.xmlEscape()}</ser:tokenEmpresa>
                        <ser:tokenPassword>${credentials.tokenPassword.xmlEscape()}</ser:tokenPassword>
                        <ser:tipoRuc>$taxpayerTypeId</ser:tipoRuc>
                        <ser:ruc>${ruc.trim().xmlEscape()}</ser:ruc>
                    </tem:consultarRucDVRequest>
                </tem:ConsultarRucDV>
            </soapenv:Body>
        </soapenv:Envelope>
        """.trimIndent()

    internal fun parseResponse(xml: String): RucDvResult {
        val document = parseXml(xml)
        val codigo = document.firstText("codigo")
        val resultado = document.firstText("resultado")
        val dv = document.firstText("dv")
        val razonSocial = document.firstText("razonSocial")
        return if (codigo == HKA_OK_CODE && !dv.isNullOrBlank() && !razonSocial.isNullOrBlank()) {
            RucDvResult.Found(dv = dv, razonSocial = razonSocial)
        } else {
            RucDvResult.NotFound(
                document.firstText("mensaje")?.takeIf { it.isNotBlank() }
                    ?: resultado?.takeIf { it.isNotBlank() }
                    ?: "RUC no encontrado en la DGI",
            )
        }
    }

    private fun parseXml(xml: String): Document {
        val factory =
            DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                isExpandEntityReferences = false
            }
        return factory.newDocumentBuilder().parse(InputSource(StringReader(xml.trim())))
    }

    private fun Document.firstText(localName: String): String? {
        val nodes = getElementsByTagNameNS("*", localName)
        return if (nodes.length > 0) nodes.item(0).textContent?.trim() else null
    }

    private fun String.xmlEscape(): String =
        replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
}
