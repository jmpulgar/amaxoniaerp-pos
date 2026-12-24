package com.amaxonia.kiosk.domain.fiscal

import com.amaxonia.kiosk.core.network.KioskApiClient
import com.amaxonia.kiosk.core.network.KioskApiException
import com.amaxonia.kiosk.core.network.KioskFiscalConfirmResponse
import com.amaxonia.kiosk.core.network.KioskFiscalPendingDto
import com.amaxonia.kiosk.data.db.FiscalPrint
import com.amaxonia.kiosk.data.db.FiscalPrintDao
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import java.io.IOException

sealed interface FiscalInvoiceResult {
    data class Printed(
        val fiscalNumber: String,
    ) : FiscalInvoiceResult

    /** The sale is safe; the invoice stays in the staff list of pending ones. */
    data class Pending(
        val message: String,
    ) : FiscalInvoiceResult
}

/** A sale without fiscal number. [lost] = it was sent to the printer and nobody knows if it came out. */
data class PendingFiscalInvoice(
    val sale: KioskFiscalPendingDto,
    val lost: Boolean,
)

/**
 * Fiscal invoice of a registered sale: Flow says what to print, the kiosk sends it to the printer of
 * the caja and Flow keeps the number.
 *
 * A fiscal invoice cannot be undone, so it is never sent twice: every attempt is written down before
 * it leaves ([FiscalPrint]) and, if the answer is lost, Flow compares the counters of the printer. As
 * another invoice would move those counters, nothing else is printed until they are read.
 */
