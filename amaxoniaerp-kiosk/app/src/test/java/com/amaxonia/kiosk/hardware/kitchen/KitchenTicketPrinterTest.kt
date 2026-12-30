package com.amaxonia.kiosk.hardware.kitchen

import com.amaxonia.kiosk.core.network.KioskKitchenTicketDto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.util.Base64
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class KitchenTicketPrinterTest {
    private val job = Job()
    private val document = byteArrayOf(0x1B, 0x40, 'K'.code.toByte(), 0x0A)

    @Test
    fun `the printer receives the ticket exactly as the server built it`() {
        printerSocket().use { server ->
            val received = server.readTickets(count = 2)

            printer().print(listOf(ticket(server.localPort), ticket(server.localPort)))

            received.get(5, TimeUnit.SECONDS).forEach { assertArrayEquals(document, it) }
        }
    }

    @Test
    fun `a printer that is off gets the ticket when it comes back`() {
        val port = printerSocket().use { it.localPort }
        printer().print(listOf(ticket(port)))
        Thread.sleep(100)

        ServerSocket(port, 50, InetAddress.getLoopbackAddress()).use { server ->
            assertArrayEquals(document, server.readTickets(count = 1).get(10, TimeUnit.SECONDS).single())
        }
    }

    @Test
    fun `it gives up and an unreadable ticket does not stop the rest`() {
        printerSocket().use { server ->
            val received = server.readTickets(count = 1)
            val closedPort = printerSocket().use { it.localPort }
            val unreadable = ticket(server.localPort).copy(data = "%%%")

            printer(maxAttempts = 2).print(listOf(unreadable, ticket(closedPort), ticket(server.localPort)))

            assertEquals(1, received.get(5, TimeUnit.SECONDS).size)
            runBlocking { withTimeout(15_000) { job.children.toList().joinAll() } }
        }
    }

    private fun printer(maxAttempts: Int = 100) =
        KitchenTicketPrinter(CoroutineScope(Dispatchers.IO + job), retryDelayMs = 20, maxAttempts = maxAttempts)

    private fun ticket(port: Int) =
        KioskKitchenTicketDto(station = "BAR", host = "127.0.0.1", port = port, data = Base64.getEncoder().encodeToString(document))

    private fun printerSocket() = ServerSocket(0, 50, InetAddress.getLoopbackAddress())

    private fun ServerSocket.readTickets(count: Int) =
        Executors.newSingleThreadExecutor().submit<List<ByteArray>> {
            List(count) { accept().use { it.getInputStream().readBytes() } }
        }
}
