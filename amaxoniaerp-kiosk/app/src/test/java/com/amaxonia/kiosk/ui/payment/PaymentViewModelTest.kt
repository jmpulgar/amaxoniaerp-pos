package com.amaxonia.kiosk.ui.payment

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.amaxonia.kiosk.core.money.Money
import com.amaxonia.kiosk.core.network.KioskCardOption
import com.amaxonia.kiosk.core.network.KioskPaymentResponse
import com.amaxonia.kiosk.core.network.KioskQuoteResponse
import com.amaxonia.kiosk.domain.cart.OrderGraph
import com.amaxonia.kiosk.domain.checkout.CheckoutOrderUseCase
import com.amaxonia.kiosk.domain.checkout.CheckoutResult
import com.amaxonia.kiosk.domain.checkout.CheckoutSession
import com.amaxonia.kiosk.domain.checkout.QuoteOrderUseCase
import com.amaxonia.kiosk.testutil.FakePaymentTerminal
import com.amaxonia.kiosk.testutil.approvedCard
import com.amaxonia.kiosk.testutil.payResponseJson
import com.amaxonia.kiosk.testutil.quoteJson
import com.amaxonia.kiosk.testutil.sampleItem
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PaymentViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val json = Json { ignoreUnknownKeys = true }
    private val quote: KioskQuoteResponse = json.decodeFromString(quoteJson(total = "9.10"))
    private val paymentResponse: KioskPaymentResponse = json.decodeFromString(payResponseJson)

    private lateinit var checkoutUseCase: CheckoutOrderUseCase
    private lateinit var quoteOrder: QuoteOrderUseCase
    private lateinit var terminal: FakePaymentTerminal
    private lateinit var orderGraph: OrderGraph

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        checkoutUseCase = mockk()
        quoteOrder = mockk()
        terminal = FakePaymentTerminal()
        orderGraph = OrderGraph().apply { addLine(sampleItem) }
        coEvery { quoteOrder(any()) } returns Result.success(quote)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.session() = CheckoutSession(terminal, mockk(relaxed = true), backgroundScope)

    private fun TestScope.viewModel(session: CheckoutSession = session()) =
        PaymentViewModel(checkoutUseCase, quoteOrder, terminal, session, orderGraph, "RETIRO_MOSTRADOR")

    @Test
    fun `amount shown is the server quote total, not the pre-tax cart subtotal`() =
        runTest(dispatcher) {
            coEvery { checkoutUseCase.payWithCard(quote, any()) } coAnswers {
                delay(1_000_000)
                CheckoutResult.PaymentCancelled
            }

            val vm = viewModel()
            runCurrent()

            assertEquals(Money.fromString("8.50"), orderGraph.subtotal)
            assertEquals(Money.fromString("9.10"), vm.uiState.value.totalAmount)
        }

    @Test
    fun `countdown starts only after the quote returns`() =
        runTest(dispatcher) {
            val gate = CompletableDeferred<Unit>()
            coEvery { quoteOrder(any()) } coAnswers {
                gate.await()
                Result.success(quote)
            }
            coEvery { checkoutUseCase.payWithCard(quote, any()) } coAnswers {
                delay(1_000_000)
                CheckoutResult.PaymentCancelled
            }

            val vm = viewModel()
            advanceTimeBy(10_000)
            assertEquals(PaymentStep.Quoting, vm.uiState.value.step)
            assertTrue(vm.uiState.value.isPaymentInFlight)

            gate.complete(Unit)
            runCurrent()
            assertEquals(PaymentStep.AwaitingPayment(CARD_PAYMENT_TIMEOUT_SECONDS), vm.uiState.value.step)

            advanceTimeBy(5_001)
            assertEquals(PaymentStep.AwaitingPayment(CARD_PAYMENT_TIMEOUT_SECONDS - 5), vm.uiState.value.step)
        }

    @Test
    fun `approved card completes the order with the server order number`() =
        runTest(dispatcher) {
            coEvery { checkoutUseCase.payWithCard(quote, any()) } returns
                CheckoutResult.Success(quote, approvedCard(), paymentResponse)

            val vm = viewModel()
            advanceUntilIdle()

            val step = vm.uiState.value.step as PaymentStep.Completed
            assertEquals("K1-042", step.info.orderNumber)
            assertEquals(Money.fromString("9.10"), step.info.total)
        }

    @Test
    fun `paid but unsynced order still completes with the quote number and receipt lines`() =
        runTest(dispatcher) {
            coEvery { checkoutUseCase.payWithCard(quote, any()) } returns
                CheckoutResult.PaidPendingSync(quote, approvedCard(), "timeout")

            val vm = viewModel()
            advanceUntilIdle()

            val info = (vm.uiState.value.step as PaymentStep.Completed).info
            assertEquals("K1-042", info.orderNumber)
            assertEquals(STATUS_PAID_PENDING_INVOICE, info.paymentResponse.status)
            assertEquals(1, info.paymentResponse.receipt.lines.size)
        }

    @Test
    fun `declined payment updates UI state with reason`() =
        runTest(dispatcher) {
            coEvery { checkoutUseCase.payWithCard(quote, any()) } returns CheckoutResult.PaymentDeclined("FONDOS INSUFICIENTES")

            val vm = viewModel()
            advanceUntilIdle()

            assertEquals(PaymentStep.Declined("FONDOS INSUFICIENTES"), vm.uiState.value.step)
            assertTrue(!vm.uiState.value.isPaymentInFlight)
        }

    @Test
    fun `quote failure shows QUOTE_FAILED and never touches the terminal`() =
        runTest(dispatcher) {
            coEvery { quoteOrder(any()) } returns Result.failure(IllegalStateException("Servidor no disponible"))

            val vm = viewModel()
            advanceUntilIdle()

            assertEquals(PaymentStep.Failed(PaymentFailure.QUOTE_FAILED, "Servidor no disponible"), vm.uiState.value.step)
            assertEquals(0, terminal.processCalls)
        }

    @Test
    fun `timeout cancels the terminal and shows TIMEOUT`() =
        runTest(dispatcher) {
            coEvery { checkoutUseCase.payWithCard(quote, any()) } coAnswers {
                delay(1_000_000)
                CheckoutResult.PaymentCancelled
            }

            val vm = viewModel()
            advanceTimeBy(CARD_PAYMENT_TIMEOUT_SECONDS * 1000L + 1)

            assertEquals(PaymentStep.Failed(PaymentFailure.TIMEOUT), vm.uiState.value.step)
            assertEquals(1, terminal.cancelCalls)
        }

    @Test
    fun `cancelPayment cancels the terminal and calls back`() =
        runTest(dispatcher) {
            coEvery { checkoutUseCase.payWithCard(quote, any()) } coAnswers {
                delay(1_000_000)
                CheckoutResult.PaymentCancelled
            }
            val vm = viewModel()
            runCurrent()

            var cancelled = false
            vm.cancelPayment { cancelled = true }
            runCurrent()

            assertTrue(cancelled)
            assertEquals(1, terminal.cancelCalls)
        }

    @Test
    fun `without a terminal the chosen card method is confirmed manually and completes the order`() =
        runTest(dispatcher) {
            val visa = KioskCardOption(id = 49, name = "VISA", siglas = "TDC")
            terminal = FakePaymentTerminal(isAvailable = false)
            coEvery { checkoutUseCase.registerManualCardPayment(quote, visa) } returns
                CheckoutResult.Success(quote, approvedCard(), paymentResponse)
            val vm = PaymentViewModel(checkoutUseCase, quoteOrder, terminal, session(), orderGraph, "RETIRO_MOSTRADOR", visa)
            advanceUntilIdle()

            assertEquals(PaymentStep.AwaitingManualConfirmation, vm.uiState.value.step)
            assertEquals(Money.fromString("9.10"), vm.uiState.value.totalAmount)
            assertFalse("the idle timer may reset an abandoned confirmation", vm.uiState.value.isPaymentInFlight)
            advanceTimeBy(CARD_PAYMENT_TIMEOUT_SECONDS * 1000L + 1)
            assertEquals("no terminal countdown in manual mode", PaymentStep.AwaitingManualConfirmation, vm.uiState.value.step)

            vm.confirmManualPayment()
            advanceUntilIdle()

            assertEquals("K1-042", (vm.uiState.value.step as PaymentStep.Completed).info.orderNumber)
            assertEquals(0, terminal.processCalls)
            coVerify(exactly = 0) { checkoutUseCase.payWithCard(any(), any(), any()) }
        }

    @Test
    fun `a failed manual registration shows the error and retries the same order`() =
        runTest(dispatcher) {
            val visa = KioskCardOption(id = 49, name = "VISA", siglas = "TDC")
            terminal = FakePaymentTerminal(isAvailable = false)
            coEvery { checkoutUseCase.registerManualCardPayment(quote, visa) } returnsMany
                listOf(
                    CheckoutResult.RegistrationFailed("timeout", quoteExpired = false),
                    CheckoutResult.Success(quote, approvedCard(), paymentResponse),
                )
            val vm = PaymentViewModel(checkoutUseCase, quoteOrder, terminal, session(), orderGraph, "RETIRO_MOSTRADOR", visa)
            advanceUntilIdle()

            vm.confirmManualPayment()
            advanceUntilIdle()
            val failed = vm.uiState.value.step as PaymentStep.Failed
            assertEquals(PaymentFailure.REGISTRATION_FAILED, failed.reason)
            assertEquals("timeout", failed.message)

            vm.retry()
            advanceUntilIdle()

            assertTrue(vm.uiState.value.step is PaymentStep.Completed)
            coVerify(exactly = 1) { quoteOrder(any()) }
            coVerify(exactly = 2) { checkoutUseCase.registerManualCardPayment(quote, visa) }
        }

    @Test
    fun `an expired manual order is quoted again on retry`() =
        runTest(dispatcher) {
            val visa = KioskCardOption(id = 49, name = "VISA", siglas = "TDC")
            terminal = FakePaymentTerminal(isAvailable = false)
            coEvery { checkoutUseCase.registerManualCardPayment(quote, visa) } returns
                CheckoutResult.RegistrationFailed("expirada", quoteExpired = true)
            val vm = PaymentViewModel(checkoutUseCase, quoteOrder, terminal, session(), orderGraph, "RETIRO_MOSTRADOR", visa)
            advanceUntilIdle()
            vm.confirmManualPayment()
            advanceUntilIdle()

            vm.retry()
            advanceUntilIdle()

            assertEquals(PaymentStep.AwaitingManualConfirmation, vm.uiState.value.step)
            coVerify(exactly = 2) { quoteOrder(any()) }
        }

    @Test
    fun `with a terminal the chosen card method id is sent with the card payment`() =
        runTest(dispatcher) {
            val visa = KioskCardOption(id = 49, name = "VISA", siglas = "TDC")
            coEvery { checkoutUseCase.payWithCard(quote, any(), 49) } returns
                CheckoutResult.Success(quote, approvedCard(), paymentResponse)

            val vm = PaymentViewModel(checkoutUseCase, quoteOrder, terminal, session(), orderGraph, "RETIRO_MOSTRADOR", visa)
            advanceUntilIdle()

            assertTrue(vm.uiState.value.step is PaymentStep.Completed)
        }

    @Test
    fun `a terminal that cannot cancel shows no countdown and ignores the cancel`() =
        runTest(dispatcher) {
            terminal = FakePaymentTerminal(canCancel = false)
            coEvery { checkoutUseCase.payWithCard(quote, any()) } coAnswers {
                delay(120_000)
                CheckoutResult.PaymentDeclined("51")
            }
            val vm = viewModel()
            advanceTimeBy(CARD_PAYMENT_TIMEOUT_SECONDS * 1000L + 1)

            assertEquals(PaymentStep.AwaitingTerminal, vm.uiState.value.step)
            assertTrue("the idle timer must wait for the terminal", vm.uiState.value.isPaymentInFlight)
            var left = false
            vm.cancelPayment { left = true }
            runCurrent()
            assertFalse(left)

            advanceUntilIdle()
            assertEquals(PaymentStep.Declined("51"), vm.uiState.value.step)
        }

    @Test
    fun `a lost answer shows the order number and offers no way to pay again`() =
        runTest(dispatcher) {
            terminal = FakePaymentTerminal(canCancel = false)
            coEvery { checkoutUseCase.payWithCard(quote, any()) } returns CheckoutResult.PaymentUnverified("K1-042")
            val vm = viewModel()
            advanceUntilIdle()

            assertEquals(PaymentStep.Unverified("K1-042"), vm.uiState.value.step)
            assertFalse(vm.uiState.value.canLeave)
            var left = false
            vm.cancelPayment { left = true }
            runCurrent()
            assertFalse(left)
        }

    @Test
    fun `clearing the ViewModel mid-payment cancels the terminal (no leaked payment)`() =
        runTest(dispatcher) {
            coEvery { checkoutUseCase.payWithCard(quote, any()) } coAnswers {
                delay(1_000_000)
                CheckoutResult.PaymentCancelled
            }
            val session = session()
            val store = ViewModelStore()
            val factory = viewModelFactory { initializer { viewModel(session) } }
            ViewModelProvider.create(store, factory)[PaymentViewModel::class]
            runCurrent()

            store.clear()
            runCurrent()

            assertEquals(1, terminal.cancelCalls)
            advanceTimeBy(CARD_PAYMENT_TIMEOUT_SECONDS * 1000L + 1)
            assertEquals("countdown job must not survive onCleared", 1, terminal.cancelCalls)
        }
}
