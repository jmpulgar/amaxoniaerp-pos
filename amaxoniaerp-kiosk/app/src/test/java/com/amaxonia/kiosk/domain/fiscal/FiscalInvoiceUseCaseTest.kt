package com.amaxonia.kiosk.domain.fiscal

import com.amaxonia.kiosk.data.db.FiscalPrint
import com.amaxonia.kiosk.data.db.FiscalPrintDao
import com.amaxonia.kiosk.hardware.fiscal.FakePnpPrinter
import com.amaxonia.kiosk.hardware.fiscal.FakePnpPrinter.Failure
import com.amaxonia.kiosk.hardware.fiscal.PnpHttpLink
import com.amaxonia.kiosk.testutil.RecordingApi
import com.amaxonia.kiosk.testutil.bodyText
import com.amaxonia.kiosk.testutil.json
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket

/** Printer on a real port and a server that decides like Flow: no fiscal invoice is lost nor printed twice. */
class FiscalInvoiceUseCaseTest {
    private val printer = FakePnpPrinter()
    private val dao = FakeFiscalPrintDao()
    private val savedNumbers = mutableMapOf<String, String>()
    private var online = true
    private var job: String? = null
    private val api =
        RecordingApi { request ->
            val path = request.url.encodedPath
            val orderId = path.substringAfter("/orders/", "").substringBefore('/')
            when {
                !online -> json("{}", HttpStatusCode.BadGateway)
                path.endsWith("/fiscal/job") -> json(jobResponse(orderId))
                path.endsWith("/fiscal/confirm") -> json(confirm(orderId, Json.parseToJsonElement(request.bodyText()).jsonObject))
                else -> json("""[{"orderId":"ord-1","orderNumber":"K1-001","total":"9.10","createdAt":"2026-12-24T12:00:00Z"}]""")
            }
        }
    private val invoices = newUseCase()

    @After
    fun tearDown() = printer.close()

    @Test
    fun `prints once and Flow keeps the number`() =
        runBlocking {
            assertEquals(FiscalInvoiceResult.Printed("321"), invoices.print("ord-1"))
            assertEquals(FiscalInvoiceResult.Printed("321"), invoices.print("ord-1"))

            assertEquals(listOf("@:ord-1:::::M:|E:T"), printer.invoices)
            assertTrue(dao.rows.isEmpty())
        }

    @Test
    fun `sends Flow everything the printer said`() =
        runBlocking {
            invoices.print("ord-1")

            val answer = confirmBodies().single().getValue("answer").jsonObject
            assertEquals("true", answer.getValue("success").jsonPrimitive.content)
            assertEquals(1, answer.getValue("respuestas").jsonArray.size)
            assertEquals(setOf("Q?L", "Q?8:N"), answer.getValue("consultas_antes").jsonObject.keys)
            assertEquals(setOf("Q?L", "Q?8:N"), answer.getValue("consultas_despues").jsonObject.keys)
        }

    @Test
    fun `an answer lost after printing is recovered from the counters without printing again`() =
        runBlocking {
            printer.nextFailure = Failure.CUT_AFTER_PRINTING
            assertEquals(FiscalInvoiceResult.Printed("321"), invoices.print("ord-1"))
            assertEquals(1, printer.invoices.size)
        }

    @Test
    fun `without paper or cut before printing it stays pending and can be printed later`() =
        runBlocking {
            listOf(Failure.REJECTS, Failure.CUT_BEFORE_PRINTING).forEach { failure ->
                printer.nextFailure = failure
                assertTrue(invoices.print("ord-1") is FiscalInvoiceResult.Pending)
                assertTrue(printer.invoices.isEmpty())
                assertTrue(dao.rows.isEmpty())
            }
            assertEquals(FiscalInvoiceResult.Printed("321"), invoices.print("ord-1"))
        }

