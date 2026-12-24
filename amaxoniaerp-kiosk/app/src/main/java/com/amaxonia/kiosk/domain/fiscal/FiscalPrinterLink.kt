package com.amaxonia.kiosk.domain.fiscal

import java.io.IOException

/** One way of talking to a fiscal printer (`TrabajoFiscal.protocolo`). It never re-sends anything. */
interface FiscalPrinterLink {
    /** @throws IOException when the printer cannot be reached or does not answer in time. */
    @Throws(IOException::class)
    suspend fun send(
        connection: FiscalConnection,
        text: String,
        timeoutSeconds: Int,
    ): FiscalReply
}

data class FiscalReply(
    val accepted: Boolean,
    val text: String,
)
