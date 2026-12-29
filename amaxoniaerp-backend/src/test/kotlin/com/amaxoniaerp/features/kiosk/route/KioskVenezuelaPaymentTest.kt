package com.amaxoniaerp.features.kiosk.route

import com.amaxoniaerp.features.electronicinvoice.application.ElectronicInvoiceStrategy
import com.amaxoniaerp.features.electronicinvoice.application.ProcessorFactory
import com.amaxoniaerp.features.electronicinvoice.domain.ElectronicInvoiceResult
import com.amaxoniaerp.features.kiosk.application.KioskService
import com.amaxoniaerp.features.kiosk.application.PlaceKioskOrderService
import com.amaxoniaerp.features.kiosk.application.UnlockRateLimiter
import com.amaxoniaerp.features.kiosk.data.KioskOrderRepository
import com.amaxoniaerp.features.kiosk.data.KioskOrderTable
import com.amaxoniaerp.features.kiosk.domain.KioskCatalogResponse
import com.amaxoniaerp.features.kiosk.domain.KioskConfigResponse
import com.amaxoniaerp.features.kiosk.domain.KioskPayResponse
import com.amaxoniaerp.features.kiosk.domain.KioskPaymentRequest
import com.amaxoniaerp.features.kiosk.domain.KioskPaymentReviewResponse
import com.amaxoniaerp.features.kiosk.domain.KioskQuoteLineRequest
import com.amaxoniaerp.features.kiosk.domain.KioskQuoteRequest
import com.amaxoniaerp.features.kiosk.domain.KioskQuoteResponse
import com.amaxoniaerp.features.kiosk.route.KioskTestSupport.kioskClient
import com.amaxoniaerp.features.kiosk.route.KioskTestSupport.kioskHeaders
import com.amaxoniaerp.features.sales.application.ProcessSaleUseCase
import com.amaxoniaerp.features.sales.data.ProcessSaleTransactionalRepository
import com.amaxoniaerp.features.sales.domain.ProcessSaleRequest
import com.amaxoniaerp.features.sales.domain.ProcessSaleResponse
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
import io.ktor.server.testing.testApplication
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Venezuela con multimoneda: precios en euros, cobro y factura en bolívares con la tasa congelada al
 * cotizar, y tarjeta únicamente con el punto de pago de la caja.
 */
class KioskVenezuelaPaymentTest {
    private lateinit var dataSource: HikariDataSource
    private lateinit var database: Database
    private lateinit var service: KioskService
    private val json = KioskTestSupport.json
    private val token = KioskTestSupport.companyToken(countryCode = "VE", adminDb = "empresa_ve")
    private var sale: ProcessSaleRequest? = null
    private var sales = 0

    @BeforeTest
    fun setUp() {
        dataSource = KioskTestSupport.newDataSource("kiosk_ve")
        database = Database.connect(dataSource)
        KioskVenezuelaSeed.create(database)

        val saleRepository =
            object : ProcessSaleTransactionalRepository() {
                override fun process(
                    countryCode: String,
                    request: ProcessSaleRequest,
                ): ProcessSaleResponse {
                    sale = request
                    sales++
                    return ProcessSaleResponse(success = true, idFactura = "INV-1", codFactura = "F-1", codEstatus = 2)
                }
            }
        val invoices =
            object : ProcessorFactory {
                override fun forCountry(countryCode: String): ElectronicInvoiceStrategy =
                    object : ElectronicInvoiceStrategy {
                        override val countryCode: String = "VE"

                        override suspend fun processElectronicInvoice(
                            database: Database,
                            invoiceId: String,
                        ): ElectronicInvoiceResult = ElectronicInvoiceResult.Success(cufe = "", qr = "", fechaRecepcionDGI = "")
                    }
            }
        val orders = KioskOrderRepository()
        service =
            KioskService(
                unlockRateLimiter = UnlockRateLimiter(),
                databaseResolver = { _, _ -> database },
                kioskOrderRepository = orders,
                placeKioskOrderService =
                    PlaceKioskOrderService(
                        kioskOrderRepository = orders,
                        processSaleUseCase = ProcessSaleUseCase(saleRepository, invoices),
                    ),
            )
    }

    @AfterTest
    fun tearDown() {
        dataSource.close()
    }

    @Test
    fun `sin punto de pago en la caja no se ofrece tarjeta ni registro manual`() =
        testApplication {
            val config = kioskClient(service).config()

            assertEquals(emptyList(), config.paymentMethods)
            assertNull(config.cardTerminal)
            assertEquals(false, config.manualCardPayment)
            assertEquals(emptyList(), config.cardOptions)
        }

