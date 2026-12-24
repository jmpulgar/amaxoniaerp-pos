package com.amaxonia.kiosk.domain.fiscal

import java.io.IOException

/** Runs a [FiscalJob] on the printer, the same way the Flow Impresora program does on a PC. */
class FiscalJobRunner(
    private val link: FiscalPrinterLink,
) {
    /** @throws IOException when the printer does not answer: nothing was sent to print. */
    @Throws(IOException::class)
    suspend fun readCounters(job: FiscalJob): Map<String, String> =
        job.queries.associateWith { link.send(job.connection, it, job.timeoutSeconds).text }

    /** Sends the commands once. Whatever happens, the counters are read again afterwards. */
    suspend fun print(
        job: FiscalJob,
        before: Map<String, String>,
    ): FiscalAnswer {
        val replies = mutableListOf<FiscalReply>()
        val lost = runCatching { sendUntilRejected(job, replies) }.exceptionOrNull()
        val accepted = replies.filter { it.accepted }.map { it.text }
        val rejection = replies.lastOrNull()?.takeUnless { it.accepted }?.let { FiscalRejection(accepted.size, it.text) }
        val error =
            when {
                rejection != null -> "La impresora fiscal rechazó el paso ${rejection.index + 1} de ${job.commands.size}."
                lost != null -> LOST_ANSWER + lost.message.orEmpty()
                else -> null
            }
        return FiscalAnswer(
            success = error == null,
            message = error ?: "Listo",
            executed = accepted.size,
            total = job.commands.size,
            replies = accepted,
            before = before,
            after = runCatching { readCounters(job) }.getOrDefault(emptyMap()),
            rejection = rejection,
        )
    }

    private suspend fun sendUntilRejected(
        job: FiscalJob,
        replies: MutableList<FiscalReply>,
    ) {
        for (command in job.commands) {
            val reply = link.send(job.connection, command, job.timeoutSeconds)
            replies += reply
            if (!reply.accepted) {
                job.onRejected.forEach { link.send(job.connection, it, job.timeoutSeconds) }
                break
            }
        }
    }

    /** What is known while (or if) the answer of [print] never arrives. */
    fun unanswered(
        job: FiscalJob,
        before: Map<String, String>,
    ) = FiscalAnswer(success = false, message = LOST_ANSWER, total = job.commands.size, before = before)

    private companion object {
        const val LOST_ANSWER = "Se perdió la respuesta de la impresora fiscal. "
    }
}
