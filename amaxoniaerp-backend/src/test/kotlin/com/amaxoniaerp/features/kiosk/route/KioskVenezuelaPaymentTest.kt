package com.amaxoniaerp.features.kiosk.route

import com.amaxoniaerp.features.caja.data.CajaTableVE
import com.amaxoniaerp.features.caja.data.SucursalAlmacenTable
import com.amaxoniaerp.features.caja.data.SucursalTable
import com.amaxoniaerp.features.caja.data.VendedorTable
import com.amaxoniaerp.features.clients.data.ClientsTable
import com.amaxoniaerp.features.electronicinvoice.application.ElectronicInvoiceStrategy
import com.amaxoniaerp.features.electronicinvoice.application.ProcessorFactory
import com.amaxoniaerp.features.electronicinvoice.domain.ElectronicInvoiceResult
import com.amaxoniaerp.features.items.data.DepartamentoTable
import com.amaxoniaerp.features.items.data.ItemsTableVE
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
import com.amaxoniaerp.features.pos.data.CajaFormaPagoTable
import com.amaxoniaerp.features.sales.application.ProcessSaleUseCase
import com.amaxoniaerp.features.sales.data.ProcessSaleTransactionalRepository
import com.amaxoniaerp.features.sales.data.SalesFacturaTableVE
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
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import java.math.BigDecimal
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
        seed()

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

            insertRate("2000.00000000")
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

    private suspend fun HttpClient.config(): KioskConfigResponse =
        json.decodeFromString(get("/api/v1/kiosk/config") { kioskHeaders(token) }.bodyAsText())

    private suspend fun HttpClient.postQuote(orderId: String): HttpResponse =
        post("/api/v1/kiosk/orders/quote") {
            kioskHeaders(token)
            header("Idempotency-Key", orderId)
            contentType(ContentType.Application.Json)
            setBody(KioskQuoteRequest(diningMode = "COMER_AQUI", lines = listOf(KioskQuoteLineRequest(itemId = 1, qty = 1))))
        }

    private suspend fun HttpClient.quote(orderId: String): KioskQuoteResponse =
        postQuote(orderId).let {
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

    private fun insertRate(rate: String) {
        transaction(database) { exec("INSERT INTO tasas_cambio (divisa, monedabase, tasa_inversa) VALUES (16, 14, $rate)") }
    }

    private fun seed() {
        transaction(database) {
            exec(
                """
                CREATE TABLE parametros_generales (
                    cod_empresa INT PRIMARY KEY,
                    default_cod_cliente_factura VARCHAR(80) NOT NULL DEFAULT 'CF',
                    default_id_formapago_factura INT NOT NULL DEFAULT 15,
                    porcentaje_impuesto_principal DECIMAL(10,2) NOT NULL DEFAULT 16.00,
                    validar_stock VARCHAR(2) NOT NULL DEFAULT 'NO',
                    dias_vencimiento INT NOT NULL DEFAULT 30,
                    cod_almacen INT NOT NULL DEFAULT 1,
                    rif VARCHAR(50) NULL,
                    pais_id INT NULL DEFAULT 232,
                    moneda VARCHAR(50) NOT NULL DEFAULT 'Bs.',
                    moneda_base INT NOT NULL DEFAULT 14,
                    multi_moneda VARCHAR(2) NOT NULL DEFAULT 'No', -- no decide: en Venezuela siempre se cobra con tasa
                    moneda_secundaria INT NOT NULL DEFAULT 16,
                    moneda_secundaria_abr VARCHAR(50) NOT NULL DEFAULT '€',
                    igtf DECIMAL(10,6) NULL,
                    impresion_directa VARCHAR(2) NOT NULL DEFAULT 'No'
                )
                """.trimIndent(),
            )
            exec("INSERT INTO parametros_generales (cod_empresa) VALUES (1)")
            exec(
                """
                CREATE TABLE tasas_cambio (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    divisa INT NOT NULL,
                    monedabase INT NOT NULL,
                    tasa_inversa DECIMAL(20,8) NOT NULL,
                    facturado VARCHAR(1) NOT NULL DEFAULT 'N'
                )
                """.trimIndent(),
            )
            SchemaUtils.create(
                SucursalTable,
                SucursalAlmacenTable,
                VendedorTable,
                CajaTableVE,
                ClientsTable,
                CajaFormaPagoTable,
                DepartamentoTable,
                ItemsTableVE,
                SalesFacturaTableVE,
            )
            exec("ALTER TABLE caja ADD COLUMN punto_pago TEXT NULL")
            listOf("yappy_device_id", "yappy_group_id", "id_almacenes").forEach { column ->
                exec("ALTER TABLE caja ADD COLUMN $column VARCHAR(100) NULL")
            }
            exec("ALTER TABLE item ADD COLUMN visible_pos CHAR(1) NOT NULL DEFAULT 'T'")
        }
        insertRate("1015.76414489")
        KioskTestSupport.createKioskOrderTables(database)
        transaction(database) {
            exec("ALTER TABLE kiosco_pedido ADD COLUMN tasa DECIMAL(20,8) NULL")
            exec("ALTER TABLE kiosco_pedido ADD COLUMN id_tasa BIGINT NULL")
            exec("ALTER TABLE kiosco_pedido ADD COLUMN total_cobro DECIMAL(18,2) NULL")
            exec("ALTER TABLE kiosco_pedido ADD COLUMN moneda_cobro VARCHAR(10) NULL")
            SucursalTable.insert {
                it[idSucursal] = 1
                it[serie] = "01"
                it[sucursal] = "Caracas"
            }
            CajaTableVE.insert {
                it[idCaja] = KioskTestSupport.CAJA_ID
                it[codCaja] = "C01"
                it[serieCaja] = "01"
                it[descripcion] = "Kiosco Caracas"
                it[idSucursal] = 1
                it[codEstatus] = 1
                it[codAlmacen] = 1
            }
            CajaFormaPagoTable.insert {
                it[idFormaPago] = 45
                it[siglas] = "TDC"
                it[codigo] = 3
                it[descripcion] = "CREDITO"
                it[pos] = 1
                it[activo] = 1
            }
            DepartamentoTable.insert {
                it[id] = 33
                it[codigo] = "33"
                it[descripcion] = "COMIDA"
                it[visible] = true
                it[visiblePos] = 1
            }
            listOf(1 to "CLASSIC", 2 to "OCULTO").forEach { (itemId, name) ->
                ItemsTableVE.insert {
                    it[idItem] = itemId
                    it[codItem] = "P$itemId"
                    it[descripcion1] = name
                    it[codDepartamento] = 33
                    it[departamentoId] = 33
                    it[precio1] = BigDecimal("10.00")
                    it[iva] = BigDecimal("16.00")
                    it[montoExento] = false
                    it[estatus] = "A"
                    it[visiblePos] = ""
                }
            }
            exec("UPDATE item SET visible_pos = 'F' WHERE id_item = 2")
        }
    }
}
