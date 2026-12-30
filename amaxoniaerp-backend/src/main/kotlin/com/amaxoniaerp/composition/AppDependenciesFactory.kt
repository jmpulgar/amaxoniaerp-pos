package com.amaxoniaerp.composition

import com.amaxoniaerp.core.database.DatabaseManager
import com.amaxoniaerp.features.auth.domain.AuthService
import com.amaxoniaerp.features.caja.application.CajaSessionWorkflow
import com.amaxoniaerp.features.caja.data.CajaRepository
import com.amaxoniaerp.features.caja.data.ExposedCajaSessionStore
import com.amaxoniaerp.features.clients.application.ClientLookupService
import com.amaxoniaerp.features.companies.domain.CompanyService
import com.amaxoniaerp.features.electronicinvoice.application.ElectronicInvoiceProcessorFactory
import com.amaxoniaerp.features.electronicinvoice.pac.thefactory.TheFactoryHkaRucSoapClient
import com.amaxoniaerp.features.kiosk.application.KioskFiscalService
import com.amaxoniaerp.features.kiosk.application.KioskService
import com.amaxoniaerp.features.kiosk.application.KioskYappyService
import com.amaxoniaerp.features.kiosk.application.PlaceKioskOrderService
import com.amaxoniaerp.features.kiosk.application.UnlockRateLimiter
import com.amaxoniaerp.features.kiosk.application.YappySessionManager
import com.amaxoniaerp.features.kiosk.application.dispatch.KioskPostSale
import com.amaxoniaerp.features.kiosk.data.KioskCajaRepository
import com.amaxoniaerp.features.kiosk.data.KioskCardTerminalRepository
import com.amaxoniaerp.features.kiosk.data.KioskCatalogRepository
import com.amaxoniaerp.features.kiosk.data.KioskChargeStore
import com.amaxoniaerp.features.kiosk.data.KioskComboRepository
import com.amaxoniaerp.features.kiosk.data.KioskConfigRepository
import com.amaxoniaerp.features.kiosk.data.KioskOrderRepository
import com.amaxoniaerp.features.kiosk.data.KioskSchemaInspector
import com.amaxoniaerp.features.kiosk.data.KioskSettingsRepository
import com.amaxoniaerp.features.kiosk.data.KioskYappyConfigRepository
import com.amaxoniaerp.features.kiosk.data.fiscal.FlowFiscalClient
import com.amaxoniaerp.features.kiosk.data.fiscal.KioskFiscalRepository
import com.amaxoniaerp.features.kiosk.data.yappy.YappyClient
import com.amaxoniaerp.features.kiosk.domain.fiscal.FlowFiscalGateway
import com.amaxoniaerp.features.kiosk.domain.yappy.YappyGateway
import com.amaxoniaerp.features.kiosk.domain.yappy.YappyQrType
import com.amaxoniaerp.features.mesas.data.CuentaMesaRepository
import com.amaxoniaerp.features.mesas.data.PedidoMesaRepository
import com.amaxoniaerp.features.mesas.data.SesionMesaRepository
import com.amaxoniaerp.features.posventa.application.InvoiceMailer
import com.amaxoniaerp.features.posventa.data.FlowPostSaleClient
import com.amaxoniaerp.features.posventa.data.PostSaleTicketRepository
import com.amaxoniaerp.features.posventa.domain.PostSaleGateway
import com.amaxoniaerp.features.sales.application.ProcessSaleUseCase
import com.amaxoniaerp.features.sales.data.ProcessSaleTransactionalRepository
import com.amaxoniaerp.loadConfigValue
import com.amaxoniaerp.loadDotEnv
import com.amaxoniaerp.loadJwtConfig
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * Construye el grafo completo de dependencias con constructor DI manual. El
 * `HttpClient` de FE se cierra al detener la aplicación.
 */
