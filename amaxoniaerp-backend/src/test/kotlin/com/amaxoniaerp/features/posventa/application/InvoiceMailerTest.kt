package com.amaxoniaerp.features.posventa.application

import com.amaxoniaerp.features.kiosk.route.KioskTestSupport
import com.amaxoniaerp.features.posventa.data.PostSaleTicketRepository
import com.amaxoniaerp.features.posventa.data.PostSaleTicketTable
import com.amaxoniaerp.features.posventa.domain.KitchenPrintGroup
import com.amaxoniaerp.features.posventa.domain.KitchenSale
import com.amaxoniaerp.features.posventa.domain.PostSaleException
import com.amaxoniaerp.features.posventa.domain.PostSaleGateway
import com.amaxoniaerp.features.posventa.domain.PostSaleTicket
import com.amaxoniaerp.features.sales.domain.ProcessSaleRequest
import com.amaxoniaerp.features.sales.domain.ProcessSaleResponse
import com.amaxoniaerp.features.sales.domain.SaleInvoiceInput
import com.amaxoniaerp.features.sales.domain.SalePaymentSummaryInput
import com.zaxxer.hikari.HikariDataSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import java.security.MessageDigest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class InvoiceMailerTest {
    private lateinit var dataSource: HikariDataSource
    private lateinit var database: Database
    private val flow = FakeFlow()
    private val job = Job()
    private val mailer by lazy {
        InvoiceMailer(PostSaleTicketRepository(epochSeconds = { NOW }), flow, CoroutineScope(Dispatchers.IO + job), listOf(1L, 1L))
    }

    @BeforeTest
    fun setUp() {
        dataSource = KioskTestSupport.newDataSource("invoice_mailer")
        database = Database.connect(dataSource)
    }

    @AfterTest
    fun tearDown() {
        dataSource.close()
    }

    @Test
    fun `cada venta facturada del POS pide su correo con un boleto`() {
        createTable()
        afterSale()

        val ticket = flow.tickets.single()
        assertEquals("empresa" to "F-1", ticket.companyDb to ticket.documentId)
        val stored = transaction(database) { PostSaleTicketTable.selectAll().single() }
        assertEquals("correo", stored[PostSaleTicketTable.accion])
        assertEquals(sha256(ticket.secret), stored[PostSaleTicketTable.boleto], "en la base queda el resumen, no el boleto")
        assertEquals(NOW + 120, stored[PostSaleTicketTable.vence])
    }

    @Test
    fun `espera la numeracion fiscal y no manda ventas pendientes ni abonos`() {
        createTable()
        afterSale(sale = sale().copy(feError = "FE: rechazada"))
        afterSale(sale = sale().copy(codEstatus = 1))
        afterSale(sale = sale().copy(success = false))
        afterSale(request = request().copy(useHka20 = true), country = "VE")
        afterSale(request = request().copy(esCobroCreditoPrevio = true))
        assertTrue(flow.tickets.isEmpty())

        afterSale(request = request().copy(useHka20 = true), country = "PA")
        assertEquals(1, flow.tickets.size, "la HKA20 sólo cuenta en Venezuela")
    }

    @Test
    fun `reintenta con un boleto nuevo y se rinde sin romper nada`() {
        createTable()
        flow.failures = 1
        afterSale()
        assertEquals(2, flow.tickets.distinctBy { it.secret }.size)

        flow.tickets.clear()
        flow.failures = 99
        afterSale()
        assertEquals(3, flow.tickets.size)
    }

    @Test
    fun `una empresa sin la migracion no manda nada`() {
        afterSale()
        assertTrue(flow.tickets.isEmpty())
    }

    private fun createTable() = transaction(database) { SchemaUtils.create(PostSaleTicketTable) }

    private fun afterSale(
        request: ProcessSaleRequest = request(),
        sale: ProcessSaleResponse = sale(),
        country: String = "PA",
    ) = runBlocking {
        mailer.afterSale(database, "empresa", country, request, sale)
        job.children.toList().joinAll()
    }

    private fun sale() = ProcessSaleResponse(success = true, idFactura = "F-1", codFactura = "001-1", codEstatus = 2)

    private fun request() =
        ProcessSaleRequest(
            procesar = 1,
            factura =
                SaleInvoiceInput(
                    idCliente = "CF",
                    codCliente = "CF",
                    codVendedor = 1,
                    idShop = 1,
                    idSucursal = 1,
                    idCaja = "CAJA-01",
                    codigoCaja = "C01",
                    idCajaSecuencia = "SEC-1",
                    serieSucursal = "01",
                    formaPago = "EFECTIVO",
                    subtotal = 1.0,
                    ivaTotalFactura = 0.07,
                    totalTotalFactura = 1.07,
                    montoItemsFactura = 1.0,
                    totalizarSubTotal = 1.0,
                    totalizarTotalOperacion = 1.0,
                    totalizarBaseImponible = 1.0,
                    totalizarMontoIva = 0.07,
                    totalizarTotalGeneral = 1.07,
                    usuarioCreacion = "POS",
                ),
            items = emptyList(),
            pagoResumen = SalePaymentSummaryInput(1.07, 1.07, 0.0, 0.0, emptyMap()),
            pagos = emptyList(),
        )

    private fun sha256(text: String) =
        MessageDigest
            .getInstance("SHA-256")
            .digest(text.toByteArray())
            .joinToString("") { "%02x".format(it) }

    private class FakeFlow : PostSaleGateway {
        val tickets = mutableListOf<PostSaleTicket>()
        var failures = 0

        override suspend fun sendToKitchen(
            ticket: PostSaleTicket,
            sale: KitchenSale,
        ): List<KitchenPrintGroup> = emptyList()

        override suspend fun mailInvoice(ticket: PostSaleTicket) {
            tickets += ticket
            if (failures-- > 0) throw PostSaleException("sin red")
        }
    }

    private companion object {
        const val NOW = 1_800_000_000L
    }
}
