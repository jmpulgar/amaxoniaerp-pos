package com.amaxonia.kiosk.domain.checkout

import com.amaxonia.kiosk.core.money.Money
import com.amaxonia.kiosk.core.network.KioskApiClient
import com.amaxonia.kiosk.core.network.KioskApiException
import com.amaxonia.kiosk.core.network.KioskCardOption
import com.amaxonia.kiosk.core.network.KioskConflictException
import com.amaxonia.kiosk.core.network.KioskPaymentRequest
import com.amaxonia.kiosk.core.network.KioskPaymentResponse
import com.amaxonia.kiosk.core.network.KioskQuoteLineRequest
import com.amaxonia.kiosk.core.network.KioskQuoteRequest
import com.amaxonia.kiosk.core.network.KioskQuoteResponse
import com.amaxonia.kiosk.data.db.PendingPayment
import com.amaxonia.kiosk.data.db.PendingPaymentDao
import com.amaxonia.kiosk.domain.cart.OrderGraph
import com.amaxonia.kiosk.domain.payment.PaymentMethod
import com.amaxonia.kiosk.domain.payment.PaymentResult
import com.amaxonia.kiosk.domain.payment.PaymentTerminal
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID

sealed interface CheckoutResult {
    data class Success(
        val quote: KioskQuoteResponse,
        val payment: PaymentResult.Success,
        val paymentResponse: KioskPaymentResponse,
    ) : CheckoutResult

    /** The customer was charged but the backend could not register it yet; the outbox retries later. */
    data class PaidPendingSync(
        val quote: KioskQuoteResponse,
        val payment: PaymentResult.Success,
        val error: String,
    ) : CheckoutResult

    data class PaymentDeclined(
        val reason: String,
    ) : CheckoutResult

    data object PaymentCancelled : CheckoutResult

    data class PaymentTerminalError(
        val message: String,
    ) : CheckoutResult

    /** The terminal never answered: the order is on hold until the staff checks it. Never charge it again. */
    data class PaymentUnverified(
        val orderNumber: String,
    ) : CheckoutResult

    /**
     * Nothing was charged ("sin pasarela") and the backend did not register the sale / invoice.
     * [quoteExpired]: the order can no longer be paid and must be quoted again.
     */
    data class RegistrationFailed(
        val message: String,
        val quoteExpired: Boolean,
    ) : CheckoutResult
}

data class SyncPendingResult(
    val orderId: String,
    val success: Boolean,
    val error: String? = null,
)

/**
 * Checkout is split in two steps so the server quote happens exactly once per order:
 * 1. [quote] — the server prices the cart and returns `quote.total`.
 * 2. A payment method charges exactly that total ([payWithCard] or the Yappy flow) and the
 *    approved payment is registered with [registerPayment] (outbox first, then `POST /pay`).
 */
