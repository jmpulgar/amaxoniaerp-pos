package com.amaxonia.kiosk.domain.flow

import com.amaxonia.kiosk.core.network.KioskCardOption
import com.amaxonia.kiosk.core.network.KioskCardTerminalConfig
import com.amaxonia.kiosk.core.network.KioskConfigResponse
import com.amaxonia.kiosk.core.network.KioskHttpClientFactory
import com.amaxonia.kiosk.domain.payment.PaymentMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CheckoutFlowPolicyTest {
    @Test
    fun `dining mode screen is skipped only when exactly one mode is enabled`() {
        assertEquals("PARA_LLEVAR", CheckoutFlowPolicy.singleDiningMode(KioskConfigResponse(diningModes = listOf("PARA_LLEVAR"))))
        assertNull(CheckoutFlowPolicy.singleDiningMode(KioskConfigResponse(diningModes = listOf("COMER_AQUI", "PARA_LLEVAR"))))
        assertNull(CheckoutFlowPolicy.singleDiningMode(KioskConfigResponse(diningModes = emptyList())))
        assertNull(CheckoutFlowPolicy.singleDiningMode(null))
    }

    @Test
    fun `table tent only for dispatch MESAS and eat-in`() {
        val mesas = KioskConfigResponse(dispatch = "MESAS")
        assertTrue(CheckoutFlowPolicy.needsTableTent(mesas, "COMER_AQUI"))
        assertFalse(CheckoutFlowPolicy.needsTableTent(mesas, "PARA_LLEVAR"))
        assertFalse(CheckoutFlowPolicy.needsTableTent(KioskConfigResponse(dispatch = "RETIRO_MOSTRADOR"), "COMER_AQUI"))
        assertFalse(CheckoutFlowPolicy.needsTableTent(null, "COMER_AQUI"))
    }

    @Test
    fun `payment methods come from config and CARD is hidden without a terminal`() {
        val both = KioskConfigResponse(paymentMethods = listOf("CARD", "YAPPY", "BITCOIN"))
        assertEquals(listOf(PaymentMethod.CARD, PaymentMethod.YAPPY), CheckoutFlowPolicy.availablePaymentMethods(both, true))
        assertEquals(listOf(PaymentMethod.YAPPY), CheckoutFlowPolicy.availablePaymentMethods(both, false))
        assertEquals(listOf(PaymentMethod.CARD), CheckoutFlowPolicy.availablePaymentMethods(null, true))
        assertEquals(emptyList<PaymentMethod>(), CheckoutFlowPolicy.availablePaymentMethods(null, false))
    }

    @Test
    fun `without a terminal CARD stays available when the company lists card methods`() {
        val withCards =
            KioskConfigResponse(
                paymentMethods = listOf("CARD", "YAPPY"),
                cardOptions = listOf(KioskCardOption(id = 49, name = "VISA", siglas = "TDC")),
            )
        assertEquals(listOf(PaymentMethod.CARD, PaymentMethod.YAPPY), CheckoutFlowPolicy.availablePaymentMethods(withCards, false))
        assertEquals(listOf(49), CheckoutFlowPolicy.cardOptions(withCards).map { it.id })
        assertEquals(emptyList<KioskCardOption>(), CheckoutFlowPolicy.cardOptions(null))
    }

    @Test
    fun `where only a terminal may charge there is no manual card payment`() {
        val cards = listOf(KioskCardOption(id = 49, name = "VISA", siglas = "TDC"))
        val venezuela = KioskConfigResponse(paymentMethods = listOf("CARD"), cardOptions = cards, manualCardPayment = false)
        assertEquals(emptyList<PaymentMethod>(), CheckoutFlowPolicy.availablePaymentMethods(venezuela, false))
        assertEquals(listOf(PaymentMethod.CARD), CheckoutFlowPolicy.availablePaymentMethods(venezuela, true))

        val withTerminal =
            KioskConfigResponse(cardOptions = cards, cardTerminal = KioskCardTerminalConfig(driver = "sunmi_ve", host = "192.168.1.186"))
        assertEquals(
            "the caja decides how its terminal is registered",
            emptyList<KioskCardOption>(),
            CheckoutFlowPolicy.cardOptions(withTerminal),
        )
    }

    @Test
    fun `config without paymentMethods defaults to CARD`() {
        val config = KioskHttpClientFactory.jsonConfig.decodeFromString(KioskConfigResponse.serializer(), """{"version": 2}""")
        assertEquals(listOf("CARD"), config.paymentMethods)
    }
}
