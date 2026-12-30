package com.amaxoniaerp.features.kiosk.route

import com.amaxoniaerp.features.kiosk.application.KioskFiscalService
import com.amaxoniaerp.features.kiosk.application.KioskService
import com.amaxoniaerp.features.kiosk.application.UnlockRateLimiter
import com.amaxoniaerp.features.kiosk.application.dispatch.KioskPostSale
import com.amaxoniaerp.features.kiosk.data.KioskOrderRepository
import com.amaxoniaerp.features.kiosk.data.fiscal.KioskFiscalRepository
import com.amaxoniaerp.features.kiosk.domain.KioskConfigResponse
import com.amaxoniaerp.features.kiosk.domain.KioskQuoteLineRequest
import com.amaxoniaerp.features.kiosk.domain.KioskQuoteRequest
import com.amaxoniaerp.features.kiosk.domain.KioskQuoteResponse
import com.amaxoniaerp.features.kiosk.domain.fiscal.FiscalConfirmation
import com.amaxoniaerp.features.kiosk.domain.fiscal.FiscalJob
import com.amaxoniaerp.features.kiosk.domain.fiscal.FiscalTicket
import com.amaxoniaerp.features.kiosk.domain.fiscal.FlowFiscalException
import com.amaxoniaerp.features.kiosk.domain.fiscal.FlowFiscalGateway
import com.amaxoniaerp.features.kiosk.domain.fiscal.KioskFiscalConfirmRequest
import com.amaxoniaerp.features.kiosk.domain.fiscal.KioskFiscalConfirmResponse
import com.amaxoniaerp.features.kiosk.domain.fiscal.KioskFiscalJobResponse
import com.amaxoniaerp.features.kiosk.domain.fiscal.KioskFiscalPendingDto
import com.amaxoniaerp.features.kiosk.route.KioskTestSupport.kioskClient
import com.amaxoniaerp.features.kiosk.route.KioskTestSupport.kioskHeaders
import com.amaxoniaerp.features.posventa.application.InvoiceMailer
import com.amaxoniaerp.features.posventa.data.PostSaleTicketRepository
import com.amaxoniaerp.features.posventa.data.PostSaleTicketTable
import com.amaxoniaerp.features.posventa.domain.KitchenPrintGroup
import com.amaxoniaerp.features.posventa.domain.KitchenSale
import com.amaxoniaerp.features.posventa.domain.PostSaleGateway
import com.amaxoniaerp.features.posventa.domain.PostSaleTicket
import com.zaxxer.hikari.HikariDataSource
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.transactions.transaction
import java.security.MessageDigest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Venezuela: factura en la máquina fiscal de la caja y registro del cliente que pide factura con sus datos. */
class KioskVenezuelaFiscalTest {
    private lateinit var dataSource: HikariDataSource
    private lateinit var database: Database
    private lateinit var service: KioskService
    private lateinit var fiscalService: KioskFiscalService
    private val json = KioskTestSupport.json
    private val token = KioskTestSupport.companyToken(countryCode = "VE", adminDb = "empresa_ve")
    private val flow = FakeFlow()
    private val mailed = mutableListOf<String>()
    private val background = Job()

    /** El correo y los reintentos van en segundo plano: se espera a que terminen. */
    private suspend fun awaitBackground() = background.children.toList().joinAll()

    @BeforeTest
    fun setUp() {
        dataSource = KioskTestSupport.newDataSource("kiosk_ve_fiscal")
        database = Database.connect(dataSource)
        KioskVenezuelaSeed.create(database)
        transaction(database) {
            exec("ALTER TABLE caja ADD COLUMN impresora_fiscal TEXT NULL")
            exec("ALTER TABLE kiosco_pedido ADD COLUMN fiscal_ticket CHAR(64) NULL")
            exec("ALTER TABLE kiosco_pedido ADD COLUMN fiscal_ticket_vence BIGINT NULL")
            // Sólo lo que lee la lista de pendientes; la tabla completa exige decenas de columnas.
            exec("DROP TABLE factura")
            exec("CREATE TABLE factura (id_factura VARCHAR(36) PRIMARY KEY, cod_estatus INT, cod_factura_fiscal VARCHAR(10) NOT NULL)")
        }
        val orders = KioskOrderRepository()
        service = KioskService(UnlockRateLimiter(), databaseResolver = { _, _ -> database }, kioskOrderRepository = orders)
        fiscalService =
            KioskFiscalService({ _, _ -> database }, orders, KioskFiscalRepository(), flow, { NOW }, newPostSale())
    }

