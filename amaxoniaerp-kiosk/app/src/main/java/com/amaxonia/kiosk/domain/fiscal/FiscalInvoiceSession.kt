package com.amaxonia.kiosk.domain.fiscal

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Fiscal invoice of the order on screen. */
sealed interface FiscalInvoiceStatus {
    /** The caja has no fiscal printer (Panamá, or Venezuela without one). */
    data object NotUsed : FiscalInvoiceStatus

    data object Printing : FiscalInvoiceStatus

    data class Printed(
        val fiscalNumber: String,
    ) : FiscalInvoiceStatus

    /** The staff prints it from their menu. */
    data object Pending : FiscalInvoiceStatus
}

/**
 * Prints the fiscal invoice of each sale in [scope], so leaving the screen never interrupts it, and
 * tells the screen of the current order how it went.
 */
class FiscalInvoiceSession(
    private val invoices: FiscalInvoiceUseCase,
    private val scope: CoroutineScope,
    private val hasPrinter: () -> Boolean,
) {
    private val _status = MutableStateFlow<FiscalInvoiceStatus>(FiscalInvoiceStatus.NotUsed)
    val status: StateFlow<FiscalInvoiceStatus> = _status.asStateFlow()
    private var currentOrder: String? = null

    /** [orderId] is null when the sale could not be registered yet: it is printed once it is. */
    fun start(orderId: String?) {
        currentOrder = orderId
        _status.value =
            when {
                !hasPrinter() -> FiscalInvoiceStatus.NotUsed
                orderId == null -> FiscalInvoiceStatus.Pending
                else -> FiscalInvoiceStatus.Printing
            }
        if (orderId != null) printLater(orderId)
    }

    /** Also for sales registered after the customer left. */
    fun printLater(orderId: String) {
        if (!hasPrinter()) return
        scope.launch {
            val result = invoices.print(orderId)
            if (orderId == currentOrder) {
                _status.value =
                    when (result) {
                        is FiscalInvoiceResult.Printed -> FiscalInvoiceStatus.Printed(result.fiscalNumber)
                        is FiscalInvoiceResult.Pending -> FiscalInvoiceStatus.Pending
                    }
            }
        }
    }

    fun reset() {
        currentOrder = null
        _status.value = FiscalInvoiceStatus.NotUsed
    }
}