class CheckoutOrderUseCase(
    private val apiClient: KioskApiClient,
    private val paymentTerminal: PaymentTerminal,
    private val pendingPaymentDao: PendingPaymentDao,
    /** A sale paid earlier has just been registered, with the customer already gone. */
    private val onLateRegistration: (orderId: String) -> Unit = {},
    /** A sale has just been registered, now or later: its order goes to the kitchen. */
    private val onRegistered: (KioskPaymentResponse) -> Unit = {},
) {
    private val outboxMutex = Mutex()

    suspend fun quote(
        request: KioskQuoteRequest,
        idempotencyKey: String,
    ): Result<KioskQuoteResponse> = apiClient.quoteOrder(idempotencyKey, request)

    /**
     * Charges exactly the amount fixed by the server quote. [onApproved] fires before the backend
     * registration; [paymentMethodId] is the card method the customer picked (null = default).
     *
     * A terminal that cannot cancel ([PaymentTerminal.canCancel]) keeps charging whatever the kiosk
     * does, so the attempt is written down first and the answer is always awaited, even if the
     * screen is gone: a charge is never lost nor repeated.
     */
    suspend fun payWithCard(
        quote: KioskQuoteResponse,
        onApproved: () -> Unit = {},
        paymentMethodId: Int? = null,
    ): CheckoutResult =
        if (paymentTerminal.canCancel) {
            charge(quote, onApproved, paymentMethodId)
        } else {
            withContext(NonCancellable) {
                pendingPaymentDao.insert(unansweredPayment(quote, paymentMethodId, PendingPayment.STATUS_CHARGING))
                charge(quote, onApproved, paymentMethodId).also { result ->
                    if (result.nothingCharged) pendingPaymentDao.delete(quote.orderId)
                }
            }
        }

    private suspend fun charge(
        quote: KioskQuoteResponse,
        onApproved: () -> Unit,
        paymentMethodId: Int?,
    ): CheckoutResult =
        when (val payment = paymentTerminal.processPayment(Money.fromString(quote.amountToCharge), quote.orderId)) {
            is PaymentResult.Success -> {
                onApproved()
                registerPayment(quote, payment, PaymentMethod.CARD, paymentMethodId)
            }
            is PaymentResult.Declined -> CheckoutResult.PaymentDeclined(payment.reason)
            is PaymentResult.Cancelled -> CheckoutResult.PaymentCancelled
            is PaymentResult.Error -> CheckoutResult.PaymentTerminalError(payment.message)
            is PaymentResult.Unknown -> {
                val unanswered = unansweredPayment(quote, paymentMethodId, PendingPayment.STATUS_UNVERIFIED)
                pendingPaymentDao.insert(unanswered.copy(lastError = payment.reason))
                // Best effort: PaymentReviewUseCase tells the server again until it answers.
                apiClient.markPaymentUnknown(quote.orderId)
                CheckoutResult.PaymentUnverified(quote.formattedOrderNumber)
            }
        }

    private val CheckoutResult.nothingCharged: Boolean
        get() =
            this is CheckoutResult.PaymentDeclined ||
                this is CheckoutResult.PaymentCancelled ||
                this is CheckoutResult.PaymentTerminalError

    /**
     * "Sin pasarela": no card terminal is connected, so the card payment is registered as a manual
     * one (the cashier collects it) and the order is invoiced with the chosen card method.
     * SAFETY: nothing is charged here. This path exists for testing while no certified terminal is
     * integrated; a production kiosk that must not give orders away needs a real terminal adapter.
     *
     * No money moved, so it skips the outbox: a failure is reported ([CheckoutResult.RegistrationFailed])
     * instead of completing the order without its electronic invoice. Retrying with the same quote is
     * safe — the backend answers an already invoiced order with its existing invoice.
     */
    suspend fun registerManualCardPayment(
        quote: KioskQuoteResponse,
        option: KioskCardOption,
    ): CheckoutResult {
        val payment =
            PaymentResult.Success(
                transactionId = "$MANUAL_TRANSACTION_PREFIX${UUID.randomUUID()}",
                authCode = MANUAL_AUTH_CODE,
                reference = MANUAL_REFERENCE,
                last4 = "",
                brand = option.name.ifBlank { option.siglas }.take(MAX_BRAND_LENGTH),
                amount = Money.fromString(quote.total),
            )
        val request =
            createPendingPayment(quote, payment, PaymentMethod.CARD, option.id).toRequest()
        return withContext(NonCancellable) {
            apiClient.payOrder(quote.orderId, request).fold(
                onSuccess = { response ->
                    onRegistered(response)
                    CheckoutResult.Success(quote = quote, payment = payment, paymentResponse = response)
                },
                onFailure = { error ->
                    CheckoutResult.RegistrationFailed(
                        message = (error as? KioskApiException)?.serverMessage ?: error.message.orEmpty(),
                        quoteExpired = error is KioskConflictException,
                    )
                },
            )
        }
    }

    /**
     * Persists the approved payment to the outbox and registers it with the backend. Runs
     * non-cancellable: once money moved, leaving the screen must never lose the record.
     */
    suspend fun registerPayment(
        quote: KioskQuoteResponse,
        payment: PaymentResult.Success,
        method: PaymentMethod,
        paymentMethodId: Int? = null,
    ): CheckoutResult =
        withContext(NonCancellable) {
            outboxMutex.withLock {
                val pendingPayment = createPendingPayment(quote, payment, method, paymentMethodId)
                pendingPaymentDao.insert(pendingPayment)

                apiClient.payOrder(quote.orderId, pendingPayment.toRequest()).fold(
                    onSuccess = { response ->
                        pendingPaymentDao.update(pendingPayment.copy(status = PendingPayment.STATUS_SYNCED))
                        onRegistered(response)
                        CheckoutResult.Success(quote = quote, payment = payment, paymentResponse = response)
                    },
                    onFailure = { error ->
                        val errorMsg = error.message ?: "Fallo de conexión al registrar pago fiscal"
                        pendingPaymentDao.update(
                            pendingPayment.copy(
                                attempts = pendingPayment.attempts + 1,
                                lastError = errorMsg,
                            ),
                        )
                        CheckoutResult.PaidPendingSync(quote = quote, payment = payment, error = errorMsg)
                    },
                )
            }
        }

    /** Retries every paid-but-unregistered order in the outbox, sending the method it was paid with. */
    suspend fun syncPendingPayments(): List<SyncPendingResult> =
        outboxMutex.withLock {
            pendingPaymentDao.getByStatus(PendingPayment.STATUS_PENDING).map { pending ->
                apiClient.payOrder(pending.orderId, pending.toRequest()).fold(
                    onSuccess = { response ->
                        pendingPaymentDao.update(pending.copy(status = PendingPayment.STATUS_SYNCED, lastError = null))
                        onRegistered(response)
                        onLateRegistration(pending.orderId)
                        SyncPendingResult(orderId = pending.orderId, success = true)
                    },
                    onFailure = { error ->
                        val errorMsg = error.message ?: "Error al reintentar pago pendiente"
                        pendingPaymentDao.update(
                            pending.copy(
                                attempts = pending.attempts + 1,
                                lastError = errorMsg,
                            ),
                        )
                        SyncPendingResult(orderId = pending.orderId, success = false, error = errorMsg)
                    },
                )
            }
        }

    private fun createPendingPayment(
        quote: KioskQuoteResponse,
        payment: PaymentResult.Success,
        method: PaymentMethod,
        paymentMethodId: Int?,
    ) = PendingPayment(
        orderId = quote.orderId,
        transactionId = payment.transactionId,
        authCode = payment.authCode,
        reference = payment.reference,
        last4 = payment.last4,
        brand = payment.brand,
        amount = quote.total,
        status = PendingPayment.STATUS_PENDING,
        method = method.wireName,
        paymentMethodId = paymentMethodId,
        orderNumber = quote.formattedOrderNumber,
        chargeText = quote.chargeText(),
    )

    private fun KioskQuoteResponse.chargeText(): String =
        Money.fromString(amountToCharge).toDisplayString(charge?.let { "${it.currency} " }.orEmpty())

    private fun unansweredPayment(
        quote: KioskQuoteResponse,
        paymentMethodId: Int?,
        status: String,
    ) = PendingPayment(
        orderId = quote.orderId,
        transactionId = "",
        authCode = "",
        reference = "",
        last4 = "",
        brand = "",
        amount = quote.total,
        status = status,
        method = PaymentMethod.CARD.wireName,
        paymentMethodId = paymentMethodId,
        orderNumber = quote.formattedOrderNumber,
        chargeText = quote.chargeText(),
    )

    private fun PendingPayment.toRequest() =
        KioskPaymentRequest(
            transactionId = transactionId,
            authCode = authCode,
            reference = reference,
            last4 = last4,
            brand = brand,
            amount = amount,
            method = method,
            paymentMethodId = paymentMethodId,
        )

    companion object {
        const val MANUAL_TRANSACTION_PREFIX = "MANUAL-"
        const val MANUAL_AUTH_CODE = "MANUAL"
        const val MANUAL_REFERENCE = "SIN PASARELA"
        private const val MAX_BRAND_LENGTH = 20

        fun buildQuoteRequest(orderGraph: OrderGraph) =
            KioskQuoteRequest(
                diningMode = orderGraph.diningMode.value,
                tableTent = orderGraph.tableTent.value,
                customerId = orderGraph.customerId.value,
                customerName = orderGraph.customerName.value,
                customerAddress = orderGraph.customerAddress.value.ifBlank { null },
                lines =
                    orderGraph.lines.value.map { line ->
                        KioskQuoteLineRequest(
                            itemId = line.item.id,
                            qty = line.quantity,
                            note = line.note,
                            modifiers = line.selectedModifiers.map { it.optionId },
                        )
                    },
            )
    }
}