    @Test
    fun `a printer that dies while printing blocks the next invoice until its counters are read`() =
        runBlocking {
            printer.nextFailure = Failure.CUT_AFTER_PRINTING
            printer.diesAfterInvoice = true
            assertTrue(invoices.print("ord-1") is FiscalInvoiceResult.Pending)
            assertTrue(invoices.print("ord-2") is FiscalInvoiceResult.Pending)
            assertEquals("ord-2 must not move the counters", 1, printer.invoices.size)

            printer.turnOn()
            // The kiosk restarted meanwhile: only what is stored counts.
            assertEquals(FiscalInvoiceResult.Printed("322"), newUseCase().print("ord-2"))

            assertEquals(mapOf("ord-1" to "321", "ord-2" to "322"), savedNumbers)
            assertEquals(2, printer.invoices.size)
        }

    @Test
    fun `a power cut in the middle of a print is settled at startup`() =
        runBlocking {
            dao.failsToSaveAnswer = true
            assertTrue(runCatching { invoices.print("ord-1") }.isFailure)
            dao.failsToSaveAnswer = false
            assertEquals(1, printer.invoices.size)

            newUseCase().settle()

            assertEquals("321", savedNumbers["ord-1"])
            assertEquals(1, printer.invoices.size)
            assertTrue(dao.rows.isEmpty())
        }

    @Test
    fun `printed with the server down only the number is sent again`() =
        runBlocking {
            invoices.print("ord-0")
            job = jobJson("ord-1")
            val offlineAfterJob = printerAnswersThenServerFalls()
            assertTrue(offlineAfterJob is FiscalInvoiceResult.Pending)
            assertEquals(2, printer.invoices.size)

            online = true
            invoices.settle()

            assertEquals("322", savedNumbers["ord-1"])
            assertEquals(2, printer.invoices.size)
        }

    @Test
    fun `when nobody can know the staff decides looking at the paper`() =
        runBlocking {
            loseAnswerAndPrintFromElsewhere("ord-1")

            val lost = invoices.pending().getOrThrow().single()
            assertTrue(lost.lost)
            assertTrue("it is never printed again by itself", invoices.print("ord-1") is FiscalInvoiceResult.Pending)
            assertEquals(1, printer.invoices.size)

            assertEquals(FiscalInvoiceResult.Printed("321"), invoices.confirmPrinted("ord-1", "321"))
            assertEquals(1, printer.invoices.size)
            assertFalse(invoices.pending().getOrThrow().single().lost)
        }

    @Test
    fun `if the staff says it never came out it is printed`() =
        runBlocking {
            loseAnswerAndPrintFromElsewhere("ord-1")
            assertTrue(invoices.confirmNotPrinted("ord-1") is FiscalInvoiceResult.Printed)
            assertEquals(2, printer.invoices.size)
        }

    @Test
    fun `a doubtful invoice does not stop the next sales`() =
        runBlocking {
            loseAnswerAndPrintFromElsewhere("ord-1")
            assertTrue(invoices.print("ord-2") is FiscalInvoiceResult.Printed)
        }

    @Test
    fun `nothing is sent when the printer is off or speaks something unknown`() =
        runBlocking {
            val freePort = ServerSocket(0).use { it.localPort }
            job = jobJson("ord-1", port = freePort)
            assertTrue(invoices.print("ord-1") is FiscalInvoiceResult.Pending)

            job = """{"protocolo":"tfhka-usb","conexion":{"puerto":"COM3"},"comandos":["i"]}"""
            assertTrue(invoices.print("ord-1") is FiscalInvoiceResult.Pending)

            assertTrue(dao.rows.isEmpty())
            assertTrue(printer.requests.isEmpty())
        }

    @Test
    fun `two requests at once for the same sale print one invoice`() =
        runBlocking {
            val results = List(4) { async { invoices.print("ord-1") } }.awaitAll()
            assertEquals(setOf(FiscalInvoiceResult.Printed("321")), results.toSet())
            assertEquals(1, printer.invoices.size)
        }