fun buildAppDependencies(application: Application): AppDependencies {
    val jwtConfig = application.loadJwtConfig()
    val dotenv = loadDotEnv()
    val dataBasePath = application.loadConfigValue("DATA_BASE_PATH", "assets.dataBasePath", dotenv)

    // Servicios inicializados sin DB fija (se resuelve dinámicamente)
    val auth = AuthDependencies(AuthService(jwtConfig), CompanyService(jwtConfig))

    val repositories = Repositories()
    val caja = buildCajaDependencies()
    val feHttpClient = buildFeHttpClient()
    application.environment.monitor.subscribe(ApplicationStopped) { feHttpClient.close() }
    val feDependencies = buildElectronicInvoiceDependencies(feHttpClient)
    val creditNoteDependencies = buildCreditNoteDependencies(feDependencies, dataBasePath)
    val mesas = buildMesasDependencies(feDependencies.feFactory)
    val yappyHttpClient = buildPrivateHttpClient()
    application.environment.monitor.subscribe(ApplicationStopped) { yappyHttpClient.close() }
    // Respaldo del tipo de QR Yappy: el valor por empresa sale de parametros_generales.yappy_tipo_qr
    // (columna opcional); si no existe o está vacío se usa YAPPY_QR_TYPE y, por último, DYN.
    val yappyQrType = YappyQrType.fromConfig(application.loadConfigValue("YAPPY_QR_TYPE", "yappy.qrType", dotenv))
    val flowHttpClient = buildPrivateHttpClient()
    application.environment.monitor.subscribe(ApplicationStopped) { flowHttpClient.close() }
    val flowBaseUrl = application.loadConfigValue("FLOW_BASE_URL", "flow.baseUrl", dotenv).orEmpty()
    val postSaleScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    application.environment.monitor.subscribe(ApplicationStopped) { postSaleScope.cancel() }
    val postSale = PostSaleDependencies(FlowPostSaleClient(flowHttpClient, flowBaseUrl), postSaleScope)
    val kiosk =
        buildKioskDependencies(
            cajaRepository = caja.cajaRepository,
            cajaSession = caja.cajaSession,
            processSaleUseCase = mesas.processSaleUseCase,
            yappyGateway = YappyClient(yappyHttpClient),
            yappyQrType = yappyQrType,
            flowFiscalGateway = FlowFiscalClient(flowHttpClient, flowBaseUrl),
            postSale = postSale,
        )
    val clients =
        ClientDependencies(
            ClientLookupService(repositories.clientsRepository, TheFactoryHkaRucSoapClient(feHttpClient)),
        )
    val routingConfig =
        RoutingConfig(
            dataBasePath = dataBasePath,
            assetsBaseUrls = resolveAssetsBaseUrls(application, dotenv),
        )

    return AppDependencies(
        auth = auth,
        repositories = repositories,
        caja = caja,
        mesas = mesas,
        fiscal = FiscalDependencies(feDependencies, creditNoteDependencies),
        kiosk = kiosk,
        clients = clients,
        invoiceMailer = postSale.mailer,
        routingConfig = routingConfig,
    )
}

/** Lo que Flow hace después de una venta (comandas y correo), compartido por el POS y el kiosco. */
private class PostSaleDependencies(
    val gateway: PostSaleGateway,
    val scope: CoroutineScope,
) {
    val tickets = PostSaleTicketRepository()
    val mailer = InvoiceMailer(tickets, gateway, scope)
}

private fun buildCajaDependencies(): CajaDependencies =
    CajaDependencies(
        cajaRepository = CajaRepository(),
        cajaSession = CajaSessionWorkflow(ExposedCajaSessionStore()),
    )

private fun buildMesasDependencies(feFactory: ElectronicInvoiceProcessorFactory): MesasDependencies {
    // PedidoMesaRepository se inicializa primero: SesionMesaRepository lo usa como
    // lookup de operaciones para decidir si la sesión se puede cerrar/cancelar.
    val pedidoMesaRepository = PedidoMesaRepository()
    val sesionMesaRepository = SesionMesaRepository(pedidoMesaRepository::tieneOperaciones)
    // CuentaMesaRepository depende de ambos: sesion (para transiciones ABIERTA ->
    // CUENTA_SOLICITADA -> CERRADA_PAGADA) y pedidos (para saldos facturables).
    val cuentaMesaRepository = CuentaMesaRepository()
    val processSaleUseCase =
        ProcessSaleUseCase(ProcessSaleTransactionalRepository(cuentaMesaRepository), feFactory)
    return MesasDependencies(pedidoMesaRepository, sesionMesaRepository, cuentaMesaRepository, processSaleUseCase)
}

