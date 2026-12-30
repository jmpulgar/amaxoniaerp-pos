package com.amaxonia.kiosk.di

import android.content.Context
import android.util.Log
import com.amaxonia.kiosk.core.media.KioskMediaPreloader
import com.amaxonia.kiosk.core.network.KioskApiClient
import com.amaxonia.kiosk.core.network.KioskCatalogResponse
import com.amaxonia.kiosk.core.network.KioskConfigResponse
import com.amaxonia.kiosk.core.network.KioskHttpClientFactory
import com.amaxonia.kiosk.core.network.KioskTokenStorage
import com.amaxonia.kiosk.core.network.NetworkResult
import com.amaxonia.kiosk.data.config.KioskConfigRepository
import com.amaxonia.kiosk.data.db.KioskDatabase
import com.amaxonia.kiosk.data.db.PendingPaymentDao
import com.amaxonia.kiosk.domain.cart.OrderGraph
import com.amaxonia.kiosk.domain.checkout.CheckoutOrderUseCase
import com.amaxonia.kiosk.domain.checkout.CheckoutSession
import com.amaxonia.kiosk.domain.checkout.PaymentReviewUseCase
import com.amaxonia.kiosk.domain.checkout.QuoteOrderUseCase
import com.amaxonia.kiosk.domain.checkout.YappyCheckoutUseCase
import com.amaxonia.kiosk.domain.fiscal.FiscalInvoiceSession
import com.amaxonia.kiosk.domain.fiscal.FiscalInvoiceUseCase
import com.amaxonia.kiosk.domain.flow.CheckoutFlowPolicy
import com.amaxonia.kiosk.domain.payment.ConfigurablePaymentTerminal
import com.amaxonia.kiosk.domain.payment.PaymentMethod
import com.amaxonia.kiosk.domain.payment.PaymentTerminal
import com.amaxonia.kiosk.domain.session.SessionResetter
import com.amaxonia.kiosk.hardware.fiscal.PnpHttpLink
import com.amaxonia.kiosk.hardware.kitchen.KitchenTicketPrinter
import com.amaxonia.kiosk.hardware.locktask.LockTaskController
import com.amaxonia.kiosk.hardware.printer.KioskPrinter
import com.amaxonia.kiosk.hardware.printer.SunmiPrinterManager
import com.amaxonia.kiosk.hardware.terminal.SimulatedPaymentTerminal
import com.amaxonia.kiosk.hardware.terminal.SunmiVePaymentTerminal
import com.amaxonia.kiosk.ui.accessibility.AccessibilityManager
import com.amaxonia.kiosk.ui.idle.IdleTimerManager
import com.amaxonia.kiosk.ui.payment.CompletedOrderInfo
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import java.io.File

private const val TAG = "AppGraph"
private const val DEFAULT_DISPATCH = "RETIRO_MOSTRADOR"
private const val CONFIG_REFRESH_MS = 10 * 60 * 1000L

