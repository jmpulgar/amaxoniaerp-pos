package com.amaxonia.kiosk.hardware.terminal

import com.amaxonia.kiosk.core.money.Money
import com.amaxonia.kiosk.core.network.KioskCardTerminalConfig
import com.amaxonia.kiosk.domain.payment.PaymentResult
import com.amaxonia.kiosk.domain.payment.PaymentTerminal
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import java.util.UUID

/**
 * Venezuelan "punto Sunmi": a payment app that listens on the store network and charges when it
 * receives `GET http://<host>:8100/?mon=<bolívares × 100>`. It answers once the customer finishes:
 * `estatus` "OK" with `code` "00" is approved and `recibo` is the voucher text.
 *
 * The protocol has no order id, no cancel and no way to ask for a past charge. So a request is sent
 * at most once, and any answer that is not clearly "approved" or "rejected" is [PaymentResult.Unknown].
 */
class SunmiVePaymentTerminal(
    private val httpClient: HttpClient,
    private val config: KioskCardTerminalConfig,
) : PaymentTerminal {
    override val isAvailable: Boolean = !config.host.isNullOrBlank()
    override val canCancel: Boolean = false

    override suspend fun processPayment(
        amount: Money,
        orderId: String,
    ): PaymentResult {
        val cents = amount.amount.movePointRight(2).toBigInteger()
        if (cents.signum() <= 0) return PaymentResult.Error("Monto inválido para el punto de pago")
        return try {
            val response =
                httpClient.get("http://${config.host}:${config.port ?: DEFAULT_PORT}/") {
                    parameter("mon", cents.toString())
                    contentType(ContentType.Application.Json)
                }
            interpret(response.status, response.bodyAsText(), amount)
        } catch (e: IOException) {
            if (e.neverConnected()) {
                PaymentResult.Error("No hay conexión con el punto de pago (${config.host})", e)
            } else {
                PaymentResult.Unknown("Se perdió la conexión con el punto de pago")
            }
        }
    }

    override suspend fun cancelPayment(): Boolean = false

    private fun interpret(
        status: HttpStatusCode,
        body: String,
        amount: Money,
    ): PaymentResult {
        val answer = runCatching { Json.parseToJsonElement(body).jsonObject }.getOrNull()
        val estatus = answer?.text("estatus")
        val code = answer?.text("code").orEmpty()
        return when {
            status.value in CLIENT_ERRORS -> PaymentResult.Error("El punto de pago no aceptó la solicitud (${status.value})")
            !status.isSuccess() || estatus == null -> PaymentResult.Unknown("El punto de pago dio una respuesta que no se entiende")
            estatus != STATUS_OK -> PaymentResult.Declined(reason = rejection(code))
            code == CODE_APPROVED -> approved(answer.text("recibo").orEmpty(), amount)
            code.isBlank() -> PaymentResult.Unknown("El punto de pago no dijo si aprobó el cobro")
            else -> PaymentResult.Declined(reason = rejection(code))
        }
    }

    private fun approved(
        voucher: String,
        amount: Money,
    ): PaymentResult.Success {
        val transactionId = "$TRANSACTION_PREFIX${UUID.randomUUID()}"
        return PaymentResult.Success(
            transactionId = transactionId,
            authCode = "",
            // The terminal only returns the voucher text; its reference is printed inside.
            reference = VOUCHER_REFERENCE.find(voucher)?.groupValues?.get(1) ?: transactionId.takeLast(REFERENCE_LENGTH),
            last4 = "",
            brand = BRAND,
            amount = amount,
            voucher = voucher.trim().ifEmpty { null },
        )
    }

    private fun rejection(code: String) = if (code.isBlank()) "Pago rechazado" else "Pago rechazado (código $code)"

    private fun JsonObject.text(key: String): String? = runCatching { get(key)?.jsonPrimitive?.contentOrNull?.trim() }.getOrNull()

    /** The request never left the kiosk, so nothing was charged. */
    private fun IOException.neverConnected(): Boolean =
        this is ConnectException || this is UnknownHostException || this is NoRouteToHostException

    companion object {
        const val DRIVER = "sunmi_ve"
        const val DEFAULT_PORT = 8100
        private const val STATUS_OK = "OK"
        private const val CODE_APPROVED = "00"
        private const val BRAND = "PUNTO SUNMI"
        private const val TRANSACTION_PREFIX = "SUNMI-"
        private const val REFERENCE_LENGTH = 12
        private const val CONNECT_TIMEOUT_MS = 6_000L

        /** The customer inserts the card, picks the account and types the PIN while the request is open. */
        private const val ANSWER_TIMEOUT_MS = 180_000L
        private val CLIENT_ERRORS = 400..499
        private val VOUCHER_REFERENCE = Regex("""(?i)\bREF[A-Z]*\.?\s*[:#]?\s*(\d{4,20})""")

        /** Own client: no session headers, and never re-sends a request (that could charge twice). */
        fun createHttpClient(engine: HttpClientEngine = defaultEngine()): HttpClient =
            HttpClient(engine) {
                followRedirects = false
                install(HttpTimeout) {
                    connectTimeoutMillis = CONNECT_TIMEOUT_MS
                    socketTimeoutMillis = ANSWER_TIMEOUT_MS
                }
            }

        private fun defaultEngine(): HttpClientEngine =
            OkHttp.create {
                config { retryOnConnectionFailure(false) }
            }
    }
}
