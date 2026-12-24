package com.amaxonia.kiosk.domain.checkout

import com.amaxonia.kiosk.core.network.KioskHttpClientFactory
import com.amaxonia.kiosk.core.network.KioskQuoteResponse
import com.amaxonia.kiosk.data.db.PendingPayment
import com.amaxonia.kiosk.domain.payment.PaymentResult
import com.amaxonia.kiosk.testutil.CHARGE_BS
import com.amaxonia.kiosk.testutil.FakePaymentTerminal
import com.amaxonia.kiosk.testutil.FakePendingPaymentDao
import com.amaxonia.kiosk.testutil.RecordingApi
import com.amaxonia.kiosk.testutil.approvedCard
import com.amaxonia.kiosk.testutil.bodyText
import com.amaxonia.kiosk.testutil.json
import com.amaxonia.kiosk.testutil.payResponseJson
import com.amaxonia.kiosk.testutil.quoteJson
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Terminals that cannot cancel (Venezuela): no charge is lost, repeated or given away. */
class PaymentReviewUseCaseTest {
    private val quote: KioskQuoteResponse = KioskHttpClientFactory.jsonConfig.decodeFromString(quoteJson(charge = CHARGE_BS))
    private val dao = FakePendingPaymentDao()
    private var online = true
    private var serverStatus = "POR_VERIFICAR"
    private val api =
        RecordingApi { request ->
            val path = request.url.encodedPath
            when {
                !online -> json("{}", HttpStatusCode.BadGateway)
                path.endsWith("/pay") -> json(payResponseJson)
                path.endsWith("/payment/discard") -> json("""{"orderNumber": "K1-042", "status": "ANULADO"}""")
                else -> json("""{"orderNumber": "K1-042", "status": "$serverStatus"}""")
            }
        }
    private val terminal = FakePaymentTerminal(canCancel = false)
    private val checkout = CheckoutOrderUseCase(api.client, terminal, dao)
    private val review = PaymentReviewUseCase(api.client, dao, checkout)

    private fun row(): PendingPayment? = dao.payments["ord-uuid-1234"]

    @Test
    fun `charges the bolivares fixed by the server and registers the sale with the price total`() =
        runBlocking {
            assertTrue(checkout.payWithCard(quote) is CheckoutResult.Success)

            assertEquals("9243.45", terminal.lastAmount?.amount?.toPlainString())
            assertTrue(api.requestsTo("POST", "/pay").single().bodyText().contains("\"amount\":\"9.10\""))
            assertEquals(PendingPayment.STATUS_SYNCED, row()?.status)
        }

    @Test
    fun `the attempt is written down before the terminal is asked and removed when nothing was charged`() =
        runBlocking {
            terminal.delayMs = 100
            terminal.result = PaymentResult.Declined("51")
            val job = launch { checkout.payWithCard(quote) }
            while (terminal.processCalls == 0) yield()
            assertEquals(PendingPayment.STATUS_CHARGING, row()?.status)
            job.join()
            assertNull(row())
        }

    @Test
    fun `leaving the screen does not lose a charge the terminal approves later`() =
        runBlocking {
            terminal.delayMs = 150
            val job = launch { checkout.payWithCard(quote) }
            while (terminal.processCalls == 0) yield()
            job.cancel()
            job.join()
            assertEquals(PendingPayment.STATUS_SYNCED, row()?.status)
            assertEquals(1, api.requestsTo("POST", "/pay").size)
        }

    @Test
    fun `a lost answer puts the order on hold and is never registered as paid by itself`() =
        runBlocking {
            terminal.result = PaymentResult.Unknown("cable")

            assertEquals(CheckoutResult.PaymentUnverified("K1-042"), checkout.payWithCard(quote))
            checkout.syncPendingPayments()

            assertTrue(api.requestsTo("POST", "/pay").isEmpty())
            assertEquals(1, api.requestsTo("POST", "/payment/unknown").size)
            val pending = review.pending().single()
            assertEquals("K1-042", pending.orderNumber)
            assertEquals("Bs. 9,243.45", pending.chargeText)
        }

    @Test
    fun `a charge cut by a power loss is on hold after restarting`() =
        runBlocking {
            dao.insert(approvedRow().copy(status = PendingPayment.STATUS_CHARGING))
            review.recoverInterruptedCharges()
            assertEquals(1, review.pending().size)
        }

    @Test
    fun `the server is told again until it answers and settled orders leave the list`() =
        runBlocking {
            terminal.result = PaymentResult.Unknown("cable")
            online = false
            checkout.payWithCard(quote)
            review.reportToServer()
            assertEquals(1, review.pending().size)

            online = true
            review.reportToServer()
            assertEquals("still on hold", 1, review.pending().size)

            serverStatus = "ANULADO"
            review.reportToServer()
            assertTrue(review.pending().isEmpty())
        }

    @Test
    fun `the staff registers an approved charge with the reference of the terminal`() =
        runBlocking {
            terminal.result = PaymentResult.Unknown("cable")
            checkout.payWithCard(quote)

            assertTrue(review.confirmCharged(review.pending().single(), " 004512 ").isSuccess)

            assertTrue(api.requestsTo("POST", "/pay").single().bodyText().contains("\"reference\":\"004512\""))
            assertEquals(PendingPayment.STATUS_SYNCED, row()?.status)
        }

    @Test
    fun `an approved charge confirmed without connection is kept to be registered later`() =
        runBlocking {
            terminal.result = PaymentResult.Unknown("cable")
            checkout.payWithCard(quote)
            online = false
            assertTrue(review.confirmCharged(review.pending().single(), "004512").isFailure)
            assertEquals(PendingPayment.STATUS_PENDING, row()?.status)
        }

    @Test
    fun `a charge that did not happen is voided in the server before it leaves the list`() =
        runBlocking {
            terminal.result = PaymentResult.Unknown("cable")
            checkout.payWithCard(quote)
            online = false
            assertTrue(review.confirmNotCharged(review.pending().single()).isFailure)
            assertEquals(1, review.pending().size)

            online = true
            assertTrue(review.confirmNotCharged(review.pending().single()).isSuccess)
            assertNull(row())
        }

    private fun approvedRow() =
        approvedCard().let {
            PendingPayment(
                orderId = quote.orderId,
                transactionId = it.transactionId,
                authCode = it.authCode,
                reference = it.reference,
                last4 = it.last4,
                brand = it.brand,
                amount = quote.total,
                status = PendingPayment.STATUS_PENDING,
            )
        }
}
