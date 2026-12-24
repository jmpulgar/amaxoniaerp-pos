package com.amaxonia.kiosk.hardware.fiscal

import com.amaxonia.kiosk.domain.fiscal.FiscalConnection
import com.amaxonia.kiosk.domain.fiscal.FiscalPrinterLink
import com.amaxonia.kiosk.domain.fiscal.FiscalReply
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket

/**
 * PnP fiscal printers over WiFi (Sunmi PF): `GET http://<host>/<text>`, one connection per request.
 *
 * The request is written by hand because the printer needs ":" "|" "@" and "/" exactly as they are,
 * and because an HTTP client may repeat a request on its own, which would print the invoice twice.
 */
class PnpHttpLink(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : FiscalPrinterLink {
    override suspend fun send(
        connection: FiscalConnection,
        text: String,
        timeoutSeconds: Int,
    ): FiscalReply =
        withContext(ioDispatcher) {
            Socket().use { socket ->
                socket.tcpNoDelay = true
                socket.connect(InetSocketAddress(connection.host, connection.port), CONNECT_TIMEOUT_MS)
                socket.getOutputStream().apply {
                    write(request(connection, text).toByteArray(Charsets.US_ASCII))
                    flush()
                }
                parse(socket.readUntilClosed(timeoutSeconds * MS_PER_SECOND))
            }
        }

    private fun request(
        connection: FiscalConnection,
        text: String,
    ): String {
        val target = connection.path.trimEnd('/') + "/" + text.toByteArray(Charsets.ISO_8859_1).joinToString("", transform = ::escape)
        return "GET $target HTTP/1.0\r\nHost: ${connection.host}\r\nConnection: close\r\n\r\n"
    }

    private fun escape(byte: Byte): String {
        val code = byte.toInt() and BYTE_MASK
        val char = code.toChar()
        return if (code in PRINTABLE && char != '%' && char != '#') char.toString() else "%%%02X".format(code)
    }

    private fun parse(response: String): FiscalReply {
        val status = STATUS_LINE.find(response)?.groupValues?.get(1)?.toInt()
        return FiscalReply(accepted = status == HTTP_OK, text = response.substringAfter("\r\n\r\n", response))
    }

    /** Until the printer closes. Cut or out of time with something read = that is the answer; with nothing = no answer. */
    private fun Socket.readUntilClosed(timeoutMs: Int): String {
        val deadline = System.nanoTime() + timeoutMs * NANOS_PER_MS
        val input: InputStream = getInputStream()
        val received = ByteArrayOutputStream()
        val buffer = ByteArray(BUFFER_BYTES)
        var open = true
        while (open) {
            soTimeout = ((deadline - System.nanoTime()) / NANOS_PER_MS).toInt().coerceAtLeast(1)
            val count =
                try {
                    input.read(buffer)
                } catch (e: IOException) {
                    if (received.size() == 0) throw e
                    END
                }
            if (count == END) open = false else received.write(buffer, 0, count)
        }
        if (received.size() == 0) throw IOException("la impresora cerró la conexión sin contestar")
        return received.toString(Charsets.UTF_8.name())
    }

    companion object {
        /** `TrabajoFiscal.protocolo` this link understands. */
        const val PROTOCOL = "pnp-http"
        private const val CONNECT_TIMEOUT_MS = 4_000
        private const val MS_PER_SECOND = 1_000
        private const val NANOS_PER_MS = 1_000_000L
        private const val BUFFER_BYTES = 2_048
        private const val BYTE_MASK = 0xFF
        private const val HTTP_OK = 200
        private const val END = -1
        private val PRINTABLE = 33..126
        private val STATUS_LINE = Regex("""^HTTP/\d\.\d (\d{3})""")
    }
}
