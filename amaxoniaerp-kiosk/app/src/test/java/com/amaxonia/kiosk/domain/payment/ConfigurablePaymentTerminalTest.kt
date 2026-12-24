package com.amaxonia.kiosk.domain.payment

import com.amaxonia.kiosk.core.money.Money
import com.amaxonia.kiosk.core.network.KioskCardTerminalConfig
import com.amaxonia.kiosk.testutil.FakePaymentTerminal
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigurablePaymentTerminalTest {
    private val sunmi = FakePaymentTerminal(canCancel = false)
    private val flavor = FakePaymentTerminal()
    private var config: KioskCardTerminalConfig? = null
    private val terminal = ConfigurablePaymentTerminal(flavor, mapOf("sunmi_ve" to { sunmi })) { config }

    @Test
    fun `without a terminal in the caja the build behaves as before`() =
        runTest {
            terminal.processPayment(Money.fromString("1.00"), "o")
            assertEquals(1, flavor.processCalls)
            assertTrue(terminal.canCancel)
            assertFalse(ConfigurablePaymentTerminal(UnavailablePaymentTerminal(), emptyMap()) { null }.isAvailable)
        }

    @Test
    fun `the terminal chosen in the caja is used as soon as the config changes`() =
        runTest {
            config = KioskCardTerminalConfig("sunmi_ve", "10.0.0.5")
            terminal.processPayment(Money.fromString("1.00"), "o")
            assertEquals(1, sunmi.processCalls)
            assertEquals(0, flavor.processCalls)
            assertFalse(terminal.canCancel)
        }

    @Test
    fun `an unknown driver is never charged with another terminal`() =
        runTest {
            config = KioskCardTerminalConfig("otro_banco", "10.0.0.5")
            assertFalse(terminal.isAvailable)
            assertTrue(terminal.processPayment(Money.fromString("1.00"), "o") is PaymentResult.Error)
            assertEquals(0, flavor.processCalls + sunmi.processCalls)
        }
}