    private fun newPostSale(): KioskPostSale {
        val gateway =
            object : PostSaleGateway {
                override suspend fun sendToKitchen(
                    ticket: PostSaleTicket,
                    sale: KitchenSale,
                ): List<KitchenPrintGroup> = emptyList()

                override suspend fun mailInvoice(ticket: PostSaleTicket) {
                    mailed += ticket.documentId.trim()
                }
            }
        val tickets = PostSaleTicketRepository()
        val scope = CoroutineScope(Dispatchers.IO + background)
        return KioskPostSale(tickets, gateway, InvoiceMailer(tickets, gateway, scope, emptyList()), KioskFiscalRepository(), scope)
    }

    @Test
    fun `la factura se manda por correo cuando la maquina le da numero`() =
        testApplication {
            transaction(database) { SchemaUtils.create(PostSaleTicketTable) }
            configurePrinter()
            val client = client()
            client.invoiced("order-1")

            flow.confirmation = FiscalConfirmation(fiscalNumber = null, canRetry = true, message = "Sin papel")
            client.confirm("order-1", buildJsonObject { put("success", false) })
            awaitBackground()
            assertTrue(mailed.isEmpty(), "todavía no tiene número")

            flow.confirmation = FiscalConfirmation(fiscalNumber = "00000321", canRetry = false, message = null)
            client.confirm("order-1", buildJsonObject { put("success", true) })
            awaitBackground()
            assertEquals(listOf("F-order-1"), mailed)
        }

    @AfterTest
    fun tearDown() {
        dataSource.close()
    }

    @Test
    fun `la configuracion avisa si la caja tiene maquina fiscal`() =
        testApplication {
            assertEquals(false, client().config().fiscalPrinter)
        }

    @Test
    fun `con maquina fiscal en la caja la configuracion lo dice`() =
        testApplication {
            configurePrinter()
            assertEquals(true, client().config().fiscalPrinter)
        }

    @Test
    fun `el trabajo de Flow llega al kiosco sin tocar y con un boleto que solo sirve una vez`() =
        testApplication {
            configurePrinter()
            val client = client()
            client.invoiced("order-1")

            val job = json.decodeFromString<KioskFiscalJobResponse>(client.fiscalJob("order-1").bodyAsText())

            assertEquals(flow.job, job.job)
            assertNull(job.fiscalNumber)
            val ticket = flow.tickets.single()
            assertEquals("empresa_ve" to "order-1", ticket.companyDb to ticket.orderId)
            assertEquals(sha256(ticket.secret) to NOW + 120, storedTicket("order-1"), "en la base queda el resumen, no el boleto")

            client.fiscalJob("order-1")
            assertNotEquals(flow.tickets[0].secret, flow.tickets[1].secret)
        }

    @Test
    fun `la respuesta de la maquina se entrega a Flow y el kiosco recibe el numero`() =
        testApplication {
            configurePrinter()
            val client = client()
            client.invoiced("order-1")
            val answer = buildJsonObject { put("success", true) }

            val confirmed = client.confirm("order-1", answer)

            assertEquals("00000321", confirmed.fiscalNumber)
            assertEquals(listOf(answer), flow.answers)
        }

    @Test
    fun `si la maquina no imprimio el kiosco sabe que puede reintentar`() =
        testApplication {
            configurePrinter()
            flow.confirmation = FiscalConfirmation(fiscalNumber = null, canRetry = true, message = "Sin papel")
            val client = client()
            client.invoiced("order-1")

            val confirmed = client.confirm("order-1", buildJsonObject { put("success", false) })

            assertEquals(KioskFiscalConfirmResponse(confirmed.orderNumber, null, canRetry = true, message = "Sin papel"), confirmed)
        }

    @Test
    fun `el numero que leyo el personal en el papel llega a Flow`() =
        testApplication {
            configurePrinter()
            val client = client()
            client.invoiced("order-1")
            client.confirm("order-1", buildJsonObject { put("success", false) }, readNumber = " 321 ")
            assertEquals(listOf<String?>("321"), flow.readNumbers)
        }

    @Test
    fun `si Flow no contesta es un error de comunicacion y no una respuesta`() =
        testApplication {
            configurePrinter()
            flow.down = true
            val client = client()
            client.invoiced("order-1")
            assertEquals(HttpStatusCode.BadGateway, client.fiscalJob("order-1").status)
        }

