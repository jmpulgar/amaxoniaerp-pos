package com.amaxoniaerp.features.posventa.data

import com.amaxoniaerp.features.posventa.domain.KitchenPrintGroup
import com.amaxoniaerp.features.posventa.domain.KitchenSale
import com.amaxoniaerp.features.posventa.domain.PostSaleException
import com.amaxoniaerp.features.posventa.domain.PostSaleTicket
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.parseQueryString
import kotlinx.coroutines.runBlocking
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class FlowPostSaleClientTest {
    private val ticket = PostSaleTicket(companyDb = "empresa", documentId = "doc-1", secret = "s3cr3t")
    private val sale = KitchenSale(idSucursal = 1, codVendedor = 12, idAlmacen = 3, idCajaSecuencia = "SEC-1")
    private var url = ""
    private var form = Parameters.Empty

    @Test
    fun `manda el pedido con el boleto en el cuerpo y entiende que imprimir`() =
        runBlocking {
            val body = """{"success":true,"pantalla":true,"impresiones":[{"estacion":"BAR","ip":"10.0.0.9","lineas":[2,3]}]}"""

            assertEquals(listOf(KitchenPrintGroup("BAR", "10.0.0.9", listOf(2, 3))), client(body).sendToKitchen(ticket, sale))

            assertEquals("https://flow.example/app/api/posventa.php", url)
            assertEquals(
                listOf("comanda", "empresa", "doc-1", "s3cr3t", "1", "12", "3", "SEC-1"),
                listOf("accion", "bd", "id", "boleto", "sucursal", "vendedor", "almacen", "secuencia").map { form[it] },
            )
        }

    @Test
    fun `pide el correo de la factura`() =
        runBlocking {
            client("""{"success":true}""").mailInvoice(ticket)
            assertEquals(listOf("correo", "doc-1"), listOf("accion", "id").map { form[it] })
        }

    @Test
    fun `un rechazo una respuesta ilegible y la red caida son fallas`() {
        runBlocking {
            assertFailsWith<PostSaleException> { client("{}", HttpStatusCode.Forbidden).mailInvoice(ticket) }
            assertFailsWith<PostSaleException> { client("""{"success":false}""").mailInvoice(ticket) }
            assertFailsWith<PostSaleException> { client("<html>").mailInvoice(ticket) }
            val offline = FlowPostSaleClient(HttpClient(MockEngine { throw IOException("sin red") }), "https://flow.example")
            assertFailsWith<PostSaleException> { offline.mailInvoice(ticket) }
        }
    }

    private fun client(
        body: String,
        status: HttpStatusCode = HttpStatusCode.OK,
    ): FlowPostSaleClient =
        FlowPostSaleClient(
            HttpClient(
                MockEngine { request ->
                    url = request.url.toString()
                    form = parseQueryString(request.body.toByteArray().decodeToString())
                    respond(body, status)
                },
            ),
            "https://flow.example/",
        )
}
