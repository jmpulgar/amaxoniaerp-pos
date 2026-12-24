package com.amaxonia.kiosk.di

import com.amaxonia.kiosk.domain.payment.PaymentTerminal
import com.amaxonia.kiosk.domain.payment.UnavailablePaymentTerminal

/**
 * `prod` flavor bindings: without a terminal configured in the caja (see `ConfigurablePaymentTerminal`)
 * the build has none, so CARD is hidden; Yappy keeps working through the backend.
 */
object FlavorModule {
    fun paymentTerminal(): PaymentTerminal = UnavailablePaymentTerminal()
}