    @Test
    fun `con punto de pago la configuracion trae terminal y monedas`() =
        testApplication {
            configureTerminal()
            val config = kioskClient(service).config()

            assertEquals(listOf("CARD"), config.paymentMethods)
            assertEquals("sunmi_ve", config.cardTerminal?.driver)
            assertEquals("192.168.1.186", config.cardTerminal?.host)
            assertEquals(8100, config.cardTerminal?.port)
            assertEquals("€", config.currency.base)
            assertEquals("Bs.", config.currency.secondary)
            assertEquals("1015.76414489", config.currency.rate)
        }

    @Test
    fun `un punto de pago mal guardado se trata como caja sin punto`() =
        testApplication {
            configureTerminal("{no es json")
            assertEquals(emptyList(), kioskClient(service).config().paymentMethods)
        }

    @Test
    fun `una empresa de Venezuela no se abre con sesion de Panama`() =
        testApplication {
            val response =
                kioskClient(service).get("/api/v1/kiosk/config") {
                    kioskHeaders(KioskTestSupport.companyToken(countryCode = "PA", adminDb = "empresa_ve"))
                }
            assertEquals(HttpStatusCode.Conflict, response.status)
            assertTrue(response.bodyAsText().contains("eligiendo Venezuela"))
        }

    @Test
    fun `el catalogo oculta lo que Flow marca como no visible en el POS`() =
        testApplication {
            val response = kioskClient(service).get("/api/v1/kiosk/catalog") { kioskHeaders(token) }
            val catalog = json.decodeFromString<KioskCatalogResponse>(response.bodyAsText())
            assertEquals(listOf("CLASSIC"), catalog.items.map { it.name })
        }

    @Test
    fun `la cotizacion congela tasa y monto y la factura usa los mismos aunque la tasa cambie`() =
        testApplication {
            configureTerminal()
            val client = kioskClient(service)
            val quote = client.quote("order-1")

            // 10.00 + 16% = 11.60 € × 1015.76414489
            assertEquals("11.60", quote.total)
            assertEquals("11782.86", quote.charge?.amount)
            assertEquals("Bs.", quote.charge?.currency)

            KioskVenezuelaSeed.insertRate(database, "2000.00000000")
            assertEquals(quote.charge, client.quote("order-1").charge, "reintentar la misma cotización no la recalcula")

            val paid = client.pay("order-1", quote.total)
            assertEquals(HttpStatusCode.OK, paid.status)
            val response = json.decodeFromString<KioskPayResponse>(paid.bodyAsText())
            assertEquals("11782.86", response.receipt.charge?.amount)

            val currency = assertNotNull(sale?.moneda)
            assertEquals("SI", currency.multiMoneda)
            assertEquals(1015.76414489, currency.tasa)
            assertEquals(1, currency.idTasa)
            assertEquals(66, sale?.pagos?.single()?.idFormaPago, "se registra con la forma de pago de la caja")
        }

    @Test
    fun `sin tasa cargada no se cotiza`() =
        testApplication {
            transaction(database) { exec("DELETE FROM tasas_cambio") }
            val response = kioskClient(service).postQuote("order-1")
            assertEquals(HttpStatusCode.Conflict, response.status)
            assertTrue(response.bodyAsText().contains("tasa de cambio"))
        }

    @Test
    fun `un cobro aprobado por el punto se registra aunque la cotizacion ya vencio`() =
        testApplication {
            configureTerminal()
            val client = kioskClient(service)
            val quote = client.quote("order-1")
            transaction(database) { exec("UPDATE kiosco_pedido SET quote_expira_en = '2020-01-01 00:00:00'") }

            assertEquals(HttpStatusCode.OK, client.pay("order-1", quote.total).status)
            assertEquals("FACTURADO", estado("order-1"))
        }

    @Test
    fun `respuesta perdida queda por verificar y si el punto aprobo se factura una sola vez`() =
        testApplication {
            configureTerminal()
            val client = kioskClient(service)
            val quote = client.quote("order-1")

            assertEquals("POR_VERIFICAR", client.review("order-1", "unknown").status)
            assertEquals("POR_VERIFICAR", client.review("order-1", "unknown").status, "repetir el aviso no cambia nada")
            assertEquals(0, sales, "mientras no se verifique no se factura")

            assertEquals(HttpStatusCode.OK, client.pay("order-1", quote.total).status)
            assertEquals(HttpStatusCode.OK, client.pay("order-1", quote.total).status)
            assertEquals(1, sales)
            assertEquals("FACTURADO", estado("order-1"))
            assertEquals("FACTURADO", client.review("order-1", "unknown").status, "un aviso tardío no toca un pedido pagado")
        }