class FiscalInvoiceUseCase(
    private val apiClient: KioskApiClient,
    private val dao: FiscalPrintDao,
    /** By `TrabajoFiscal.protocolo`. */
    private val links: Map<String, FiscalPrinterLink>,
) {
    private val printer = Mutex()

    /** Safe to repeat: an invoice that already has its number is not printed again. */
    suspend fun print(orderId: String): FiscalInvoiceResult =
        exclusive {
            settleAttempts()
            val attempts = dao.getAll()
            val own = attempts.firstOrNull { it.orderId == orderId }
            when {
                own != null -> FiscalInvoiceResult.Pending(own.lastError ?: PRINTER_OFFLINE)
                attempts.any { !it.countersRead } -> FiscalInvoiceResult.Pending(PRINTER_OFFLINE)
                else -> requestAndPrint(orderId)
            }
        }

    /** Finishes what a power cut, the network or the server left half done. Prints nothing. */
    suspend fun settle() = exclusive { settleAttempts() }

    suspend fun pending(): Result<List<PendingFiscalInvoice>> =
        exclusive {
            settleAttempts()
            val attempts = dao.getAll().map { it.orderId }.toSet()
            apiClient.getFiscalPending().map { sales -> sales.map { PendingFiscalInvoice(it, lost = it.orderId in attempts) } }
        }

    /** The staff found the paper of a lost invoice and typed the number printed on it. */
    suspend fun confirmPrinted(
        orderId: String,
        fiscalNumber: String,
    ): FiscalInvoiceResult =
        exclusive {
            val attempt = dao.getByOrderId(orderId)
            if (attempt == null) FiscalInvoiceResult.Pending(ALREADY_SETTLED) else confirm(attempt, fiscalNumber)
        }

    /** The staff looked at the printer and the lost invoice never came out. */
    suspend fun confirmNotPrinted(orderId: String): FiscalInvoiceResult {
        exclusive { dao.delete(orderId) }
        return print(orderId)
    }

    private suspend fun <T> exclusive(block: suspend () -> T): T = withContext(NonCancellable) { printer.withLock { block() } }

    private suspend fun requestAndPrint(orderId: String): FiscalInvoiceResult =
        apiClient.requestFiscalJob(orderId).fold(
            onSuccess = { response ->
                val number = response.fiscalNumber
                val job = response.job
                when {
                    number != null -> FiscalInvoiceResult.Printed(number)
                    job == null -> FiscalInvoiceResult.Pending(response.message ?: NOTHING_TO_PRINT)
                    else -> sendToPrinter(orderId, job)
                }
            },
            onFailure = { FiscalInvoiceResult.Pending(it.readable()) },
        )

    private suspend fun sendToPrinter(
        orderId: String,
        rawJob: JsonObject,
    ): FiscalInvoiceResult {
        val job = rawJob.toJob()
        val runner = job?.let(::runnerOf)
        return if (job == null || runner == null) {
            FiscalInvoiceResult.Pending(UNSUPPORTED)
        } else {
            runCatching { runner.readCounters(job) }.fold(
                onSuccess = { before -> printOnce(orderId, job, runner, before) },
                onFailure = { FiscalInvoiceResult.Pending("$PRINTER_OFFLINE (${it.message})") },
            )
        }
    }

    private suspend fun printOnce(
        orderId: String,
        job: FiscalJob,
        runner: FiscalJobRunner,
        before: Map<String, String>,
    ): FiscalInvoiceResult {
        // Only what is needed to read the counters again: no customer data stays on the kiosk.
        val attempt =
            FiscalPrint(
                orderId = orderId,
                job = json.encodeToString(FiscalJob.serializer(), job.copy(commands = emptyList(), onRejected = emptyList())),
                answer = json.encodeToString(FiscalAnswer.serializer(), runner.unanswered(job, before)),
                countersRead = false,
            )
        dao.save(attempt)
        val answered = attempt.with(runner.print(job, before))
        dao.save(answered)
        return confirm(answered)
    }

    private suspend fun settleAttempts() {
        dao.getAll().filterNot { it.needsStaff }.forEach { attempt ->
            val read = if (attempt.countersRead) attempt else readCountersAgain(attempt)
            if (read != null) confirm(read)
        }
    }

    /** Null while the printer does not answer. */
    private suspend fun readCountersAgain(attempt: FiscalPrint): FiscalPrint? {
        val job = json.decodeFromString(FiscalJob.serializer(), attempt.job)
        return try {
            val after = runnerOf(job)?.readCounters(job).orEmpty()
            attempt.with(attempt.printerAnswer().copy(after = after)).also { dao.save(it) }
        } catch (e: IOException) {
            dao.save(attempt.copy(lastError = "$PRINTER_OFFLINE (${e.message})"))
            null
        }
    }

    /** Flow decides what the answer means; without a verdict (no connection) it is asked again later. */
    private suspend fun confirm(
        attempt: FiscalPrint,
        readNumber: String? = null,
    ): FiscalInvoiceResult {
        val answer = attempt.printerAnswer()
        val canBeJudged = attempt.countersRead || answer.success || readNumber != null
        return if (canBeJudged) {
            apiClient.confirmFiscalInvoice(attempt.orderId, json.encodeToJsonElement(answer).jsonObject, readNumber).fold(
                onSuccess = { applyVerdict(attempt, it) },
                onFailure = { keep(attempt, it.readable()) },
            )
        } else {
            keep(attempt, PRINTER_OFFLINE)
        }
    }

    private suspend fun applyVerdict(
        attempt: FiscalPrint,
        verdict: KioskFiscalConfirmResponse,
    ): FiscalInvoiceResult {
        val number = verdict.fiscalNumber
        val message = verdict.message ?: UNKNOWN_OUTCOME
        return when {
            number != null -> FiscalInvoiceResult.Printed(number).also { dao.delete(attempt.orderId) }
            verdict.canRetry -> FiscalInvoiceResult.Pending(message).also { dao.delete(attempt.orderId) }
            // Without the counters Flow may still decide later; with them, only somebody looking at the paper can.
            else -> keep(attempt.copy(needsStaff = attempt.needsStaff || attempt.countersRead), message)
        }
    }

    private suspend fun keep(
        attempt: FiscalPrint,
        reason: String,
    ): FiscalInvoiceResult {
        dao.save(attempt.copy(lastError = reason))
        return FiscalInvoiceResult.Pending(reason)
    }

    private fun runnerOf(job: FiscalJob): FiscalJobRunner? = links[job.protocol]?.let(::FiscalJobRunner)

    private fun JsonObject.toJob(): FiscalJob? =
        try {
            json.decodeFromJsonElement<FiscalJob>(this)
        } catch (_: SerializationException) {
            null
        }

    private fun FiscalPrint.printerAnswer(): FiscalAnswer = json.decodeFromString(FiscalAnswer.serializer(), answer)

    private fun FiscalPrint.with(answer: FiscalAnswer) =
        copy(answer = json.encodeToString(FiscalAnswer.serializer(), answer), countersRead = answer.after.isNotEmpty())

    private fun Throwable.readable(): String = (this as? KioskApiException)?.serverMessage ?: SERVER_OFFLINE

    private companion object {
        /** Flow reads these names: every field travels, also the empty ones. */
        val json =
            Json {
                ignoreUnknownKeys = true
                encodeDefaults = true
                explicitNulls = false
            }
        const val PRINTER_OFFLINE = "La impresora fiscal no responde. Revisa que esté encendida, con papel y en la red del local"
        const val SERVER_OFFLINE = "No hay conexión con el servidor"
        const val UNSUPPORTED = "El kiosco no sabe usar esta impresora fiscal. Actualiza la app"
        const val NOTHING_TO_PRINT = "Esta caja no tiene impresora fiscal en Flow"
        const val UNKNOWN_OUTCOME = "No se sabe si la factura se imprimió"
        const val ALREADY_SETTLED = "Esta factura ya no está por revisar"
    }
}
