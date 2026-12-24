package com.amaxonia.kiosk.domain.payment

import com.amaxonia.kiosk.core.money.Money
import com.amaxonia.kiosk.core.network.KioskCardTerminalConfig

/** Builds the adapter of one kind of terminal for the address configured in the caja. */
typealias CardTerminalDriver = (KioskCardTerminalConfig) -> PaymentTerminal

/**
 * Uses the terminal configured for the caja in Flow (`cardTerminal` of `/config`). Each country's
 * terminal is one entry in [drivers]; a driver this version does not know is reported unavailable
 * instead of charging with another one. Without a configured terminal it behaves as [fallback].
 */
class ConfigurablePaymentTerminal(
    private val fallback: PaymentTerminal,
    private val drivers: Map<String, CardTerminalDriver>,
    private val config: () -> KioskCardTerminalConfig?,
) : PaymentTerminal {
    override val isAvailable: Boolean get() = current().isAvailable
    override val canCancel: Boolean get() = current().canCancel

    override suspend fun processPayment(
        amount: Money,
        orderId: String,
    ): PaymentResult = current().processPayment(amount, orderId)

    override suspend fun cancelPayment(): Boolean = current().cancelPayment()

    private fun current(): PaymentTerminal {
        val configured = config() ?: return fallback
        return drivers[configured.driver]?.invoke(configured) ?: UnavailablePaymentTerminal()
    }
}