    @Test
    fun `si el punto no cobro el pedido se anula y ya no se puede pagar`() =
        testApplication {
            configureTerminal()
            val client = kioskClient(service)
            val quote = client.quote("order-1")
            client.review("order-1", "unknown")

            assertEquals("ANULADO", client.review("order-1", "discard").status)
            assertEquals(HttpStatusCode.Conflict, client.pay("order-1", quote.total).status)
            assertEquals(0, sales)
        }

    @Test
    fun `no se descarta un pedido pagado ni uno de otra caja`() =
        testApplication {
            configureTerminal()
            val client = kioskClient(service)
            val quote = client.quote("order-1")
            client.pay("order-1", quote.total)
            assertEquals(HttpStatusCode.Conflict, client.postReview("order-1", "discard").status)

            client.quote("order-2")
            transaction(database) { exec("UPDATE kiosco_pedido SET id_dispositivo = 'OTRA' WHERE id = 'order-2'") }
            assertEquals(HttpStatusCode.BadRequest, client.postReview("order-2", "unknown").status)
        }

    @Test
    fun `con 3 decimales de precio 100 unidades de 0,014 se cotizan a 1,40 y se cobran a tasa`() =
        testApplication {
            configureTerminal()
            transaction(database) {
                exec("ALTER TABLE parametros_generales ADD COLUMN decimales_precio TINYINT NOT NULL DEFAULT 2")
                exec("UPDATE parametros_generales SET decimales_precio = 3")
                exec("UPDATE item SET precio1 = 0.014, monto_exento = TRUE WHERE id_item = 1")
            }
            KioskVenezuelaSeed.insertRate(database, "301.37000000")
            val client = kioskClient(service)

            assertEquals(3, client.config().decimalesPrecio)
            val response = client.get("/api/v1/kiosk/catalog") { kioskHeaders(token) }
            val catalog = json.decodeFromString<KioskCatalogResponse>(response.bodyAsText())
            assertEquals("0.014", catalog.items.single().price)

            val quote = client.quote("order-1", qty = 100)
            assertEquals("0.014", quote.lines.single().unitPrice)
            assertEquals("1.40", quote.total)
            assertEquals("421.92", quote.charge?.amount)

            assertEquals(HttpStatusCode.OK, client.pay("order-1", quote.total).status)
            val line = assertNotNull(sale).items.single()
            assertEquals(0.014, line.itemPrecioSinIva)
            assertEquals(1.40, line.itemTotalSinIva)
        }

    @Test
    fun `con 2 decimales la configuracion no agrega campos`() =
        testApplication {
            val body = kioskClient(service).get("/api/v1/kiosk/config") { kioskHeaders(token) }.bodyAsText()
            assertTrue("decimalesPrecio" !in body)
        }

    private suspend fun HttpClient.config(): KioskConfigResponse =
        json.decodeFromString(get("/api/v1/kiosk/config") { kioskHeaders(token) }.bodyAsText())

    private suspend fun HttpClient.postQuote(
        orderId: String,
        qty: Int = 1,
    ): HttpResponse =
        post("/api/v1/kiosk/orders/quote") {
            kioskHeaders(token)
            header("Idempotency-Key", orderId)
            contentType(ContentType.Application.Json)
            setBody(KioskQuoteRequest(diningMode = "COMER_AQUI", lines = listOf(KioskQuoteLineRequest(itemId = 1, qty = qty))))
        }

    private suspend fun HttpClient.quote(
        orderId: String,
        qty: Int = 1,
    ): KioskQuoteResponse =
        postQuote(orderId, qty).let {
            assertEquals(HttpStatusCode.OK, it.status, it.bodyAsText())
            json.decodeFromString(it.bodyAsText())
        }

    private suspend fun HttpClient.pay(
        orderId: String,
        amount: String,
    ): HttpResponse =
        post("/api/v1/kiosk/orders/$orderId/pay") {
            kioskHeaders(token)
            contentType(ContentType.Application.Json)
            setBody(KioskPaymentRequest(transactionId = "tx", reference = "R-1", brand = "SUNMI", amount = amount))
        }

    private suspend fun HttpClient.postReview(
        orderId: String,
        action: String,
    ): HttpResponse = post("/api/v1/kiosk/orders/$orderId/payment/$action") { kioskHeaders(token) }

    private suspend fun HttpClient.review(
        orderId: String,
        action: String,
    ): KioskPaymentReviewResponse = json.decodeFromString(postReview(orderId, action).bodyAsText())

    private fun estado(orderId: String): String =
        transaction(database) {
            KioskOrderTable
                .selectAll()
                .where { KioskOrderTable.id eq orderId }
                .single()[KioskOrderTable.estado]
        }

    private fun configureTerminal(config: String = """{"terminal":"sunmi_ve","host":"192.168.1.186","puerto":8100,"forma_pago":66}""") {
        transaction(database) { exec("UPDATE caja SET punto_pago = '$config'") }
    }
}