/** Composition root (ADR-001): every dependency of the kiosk is built here, by hand. */
class AppGraph(
    val context: Context,
    val tokenStorage: KioskTokenStorage = KioskTokenStorage(context),
) {
    /** Application-lifetime scope for work that must outlive any screen (outbox sync, payment cleanup). */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val httpClient: HttpClient = KioskHttpClientFactory.create(tokenStorage)
    val apiClient: KioskApiClient = KioskApiClient(httpClient, tokenStorage)

    /** Downloads banners and catalog photos ahead of time (seamless attract loop, instant menu). */
    val mediaPreloader: KioskMediaPreloader = KioskMediaPreloader(context, appScope)
    val configRepository: KioskConfigRepository =
        KioskConfigRepository(
            apiClient = apiClient,
            tokenStorage = tokenStorage,
            cacheFile = File(context.filesDir, "kiosk_config.json"),
            onConfigLoaded = { mediaPreloader.preloadBanners(it.media) },
        )

    /** Company kiosk config (payment methods, dispatch, dining modes…); null until first loaded. */
    val config: StateFlow<KioskConfigResponse?> get() = configRepository.config

    val orderGraph: OrderGraph = OrderGraph()
    val catalogState: MutableStateFlow<KioskCatalogResponse?> = MutableStateFlow(null)
    val completedOrderState: MutableStateFlow<CompletedOrderInfo?> = MutableStateFlow(null)
    val database: KioskDatabase = KioskDatabase.build(context)
    val pendingPaymentDao: PendingPaymentDao = database.pendingPaymentDao()

    /** Answers chosen on screen when the caja has the simulator selected. */
    val simulatedTerminal: SimulatedPaymentTerminal = SimulatedPaymentTerminal()
    private val terminalHttpClient: HttpClient by lazy { SunmiVePaymentTerminal.createHttpClient() }

    /** Card terminal of the caja (each country registers its own driver), else the one of the build flavor. */
    val paymentTerminal: PaymentTerminal =
        ConfigurablePaymentTerminal(
            fallback = FlavorModule.paymentTerminal(),
            drivers =
                mapOf(
                    SunmiVePaymentTerminal.DRIVER to { terminal -> SunmiVePaymentTerminal(terminalHttpClient, terminal) },
                    SimulatedPaymentTerminal.DRIVER to { simulatedTerminal },
                ),
            config = { config.value?.cardTerminal },
        )
    val printer: KioskPrinter = SunmiPrinterManager(context, appScope)

    /** Each fiscal printer protocol registers its link; Flow decides which one every caja uses. */
    val fiscalInvoiceUseCase: FiscalInvoiceUseCase =
        FiscalInvoiceUseCase(
            apiClient = apiClient,
            dao = database.fiscalPrintDao(),
            links = mapOf(PnpHttpLink.PROTOCOL to PnpHttpLink()),
        )
    val fiscalInvoiceSession: FiscalInvoiceSession = FiscalInvoiceSession(fiscalInvoiceUseCase, appScope, ::hasFiscalPrinter)
    private val kitchenTicketPrinter = KitchenTicketPrinter(appScope)
    val checkoutUseCase: CheckoutOrderUseCase =
        CheckoutOrderUseCase(
            apiClient = apiClient,
            paymentTerminal = paymentTerminal,
            pendingPaymentDao = pendingPaymentDao,
            onLateRegistration = fiscalInvoiceSession::printLater,
            onRegistered = { kitchenTicketPrinter.print(it.kitchenTickets) },
        )
    val paymentReviewUseCase: PaymentReviewUseCase = PaymentReviewUseCase(apiClient, pendingPaymentDao, checkoutUseCase)
    val yappyCheckoutUseCase: YappyCheckoutUseCase = YappyCheckoutUseCase(apiClient, checkoutUseCase)
    val checkoutSession: CheckoutSession = CheckoutSession(paymentTerminal, yappyCheckoutUseCase, appScope)
    val quoteOrderUseCase: QuoteOrderUseCase = QuoteOrderUseCase(checkoutUseCase, checkoutSession)
    val accessibilityManager: AccessibilityManager = AccessibilityManager()
    val idleTimerManager: IdleTimerManager = IdleTimerManager()
    val lockTaskController: LockTaskController = LockTaskController(context)

    private val sessionResetter =
        SessionResetter(
            orderGraph = orderGraph,
            completedOrderState = completedOrderState,
            checkoutSession = checkoutSession,
            accessibilityManager = accessibilityManager,
            idleTimerManager = idleTimerManager,
            onSessionEnded = ::syncPendingPayments,
        )

    /** Dispatch mode of the company (RETIRO_MOSTRADOR / IMPRESORA_COCINA / MESAS). */
    val dispatch: String
        get() = config.value?.dispatch ?: DEFAULT_DISPATCH

    fun hasFiscalPrinter(): Boolean = config.value?.fiscalPrinter == true

    val availablePaymentMethods: List<PaymentMethod>
        get() = CheckoutFlowPolicy.availablePaymentMethods(config.value, paymentTerminal.isAvailable)

    /** Startup work kept off the main thread: open the encrypted store and retry unsynced payments. */
    fun start() {
        appScope.launch(Dispatchers.IO) {
            tokenStorage.warmUp()
            paymentReviewUseCase.recoverInterruptedCharges()
            syncPendingPayments()
        }
        appScope.launch(Dispatchers.IO) { keepConfigFresh() }
        config
            .filterNotNull()
            .onEach {
                orderGraph.setCurrencyConfig(it.currency)
                orderGraph.setPriceDecimals(it.decimalesPrecio)
                // While the attract loop runs, have the menu ready before the customer taps "start".
                prefetchCatalog()
            }.launchIn(appScope)
        catalogState
            .filterNotNull()
            .onEach { mediaPreloader.preloadCatalog(it) }
            .launchIn(appScope)
    }

    /**
     * A kiosk can stay on the attract loop for hours: picks up the day's exchange rate and a terminal
     * changed in Flow. Never while a customer is ordering, so prices do not move under their hands.
     */
    private suspend fun keepConfigFresh() {
        while (true) {
            delay(CONFIG_REFRESH_MS)
            if (config.value != null && orderGraph.lines.value.isEmpty()) configRepository.refresh()
        }
    }

    /** Clears everything tied to the current customer. Every path back to Attract goes through here. */
    fun resetSession() {
        fiscalInvoiceSession.reset()
        sessionResetter.resetSession()
    }

    /** "Cambiar caja" / caja rejected: forget the caja and everything cached for it. */
    fun changeCaja() {
        tokenStorage.clearCaja()
        forgetKioskData()
    }

    /** "Cerrar sesión": drop the session (server URL, country and prefix are kept). */
    fun logout() {
        tokenStorage.clearSession()
        forgetKioskData()
    }

    /** In-memory data of the previous company/caja (also used after the API already cleared storage). */
    fun forgetKioskData() {
        resetSession()
        configRepository.clear()
        catalogState.value = null
    }

    /** Loads the catalog in the background when none is held yet (the menu then opens instantly). */
    private fun prefetchCatalog() {
        if (catalogState.value != null) return
        appScope.launch(Dispatchers.IO) {
            val result = apiClient.getCatalog()
            if (result is NetworkResult.Success && catalogState.value == null && config.value != null) {
                catalogState.value = result.data
            }
        }
    }

    /** Retries paid-but-unregistered orders from the Room outbox and fiscal invoices left half done. */
    fun syncPendingPayments() {
        appScope.launch(Dispatchers.IO) {
            runCatching {
                paymentReviewUseCase.reportToServer()
                checkoutUseCase.syncPendingPayments()
            }
                .onSuccess { results ->
                    if (results.isNotEmpty()) {
                        Log.i(TAG, "Outbox sync: ${results.count { it.success }}/${results.size} registered")
                    }
                }.onFailure { Log.e(TAG, "Outbox sync failed: ${it.message}", it) }
        }
        appScope.launch(Dispatchers.IO) {
            runCatching { fiscalInvoiceUseCase.settle() }.onFailure { Log.e(TAG, "Fiscal settle failed: ${it.message}", it) }
        }
    }
}
