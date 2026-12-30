package com.amaxonia.kiosk.hardware.kitchen

import android.util.Log
import com.amaxonia.kiosk.core.network.KioskKitchenTicketDto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Prints the kitchen tickets on the network printers of the store (raw ESC/POS, port 9100).
 *
 * The customer never waits for the kitchen: it runs in the background and a printer that is off or
 * out of reach is tried again until [maxAttempts]. A ticket cut halfway is printed again, because a
 * repeated ticket is better than an order nobody prepares.
 */
class KitchenTicketPrinter(
    private val scope: CoroutineScope,
    private val retryDelayMs: Long = RETRY_DELAY_MS,
    private val maxAttempts: Int = MAX_ATTEMPTS,
) {
    /** One connection at a time per printer: most of them reject or mix a second one. */
    private val printers = ConcurrentHashMap<String, Mutex>()

    fun print(tickets: List<KioskKitchenTicketDto>) {
        tickets.forEach { ticket ->
            val document = decode(ticket) ?: return@forEach
            scope.launch(Dispatchers.IO) { printWithRetries(ticket, document) }
        }
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun decode(ticket: KioskKitchenTicketDto): ByteArray? =
        try {
            Base64.decode(ticket.data)
        } catch (e: IllegalArgumentException) {
            Log.e(TAG, "Unreadable kitchen ticket (${ticket.station})", e)
            null
        }

    private suspend fun printWithRetries(
        ticket: KioskKitchenTicketDto,
        document: ByteArray,
    ) {
        val printer = printers.getOrPut(ticket.host) { Mutex() }
        repeat(maxAttempts) { attempt ->
            if (attempt > 0) delay(retryDelayMs)
            if (printer.withLock { send(ticket, document) }) return
        }
        Log.e(TAG, "Kitchen ticket not printed on ${ticket.host} (${ticket.station})")
    }

    private fun send(
        ticket: KioskKitchenTicketDto,
        document: ByteArray,
    ): Boolean =
        try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ticket.host, ticket.port), CONNECT_TIMEOUT_MS)
                socket.getOutputStream().apply {
                    write(document)
                    flush()
                }
                socket.shutdownOutput()
            }
            true
        } catch (e: IOException) {
            Log.w(TAG, "Kitchen printer ${ticket.host} did not answer: ${e.message}")
            false
        }

    private companion object {
        const val TAG = "KitchenTicketPrinter"
        const val CONNECT_TIMEOUT_MS = 4_000

        /** Every 15 s for half an hour. */
        const val RETRY_DELAY_MS = 15_000L
        const val MAX_ATTEMPTS = 120
    }
}