    @Test
    fun `no se imprime un pedido sin facturar ni de otra caja ni en una caja sin maquina`() =
        testApplication {
            val client = client()
            client.invoiced("order-1")
            assertEquals(HttpStatusCode.Conflict, client.fiscalJob("order-1").status, "la caja no tiene máquina")

            configurePrinter()
            client.quote("order-2")
            assertEquals(HttpStatusCode.Conflict, client.fiscalJob("order-2").status, "todavía no se ha pagado")

            transaction(database) { exec("UPDATE kiosco_pedido SET id_dispositivo = 'OTRA' WHERE id = 'order-1'") }
            assertEquals(HttpStatusCode.BadRequest, client.fiscalJob("order-1").status)
            assertEquals(HttpStatusCode.BadRequest, client.fiscalJob("no-existe").status)
            assertTrue(flow.tickets.isEmpty())
        }

    @Test
    fun `pendientes son las ventas vigentes de esta caja sin numero fiscal`() =
        testApplication {
            configurePrinter()
            val client = client()
            client.invoiced("sin-numero")
            client.invoiced("en-ceros", fiscalNumber = "00000000")
            client.invoiced("impresa", fiscalNumber = "00000320")
            client.invoiced("anulada", estatus = 3)
            client.invoiced("vieja")
            client.invoiced("otra-caja")
            client.quote("sin-pagar")
            transaction(database) {
                exec("UPDATE kiosco_pedido SET fecha = '2020-01-01' WHERE id = 'vieja'")
                exec("UPDATE kiosco_pedido SET id_dispositivo = 'OTRA' WHERE id = 'otra-caja'")
            }

            val pending = client.pending()

            assertEquals(setOf("sin-numero", "en-ceros"), pending.map { it.orderId }.toSet())
            assertEquals("11782.86", pending.first().charge?.amount)
        }

    @Test
    fun `sin maquina fiscal no hay pendientes`() =
        testApplication {
            val client = client()
            client.invoiced("order-1")
            assertEquals(emptyList(), client.pending())
        }

    @Test
    fun `un cliente nuevo queda registrado y el pedido es suyo`() =
        testApplication {
            val quote = client().quote("order-1", customerId = "V-12.345.678", name = "María Pérez")

            assertEquals(1, clientsWithRif("V12345678"))
            assertEquals(clientId("V12345678"), quote.customerId)
        }

    @Test
    fun `el mismo cliente no se registra dos veces aunque este guardado sin la letra`() =
        testApplication {
            val client = client()
            val first = client.quote("order-1", customerId = "V12345678", name = "María Pérez")
            transaction(database) { exec("UPDATE clientes SET rif = '12345678' WHERE rif = 'V12345678'") }

            val second = client.quote("order-2", customerId = "V12345678", name = "Otro nombre")

            assertEquals(first.customerId, second.customerId)
            assertEquals(1, transaction(database) { count("SELECT COUNT(*) FROM clientes") })
        }

    @Test
    fun `datos invalidos no crean clientes y explican que falta`() =
        testApplication {
            val client = client()
            val badDocument = client.postQuote("order-1", customerId = "V12", name = "María")
            assertEquals(HttpStatusCode.BadRequest, badDocument.status)
            assertTrue(badDocument.bodyAsText().contains("RIF"))

            val companyWithoutAddress = client.postQuote("order-2", customerId = "J123456789", name = "Empresa C.A.")
            assertEquals(HttpStatusCode.BadRequest, companyWithoutAddress.status)
            assertTrue(companyWithoutAddress.bodyAsText().contains("dirección"))

            val company = client.postQuote("order-3", customerId = "J123456789", name = "Empresa C.A.", address = "Av. Principal, Caracas")
            assertEquals(HttpStatusCode.OK, company.status, company.bodyAsText())
            assertEquals(1, transaction(database) { count("SELECT COUNT(*) FROM clientes") })
        }

    @Test
    fun `consumidor final no registra a nadie`() =
        testApplication {
            client().quote("order-1", customerId = "CF", name = "Consumidor Final")
            assertEquals(0, transaction(database) { count("SELECT COUNT(*) FROM clientes") })
        }

    private fun ApplicationTestBuilder.client(): HttpClient = kioskClient(service, fiscalService)

    private suspend fun HttpClient.config(): KioskConfigResponse =
        json.decodeFromString(get("/api/v1/kiosk/config") { kioskHeaders(token) }.bodyAsText())

