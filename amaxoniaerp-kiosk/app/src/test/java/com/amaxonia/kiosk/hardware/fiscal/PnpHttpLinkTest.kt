package com.amaxonia.kiosk.hardware.fiscal

import com.amaxonia.kiosk.domain.fiscal.FiscalConnection
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ServerSocket
import kotlin.concurrent.thread

class PnpHttpLinkTest {
    private val printer = FakePnpPrinter()
    private val link = PnpHttpLink()

    @After
    fun tearDown() = printer.close()

    private fun send(
        text: String,
        to: FiscalConnection = printer.connection,
        seconds: Int = 2,
    ) = runBlocking { link.send(to, text, seconds) }

    @Test
    fun `the frame travels untouched except spaces accents and the signs that break an address`() {
        send("Q?@:MARIA PEÑA:V12345678:::::M:|B:CAFE 50%#1:1000:250:1600:M|E:T")
        assertEquals("/Q?@:MARIA%20PE%D1A:V12345678:::::M:|B:CAFE%2050%25%231:1000:250:1600:M|E:T", printer.requests.single())
    }

    @Test
    fun `returns only the body of an accepted command`() {
        val reply = send("Q?8:N")
        assertTrue(reply.accepted)
        assertEquals("""{"stat":"ok","resp":"0:00:45:261224:004351:391:320:114:31|"}""", reply.text)
    }

    @Test
    fun `an error status is a rejection`() {
        rawServer("HTTP/1.0 500 Internal Server Error\r\n\r\nfalla") { connection ->
            val reply = send("Q?8:N", connection)
            assertFalse(reply.accepted)
            assertEquals("falla", reply.text)
        }
    }

    @Test
    fun `an answer is used even if the printer never closes the connection`() {
        rawServer("HTTP/1.0 200 OK\r\n\r\nlisto", holdMs = 3_000) { connection ->
            assertEquals("listo", send("Q?L", connection, seconds = 1).text)
        }
    }

    @Test
    fun `a cut a silent printer and a printer that is off are all failures and nothing is sent twice`() {
        printer.nextFailure = FakePnpPrinter.Failure.CUT_AFTER_PRINTING
        assertThrows(IOException::class.java) { send("Q?@:X|E:T") }
        assertEquals(1, printer.invoices.size)

        rawServer("", holdMs = 3_000) { connection -> assertThrows(IOException::class.java) { send("Q?L", connection, seconds = 1) } }

        val freePort = ServerSocket(0).use { it.localPort }
        assertThrows(IOException::class.java) { send("Q?L", FiscalConnection("127.0.0.1", freePort)) }
    }

    private fun rawServer(
        response: String,
        holdMs: Long = 0,
        block: (FiscalConnection) -> Unit,
    ) {
        ServerSocket(0).use { server ->
            thread(isDaemon = true) {
                runCatching {
                    server.accept().use {
                        it.getInputStream().bufferedReader().readLine()
                        it.getOutputStream().write(response.toByteArray())
                        it.getOutputStream().flush()
                        Thread.sleep(holdMs)
                    }
                }
            }
            block(FiscalConnection("127.0.0.1", server.localPort))
        }
    }
}