private fun buildKioskDependencies(
    cajaRepository: CajaRepository,
    cajaSession: CajaSessionWorkflow,
    processSaleUseCase: ProcessSaleUseCase,
    yappyGateway: YappyGateway,
    yappyQrType: YappyQrType,
    flowFiscalGateway: FlowFiscalGateway,
    postSale: PostSaleDependencies,
): KioskDependencies {
    val databaseResolver = { countryCode: String, companyDb: String -> DatabaseManager.connectToCompanyDb(countryCode, companyDb) }
    // Un solo inspector de esquema: cachea por empresa qué tablas/columnas opcionales existen.
    val schemaInspector = KioskSchemaInspector()
    val settingsRepository = KioskSettingsRepository(schemaInspector)
    val comboRepository = KioskComboRepository(schemaInspector)
    val kioskOrderRepository = KioskOrderRepository(comboRepository, KioskChargeStore(schemaInspector))
    val kioskYappyService =
        KioskYappyService(
            kioskOrderRepository = kioskOrderRepository,
            yappyConfigRepository = KioskYappyConfigRepository(),
            yappyGateway = yappyGateway,
            sessionManager = YappySessionManager(yappyGateway),
            defaultQrType = yappyQrType,
        )
    val fiscalRepository = KioskFiscalRepository(schemaInspector)
    val kioskPostSale =
        KioskPostSale(postSale.tickets, postSale.gateway, postSale.mailer, fiscalRepository, postSale.scope)
    val placeKioskOrderService =
        PlaceKioskOrderService(
            kioskOrderRepository = kioskOrderRepository,
            cajaSessionWorkflow = cajaSession,
            processSaleUseCase = processSaleUseCase,
            postSale = kioskPostSale,
            yappyPaymentVerifier = kioskYappyService,
            kioskSettingsRepository = settingsRepository,
            cardTerminalRepository = KioskCardTerminalRepository(schemaInspector),
        )
    val kioskService =
        KioskService(
            unlockRateLimiter = UnlockRateLimiter(),
            databaseResolver = databaseResolver,
            schemaInspector = schemaInspector,
            kioskSettingsRepository = settingsRepository,
            kioskConfigRepository = KioskConfigRepository(settingsRepository),
            kioskCatalogRepository = KioskCatalogRepository(comboRepository, schemaInspector),
            kioskOrderRepository = kioskOrderRepository,
            placeKioskOrderService = placeKioskOrderService,
            kioskYappyService = kioskYappyService,
            kioskCajaRepository = KioskCajaRepository(cajaRepository),
        )
    val kioskFiscalService =
        KioskFiscalService(
            databaseResolver = databaseResolver,
            orderRepository = kioskOrderRepository,
            fiscalRepository = fiscalRepository,
            flow = flowFiscalGateway,
            postSale = kioskPostSale,
        )
    return KioskDependencies(kioskService, kioskFiscalService)
}

/**
 * Cliente HTTP para servicios que reciben secretos (Yappy, boletos fiscales de Flow): timeouts de
 * 15 s y sin plugin de logging para que claves, tokens y boletos nunca lleguen a los logs.
 */
private fun buildPrivateHttpClient(): HttpClient =
    HttpClient(CIO) {
        install(HttpTimeout) {
            requestTimeoutMillis = PRIVATE_HTTP_TIMEOUT_MS
            connectTimeoutMillis = PRIVATE_HTTP_TIMEOUT_MS
            socketTimeoutMillis = PRIVATE_HTTP_TIMEOUT_MS
        }
    }

private const val PRIVATE_HTTP_TIMEOUT_MS = 15_000L

private fun resolveAssetsBaseUrls(
    application: Application,
    dotenv: Map<String, String>,
): MutableMap<String, String> {
    val genericAssetsUrl = application.loadConfigValue("ASSETS_BASE_URL", "assets.baseUrl", dotenv)
    val veAssetsUrl =
        application.loadConfigValue("ASSETS_BASE_URL_VE", "assets.baseUrlVE", dotenv) ?: genericAssetsUrl
    val paAssetsUrl =
        application.loadConfigValue("ASSETS_BASE_URL_PA", "assets.baseUrlPA", dotenv) ?: genericAssetsUrl
    val assetsBaseUrls = mutableMapOf<String, String>()
    if (!veAssetsUrl.isNullOrBlank()) assetsBaseUrls["VE"] = veAssetsUrl.trimEnd('/')
    if (!paAssetsUrl.isNullOrBlank()) assetsBaseUrls["PA"] = paAssetsUrl.trimEnd('/')
    return assetsBaseUrls
}