    private suspend fun HttpClient.postQuote(
        orderId: String,
        customerId: String? = null,
        name: String? = null,
        address: String? = null,
    ): HttpResponse =
        post("/api/v1/kiosk/orders/quote") {
            kioskHeaders(token)
            header("Idempotency-Key", orderId)
            contentType(ContentType.Application.Json)
            setBody(
                KioskQuoteRequest(
                    diningMode = "COMER_AQUI",
                    customerId = customerId,
                    customerName = name,
                    customerAddress = address,
                    lines = listOf(KioskQuoteLineRequest(itemId = 1, qty = 1)),
                ),
            )
        }

    private suspend fun HttpClient.quote(
        orderId: String,
        customerId: String? = null,
        name: String? = null,
    ): KioskQuoteResponse =
        postQuote(orderId, customerId, name).let {
            assertEquals(HttpStatusCode.OK, it.status, it.bodyAsText())
            json.decodeFromString(it.bodyAsText())
        }

    private suspend fun HttpClient.invoiced(
        orderId: String,
        fiscalNumber: String = "",
        estatus: Int = 2,
    ) {
        quote(orderId)
        transaction(database) {
            exec("INSERT INTO factura VALUES ('F-$orderId', $estatus, '$fiscalNumber')")
            exec("UPDATE kiosco_pedido SET estado = 'FACTURADO', id_factura = 'F-$orderId' WHERE id = '$orderId'")
        }
    }

    private suspend fun HttpClient.fiscalJob(orderId: String): HttpResponse =
        post("/api/v1/kiosk/orders/$orderId/fiscal/job") { kioskHeaders(token) }

    private suspend fun HttpClient.confirm(
        orderId: String,
        answer: JsonObject,
        readNumber: String? = null,
    ): KioskFiscalConfirmResponse =
        json.decodeFromString(
            post("/api/v1/kiosk/orders/$orderId/fiscal/confirm") {
                kioskHeaders(token)
                contentType(ContentType.Application.Json)
                setBody(KioskFiscalConfirmRequest(answer, readNumber))
            }.bodyAsText(),
        )

    private suspend fun HttpClient.pending(): List<KioskFiscalPendingDto> =
        json.decodeFromString(get("/api/v1/kiosk/fiscal/pending") { kioskHeaders(token) }.bodyAsText())

    private fun configurePrinter() {
        transaction(database) { exec("UPDATE caja SET impresora_fiscal = '{\"driver\":\"pnp_ve\"}'") }
    }

    private fun storedTicket(orderId: String): Pair<String, Long>? =
        transaction(database) {
            exec("SELECT fiscal_ticket, fiscal_ticket_vence FROM kiosco_pedido WHERE id = '$orderId'") {
                it.next()
                it.getString(1) to it.getLong(2)
            }
        }

    private fun clientsWithRif(rif: String): Int = transaction(database) { count("SELECT COUNT(*) FROM clientes WHERE rif = '$rif'") }

    private fun clientId(rif: String): String? =
        transaction(database) {
            exec("SELECT id_cliente FROM clientes WHERE rif = '$rif'") {
                it.next()
                it.getString(1)
            }
        }

    private fun org.jetbrains.exposed.sql.Transaction.count(sql: String): Int =
        exec(sql) {
            it.next()
            it.getInt(1)
        } ?: 0

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

    /** Flow simulado: guarda lo que recibe y contesta lo que diga el test. */
    private class FakeFlow : FlowFiscalGateway {
        val tickets = mutableListOf<FiscalTicket>()
        val answers = mutableListOf<JsonObject>()
        val readNumbers = mutableListOf<String?>()
        val job = buildJsonObject { put("protocolo", "pnp-http") }
        var confirmation = FiscalConfirmation(fiscalNumber = "00000321", canRetry = false, message = null)
        var down = false

        override suspend fun requestJob(ticket: FiscalTicket): FiscalJob {
            if (down) throw FlowFiscalException("sin conexión")
            tickets += ticket
            return FiscalJob(job, fiscalNumber = null, message = null)
        }

        override suspend fun confirm(
            ticket: FiscalTicket,
            answer: JsonObject,
            readNumber: String?,
        ): FiscalConfirmation {
            tickets += ticket
            answers += answer
            readNumbers += readNumber
            return confirmation
        }
    }

    private companion object {
        const val NOW = 1_800_000_000L
    }
}