    @Test
    fun `the customer data of an unsettled invoice is not stored on the kiosk`() =
        runBlocking {
            loseAnswerAndPrintFromElsewhere("ord-1")
            assertFalse(dao.rows.values.single().job.contains("@:"))
        }

    private fun newUseCase() = FiscalInvoiceUseCase(api.client, dao, mapOf(PnpHttpLink.PROTOCOL to PnpHttpLink()))

    private suspend fun loseAnswerAndPrintFromElsewhere(orderId: String) {
        printer.nextFailure = Failure.CUT_AFTER_PRINTING
        printer.diesAfterInvoice = true
        invoices.print(orderId)
        printer.turnOn()
        printer.printFromElsewhere()
        invoices.settle()
    }

    private suspend fun printerAnswersThenServerFalls(): FiscalInvoiceResult {
        dao.beforeFirstSave = { online = false }
        return invoices.print("ord-1")
    }

    private suspend fun confirmBodies(): List<JsonObject> =
        api.requestsTo("POST", "/fiscal/confirm").map { Json.parseToJsonElement(it.bodyText()).jsonObject }

    private fun jobResponse(orderId: String): String =
        savedNumbers[orderId]?.let { """{"orderNumber":"K1-001","fiscalNumber":"$it"}""" }
            ?: """{"orderNumber":"K1-001","job":${job ?: jobJson(orderId)}}"""

    private fun jobJson(
        orderId: String,
        port: Int = printer.connection.port,
    ) = """{"titulo":"Factura","protocolo":"pnp-http","conexion":{"enlace":"pnp-wifi","tipo":"http","host":"127.0.0.1",
        "puerto_tcp":$port,"ruta":"/"},"comandos":["Q?@:$orderId:::::M:|E:T"],"al_fallar":[],"consultas":["Q?L","Q?8:N"],
        "segundos_por_comando":2,"pausa_ms":0,"exigir":null}"""

    /** Same verdict as `PnpVenezuela::interpretar`. */
    private fun confirm(
        orderId: String,
        body: JsonObject,
    ): String {
        val answer = body.getValue("answer").jsonObject
        val before = counter(answer, "consultas_antes")
        val after = counter(answer, "consultas_despues")
        val closing =
            answer.getValue("respuestas").jsonArray.lastOrNull()?.jsonPrimitive?.content?.let {
                Regex("""\|\d+:(\d+):\d+:\d+\|""").find(it)?.groupValues?.get(1)
            }
        val number = body["fiscalNumber"]?.jsonPrimitive?.content ?: closing ?: after?.takeIf { it == (before ?: 0) + 1 }?.toString()
        number?.let { savedNumbers[orderId] = it }
        return when {
            number != null -> """{"orderNumber":"K1-001","fiscalNumber":"$number"}"""
            else -> """{"orderNumber":"K1-001","canRetry":${after != null && after == before},"message":"Sin papel"}"""
        }
    }

    private fun counter(
        answer: JsonObject,
        key: String,
    ): Int? =
        answer.getValue(key).jsonObject["Q?8:N"]?.jsonPrimitive?.content?.let {
            Regex(""":(\d+):\d+:\d+\|""").find(it)?.groupValues?.get(1)?.toInt()
        }

    private class FakeFiscalPrintDao : FiscalPrintDao {
        val rows = mutableMapOf<String, FiscalPrint>()
        var failsToSaveAnswer = false
        var beforeFirstSave: () -> Unit = {}

        override suspend fun save(print: FiscalPrint) {
            if (failsToSaveAnswer && print.orderId in rows) error("se fue la luz")
            if (print.orderId !in rows) beforeFirstSave()
            rows[print.orderId] = print
        }

        override suspend fun getAll(): List<FiscalPrint> = rows.values.toList()

        override suspend fun getByOrderId(orderId: String): FiscalPrint? = rows[orderId]

        override suspend fun delete(orderId: String) {
            rows.remove(orderId)
        }
    }
}
