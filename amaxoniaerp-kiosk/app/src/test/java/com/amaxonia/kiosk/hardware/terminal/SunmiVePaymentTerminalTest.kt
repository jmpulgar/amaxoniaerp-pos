package com.amaxonia.kiosk.hardware.terminal

import com.amaxonia.kiosk.core.money.Money
import com.amaxonia.kiosk.core.network.KioskCardTerminalConfig
import com.amaxonia.kiosk.domain.payment.PaymentResult
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class SunmiVePaymentTerminalTest {
    private val amount = Money.fromString("11782.86")

    private fun engine(
        body: String,
        status: HttpStatusCode = HttpStatusCode.OK,
    ) = MockEngine { respond(body, status) }

    private fun charge(engine: MockEngine): PaymentResult =
        runBlocking {
            val config = KioskCardTerminalConfig(SunmiVePaymentTerminal.DRIVER, "192.168.1.186", 8100)
            SunmiVePaymentTerminal(SunmiVePaymentTerminal.createHttpClient(engine), config).processPayment(amount, "ord-1")
        }

    @Test
    fun `sends the bolivares in cents to the terminal of the caja`() {
        val engine = engine("""{"estatus":"OK","code":"00","recibo":"BANCO\nREF: 004512\nBs 11.782,86"}""")

        val result = charge(engine) as PaymentResult.Success

        assertEquals("http://192.168.1.186:8100/?mon=1178286", engine.requestHistory.single().url.toString())
        assertEquals(amount, result.amount)
        assertEquals("004512", result.reference)
        assertTrue(result.voucher.orEmpty().startsWith("BANCO"))
    }

    @Test
    fun `an approved charge without a readable reference still has one to trace it`() {
        val result = charge(engine("""{"estatus":"OK","code":"00"}""")) as PaymentResult.Success
        assertTrue(result.reference.isNotBlank() && result.transactionId.endsWith(result.reference))
        assertEquals(null, result.voucher)
    }

    @Test
    fun `rejections are declined and say the code of the bank`() {
        assertEquals(PaymentResult.Declined("Pago rechazado"), charge(engine("""{"estatus":"ERROR"}""")))
        assertEquals(PaymentResult.Declined("Pago rechazado (código 51)"), charge(engine("""{"estatus":"OK","code":"51"}""")))
    }

    @Test
    fun `any answer that is not clear is unknown, never a rejection`() {
        listOf(
            engine("<html>error</html>"),
            engine(""),
            engine("[]"),
            engine("""{"code":"00"}"""),
            engine("""{"estatus":"OK"}"""),
            engine("""{"estatus":"OK","code":"00"}""", HttpStatusCode.InternalServerError),
        ).forEach { assertTrue(charge(it) is PaymentResult.Unknown) }
    }

    @Test
    fun `losing the answer is unknown but not reaching the terminal is a plain error`() {
        assertTrue(charge(MockEngine { throw IOException("unexpected end of stream") }) is PaymentResult.Unknown)
        assertTrue(charge(MockEngine { throw java.net.ConnectException("refused") }) is PaymentResult.Error)
        assertTrue(charge(engine("", HttpStatusCode.NotFound)) is PaymentResult.Error)
    }

    @Test
    fun `a real connection cut mid charge is sent once and reported as unknown`() {
        val connections = AtomicInteger()
        val server = ServerSocket(0)
        thread(isDaemon = true) {
            while (!server.isClosed) {
                runCatching {
                    server.accept().use {
                        connections.incrementAndGet()
                        it.getInputStream().read(ByteArray(READ_BYTES))
                    }
                }
            }
        }

        val result = chargeRealTerminal(server.localPort)
        Thread.sleep(RETRY_WINDOW_MS)
        server.close()

        assertTrue(result is PaymentResult.Unknown)
        assertEquals("the charge must never be repeated by the HTTP client", 1, connections.get())
    }

    @Test
    fun `a terminal that is off is an error, nothing was charged`() {
        val freePort = ServerSocket(0).use { it.localPort }
        assertTrue(chargeRealTerminal(freePort) is PaymentResult.Error)
    }

    @Test
    fun `it is unavailable without an address and only the terminal can cancel`() {
        val client = SunmiVePaymentTerminal.createHttpClient(engine(""))
        val terminal = SunmiVePaymentTerminal(client, KioskCardTerminalConfig(SunmiVePaymentTerminal.DRIVER))
        assertFalse(terminal.isAvailable)
        assertFalse(terminal.canCancel)
        assertFalse(runBlocking { terminal.cancelPayment() })
    }

    private fun chargeRealTerminal(port: Int): PaymentResult =
        runBlocking {
            val config = KioskCardTerminalConfig(SunmiVePaymentTerminal.DRIVER, "127.0.0.1", port)
            SunmiVePaymentTerminal(SunmiVePaymentTerminal.createHttpClient(), config).processPayment(amount, "ord-1")
        }

    private companion object {
        const val READ_BYTES = 2048
        const val RETRY_WINDOW_MS = 400L
    }
}
