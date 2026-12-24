package com.amaxonia.kiosk.domain.checkout

import com.amaxonia.kiosk.core.network.KioskApiClient
import com.amaxonia.kiosk.data.db.PendingPayment
import com.amaxonia.kiosk.data.db.PendingPaymentDao
import java.util.UUID

/**
 * Card charges whose answer was lost. The staff looks at the terminal and settles each one:
 * [confirmCharged] registers the sale, [confirmNotCharged] voids the order.
 */
class PaymentReviewUseCase(
    private val apiClient: KioskApiClient,
    private val pendingPaymentDao: PendingPaymentDao,
    private val checkout: CheckoutOrderUseCase,
) {
    /** App start only: a charge still "in progress" then was cut by a crash, reboot or power loss. */
    suspend fun recoverInterruptedCharges() {
        pendingPaymentDao.getByStatus(PendingPayment.STATUS_CHARGING).forEach {
            pendingPaymentDao.update(
                it.copy(status = PendingPayment.STATUS_UNVERIFIED, lastError = "El kiosko se apagó durante el cobro"),
            )
        }
    }

    suspend fun pending(): List<PendingPayment> = pendingPaymentDao.getByStatus(PendingPayment.STATUS_UNVERIFIED)

    /** Tells the server which orders are on hold (it may have been offline) and drops the ones already settled there. */
    suspend fun reportToServer() {
        pending().forEach { payment ->
            apiClient.markPaymentUnknown(payment.orderId).onSuccess { review ->
                if (review.status != STATUS_ON_HOLD) pendingPaymentDao.delete(payment.orderId)
            }
        }
    }

    /** The terminal shows the charge as approved: it is registered like any paid order (retried by the outbox). */
    suspend fun confirmCharged(
        payment: PendingPayment,
        reference: String,
    ): Result<Unit> {
        pendingPaymentDao.update(
            payment.copy(
                transactionId = "$TRANSACTION_PREFIX${UUID.randomUUID()}",
                reference = reference.trim(),
                brand = BRAND,
                status = PendingPayment.STATUS_PENDING,
                lastError = null,
            ),
        )
        val result = checkout.syncPendingPayments().firstOrNull { it.orderId == payment.orderId }
        return if (result?.success == false) {
            Result.failure(IllegalStateException(result.error.orEmpty()))
        } else {
            Result.success(Unit)
        }
    }

    suspend fun confirmNotCharged(payment: PendingPayment): Result<Unit> =
        apiClient.discardPayment(payment.orderId).map { pendingPaymentDao.delete(payment.orderId) }

    companion object {
        private const val STATUS_ON_HOLD = "POR_VERIFICAR"
        private const val TRANSACTION_PREFIX = "VERIFICADO-"
        private const val BRAND = "PUNTO (VERIFICADO)"
    }
}
