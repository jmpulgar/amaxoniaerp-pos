package com.amaxonia.kiosk.hardware.fiscal

import com.amaxonia.kiosk.domain.fiscal.FiscalConnection
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** Printer of the PnP protocol on a real port: numbers invoices and can fail like the real one. */
class FakePnpPrinter : AutoCloseable {
    enum class Failure {
        /** Prints, but the connection is cut before it answers. */
        CUT_AFTER_PRINTING,

        /** The connection is cut and nothing is printed. */
        CUT_BEFORE_PRINTING,

        /** Out of paper: it answers with an error. */
        REJECTS,
    }

    val invoices = CopyOnWriteArrayList<String>()
    val requests = CopyOnWriteArrayList<String>()

    /** Applied to the next invoice only. */
    @Volatile var nextFailure: Failure? = null

    /** Turns itself off right after the next invoice request. */
    @Volatile var diesAfterInvoice = false

    @Volatile private var lastNumber = FIRST_NUMBER

    @Volatile private var on = true
    private val server = ServerSocket(0)
    val connection = FiscalConnection(host = "127.0.0.1", port = server.localPort, path = "/")

    init {
        thread(isDaemon = true) {
            while (!server.isClosed) runCatching { server.accept().use(::attend) }
        }
    }

    fun turnOn() {
        on = true
    }

    /** Another till printed on the same machine. */
    fun printFromElsewhere(count: Int = 1) {
        lastNumber += count
    }

    override fun close() = server.close()

    private fun attend(socket: Socket) {
        val line = socket.getInputStream().bufferedReader(Charsets.ISO_8859_1).readLine()
        if (line == null || !on) return
        val target = line.removePrefix("GET ").substringBeforeLast(" HTTP/")
        requests += target
        answer(target.removePrefix("/Q?"))?.let {
            socket.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\n\r\n$it".toByteArray())
            socket.getOutputStream().flush()
        }
    }

    private fun answer(frame: String): String? =
        when {
            frame == "L" -> """{"stat":"ok","resp":"EOO0000001:J-00000000-0:x|"}"""
            frame == "8:N" -> """{"stat":"ok","resp":"0:00:45:261224:004351:391:$lastNumber:114:31|"}"""
            else -> printInvoice(frame)
        }

    private fun printInvoice(frame: String): String? {
        val failure = nextFailure.also { nextFailure = null }
        if (diesAfterInvoice) {
            on = false
            diesAfterInvoice = false
        }
        val prints = failure != Failure.REJECTS && failure != Failure.CUT_BEFORE_PRINTING
        if (prints) {
            lastNumber++
            invoices += frame
        }
        return when (failure) {
            null -> """{"stat":"ok","resp":"1|1|1|392:$lastNumber:61:0|"}"""
            Failure.REJECTS -> """{"stat":"ok","resp":"1|ERROR 7|"}"""
            Failure.CUT_AFTER_PRINTING, Failure.CUT_BEFORE_PRINTING -> null
        }
    }

    companion object {
        const val FIRST_NUMBER = 320
    }
}
