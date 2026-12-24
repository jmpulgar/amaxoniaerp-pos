package com.amaxonia.kiosk.hardware.terminal

import com.amaxonia.kiosk.core.money.Money
import com.amaxonia.kiosk.domain.payment.PaymentResult
import com.amaxonia.kiosk.domain.payment.PaymentTerminal
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

enum class SimulatedAnswer { APPROVE, REJECT, LOSE_CONNECTION }

/**
 * Test terminal ("Simulador" in the caja): charges nothing and waits for the tester to choose the
 * answer on screen, so the whole flow can be checked without the real device.
 */
class SimulatedPaymentTerminal : PaymentTerminal {
    override val isAvailable: Boolean = true
    override val canCancel: Boolean = false

    private var pending: CompletableDeferred<SimulatedAnswer>? = null
    private val _isWaiting = MutableStateFlow(false)
    val isWaiting: StateFlow<Boolean> = _isWaiting.asStateFlow()

    override suspend fun processPayment(
        amount: Money,
        orderId: String,
    ): PaymentResult {
        val answer = CompletableDeferred<SimulatedAnswer>().also { pending = it }
        _isWaiting.value = true
        return try {
            when (answer.await()) {
                SimulatedAnswer.APPROVE -> approved(amount)
                SimulatedAnswer.REJECT -> PaymentResult.Declined("Pago rechazado (simulador)")
                SimulatedAnswer.LOSE_CONNECTION -> PaymentResult.Unknown("Conexión perdida (simulador)")
            }
        } finally {
            _isWaiting.value = false
        }
    }

    fun answer(answer: SimulatedAnswer) {
        pending?.complete(answer)
    }

    override suspend fun cancelPayment(): Boolean = false

    private fun approved(amount: Money) =
        PaymentResult.Success(
            transactionId = "SIM-${UUID.randomUUID()}",
            authCode = "",
            reference = "SIMULADOR",
            last4 = "",
            brand = "SIMULADOR",
            amount = amount,
            voucher = "PRUEBA - NO SE COBRÓ",
        )

    companion object {
        const val DRIVER = "simulador"
    }
}
