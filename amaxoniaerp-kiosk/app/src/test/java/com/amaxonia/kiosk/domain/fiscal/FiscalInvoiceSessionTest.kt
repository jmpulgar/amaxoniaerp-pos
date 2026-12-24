package com.amaxonia.kiosk.domain.fiscal

import com.amaxonia.kiosk.data.db.FiscalPrint
import com.amaxonia.kiosk.data.db.FiscalPrintDao
import com.amaxonia.kiosk.testutil.RecordingApi
import com.amaxonia.kiosk.testutil.json
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FiscalInvoiceSessionTest {
    private var hasPrinter = true
    private var status = HttpStatusCode.OK
    private val api = RecordingApi { json("""{"orderNumber":"K1-001","fiscalNumber":"00000321"}""", status) }
    private val scope = CoroutineScope(Dispatchers.Default + Job())
    private val session = FiscalInvoiceSession(FiscalInvoiceUseCase(api.client, EmptyDao, emptyMap()), scope) { hasPrinter }

    @After
    fun tearDown() = scope.cancel()

    private suspend fun finished() = session.status.first { it != FiscalInvoiceStatus.Printing }

    @Test
    fun `tells the customer the number of the invoice`() =
        runBlocking {
            session.start("ord-1")
            assertEquals(FiscalInvoiceStatus.Printed("00000321"), finished())
        }

    @Test
    fun `a failure sends the customer to the counter`() =
        runBlocking {
            status = HttpStatusCode.BadGateway
            session.start("ord-1")
            assertEquals(FiscalInvoiceStatus.Pending, finished())
        }

    @Test
    fun `without a fiscal printer nothing changes and nothing is asked`() {
        hasPrinter = false
        session.start("ord-1")
        session.printLater("ord-2")
        assertEquals(FiscalInvoiceStatus.NotUsed, session.status.value)
        assertTrue(api.requests.isEmpty())
    }

    @Test
    fun `a sale not registered yet is pending and printed when it is registered`() =
        runBlocking {
            session.start(orderId = null)
            assertEquals(FiscalInvoiceStatus.Pending, session.status.value)

            session.printLater("ord-1")
            waitForPrints()
            assertEquals(1, api.requestsTo("POST", "/ord-1/fiscal/job").size)
            assertEquals(FiscalInvoiceStatus.Pending, session.status.value)
        }

    @Test
    fun `the invoice of the previous customer never shows on the next session`() =
        runBlocking {
            session.start("ord-1")
            session.reset()
            waitForPrints()
            assertEquals(FiscalInvoiceStatus.NotUsed, session.status.value)
        }

    private suspend fun waitForPrints() {
        scope.coroutineContext[Job]
            ?.children
            ?.toList()
            .orEmpty()
            .joinAll()
    }

    private object EmptyDao : FiscalPrintDao {
        override suspend fun save(print: FiscalPrint) = Unit

        override suspend fun getAll(): List<FiscalPrint> = emptyList()

        override suspend fun getByOrderId(orderId: String): FiscalPrint? = null

        override suspend fun delete(orderId: String) = Unit
    }
}
