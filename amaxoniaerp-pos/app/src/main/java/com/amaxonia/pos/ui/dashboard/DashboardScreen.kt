package com.amaxonia.pos.ui.dashboard

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.AnimatedVisibility
import com.amaxonia.pos.ui.common.components.pressScale
import androidx.compose.material3.ripple
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.amaxonia.pos.ui.dashboard.scanner.BarcodeScannerDialog
import com.amaxonia.pos.ui.dashboard.scanner.ScannerCartSummary
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.automirrored.filled.AssignmentReturn
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.TableRestaurant
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PointOfSale
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkInfo
import com.amaxonia.pos.R
import com.amaxonia.pos.composition.AppGraph
import com.amaxonia.pos.core.logging.SafeLog
import com.amaxonia.pos.domain.model.caja.Caja
import com.amaxonia.pos.domain.model.caja.CajaSessionStatus
import com.amaxonia.pos.ui.common.SellerSelectorBottomSheet
import com.amaxonia.pos.ui.common.components.AdaptiveAmountText
import com.amaxonia.pos.ui.common.components.PosGradientButton
import com.amaxonia.pos.ui.common.components.PosMoneyInput
import com.amaxonia.pos.ui.common.components.QuantityStepper
import com.amaxonia.pos.ui.common.injectedViewModel
import com.amaxonia.pos.ui.common.shortName
import com.amaxonia.pos.ui.theme.ConfirmedContainer
import com.amaxonia.pos.ui.theme.ConfirmedContent
import com.amaxonia.pos.ui.theme.cartBrandGradient
import com.amaxonia.pos.ui.theme.InfoBlue
import com.amaxonia.pos.ui.theme.NeutralGray
import com.amaxonia.pos.ui.theme.OfflineRed
import com.amaxonia.pos.ui.theme.OnlineGreen
import com.amaxonia.pos.ui.theme.PendingContainer
import com.amaxonia.pos.ui.theme.PendingContent
import com.amaxonia.pos.ui.theme.PosExtraShapes
import com.amaxonia.pos.ui.theme.PosPalette
import com.amaxonia.pos.ui.theme.SuccessGreen
import com.amaxonia.pos.ui.theme.WarningOrange
import kotlinx.coroutines.launch

private const val DASHBOARD_LOG_TAG = "DashboardScreen"

/** Ítems que faltan por debajo del último visible para disparar la carga de más productos. */
private const val PREFETCH_THRESHOLD_ITEMS = 6

/** Máximo de dígitos aceptados al escribir una cantidad manual. */
private const val MAX_QUANTITY_DIGITS = 5

@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
// Raíz Compose conserva navegación y estado local; dividirla alteraría alcance de remember/effects.
@Suppress("LongParameterList", "LongMethod", "CyclomaticComplexMethod")
fun DashboardScreen(
    viewModel: DashboardViewModel =
        injectedViewModel {
            AppGraph.dashboard.dashboardViewModel()
        },
    onLogout: () -> Unit,
    onNavigateToClients: () -> Unit,
    onNavigateToProducts: () -> Unit,
    onNavigateToHistory: () -> Unit,
    onNavigateToCreditNotes: () -> Unit,
    onNavigateToReports: () -> Unit,
    onNavigateToPrinterSettings: () -> Unit,
    onNavigateToOfflineSettings: () -> Unit = {},
    onNavigateToCart: () -> Unit,
    onStartNewOrder: () -> Unit,
    onNavigateToCierreCaja: () -> Unit = {},
    onNavigateToDraftInvoices: () -> Unit = {},
    onNavigateToPedidos: () -> Unit = {},
    onNavigateToCobranza: () -> Unit = {},
    onNavigateToAreasMesas: () -> Unit = {},
    onNavigateToComanda: (areaId: Int, mesaId: Int, sesionId: Int) -> Unit = { _, _, _ -> },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val selectedTable by AppGraph.mesas.selectedTableHolder.selectedTable
        .collectAsStateWithLifecycle()
    val sesionMesaId by AppGraph.mesas.sesionMesaIdState.collectAsStateWithLifecycle()
    val currentOnNavigateToCart by rememberUpdatedState(onNavigateToCart)
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                DashboardUiEffect.NavigateToCart -> currentOnNavigateToCart()
            }
        }
    }
    // Abre el diálogo de apertura cuando se solicita desde otra pantalla
    // (p. ej. "Aperturar nueva caja" tras el cierre).
    val pendingApertura by AppGraph.dashboard.pendingAperturaRequest.collectAsStateWithLifecycle()
    LaunchedEffect(pendingApertura) {
        if (pendingApertura) {
            viewModel.onAction(DashboardCajaUiAction.RequestAperturaActive)
            AppGraph.dashboard.consumeAperturaRequest()
        }
    }
    // Abre el selector de caja cuando otra pantalla lo solicita (p. ej. "Áreas y mesas" sin caja).
    val pendingCajaSelector by AppGraph.dashboard.pendingCajaSelectorRequest.collectAsStateWithLifecycle()
    LaunchedEffect(pendingCajaSelector) {
        if (pendingCajaSelector) {
            viewModel.onAction(DashboardCajaUiAction.Fetch(forceShowSelector = true))
            AppGraph.dashboard.consumeCajaSelectorRequest()
        }
    }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    var showSellerSheet by remember { mutableStateOf(false) }
    val productGridState = rememberLazyGridState()
    val productListState = rememberLazyListState()
    val isOnline by AppGraph.networkMonitor.isOnlineFlow.collectAsStateWithLifecycle(
        initialValue = AppGraph.networkMonitor.isOnline(),
    )
    val manualSyncInfos by AppGraph.sync.manualSyncWorkInfos(context).observeAsState(emptyList())
    val isSyncRunning =
        isOnline && manualSyncInfos.any { info ->
            info.state == WorkInfo.State.RUNNING
        }

    val snackbarHostStateForPermission = remember { SnackbarHostState() }
    var showScanner by remember { mutableStateOf(false) }
    val cameraPermissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                showScanner = true
            } else {
                scope.launch {
                    val result =
                        snackbarHostStateForPermission.showSnackbar(
                            message = "Se necesita permiso de cámara para escanear códigos",
                            actionLabel = "Ajustes",
                            duration = SnackbarDuration.Long,
                        )
                    if (result == SnackbarResult.ActionPerformed) {
                        context.startActivity(
                            Intent(
                                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null),
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                }
            }
        }
    val openScanner = {
        val granted =
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        if (granted) showScanner = true else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }
    // Productos con opciones/promoción o caja sin abrir necesitan su hoja: se cierra el escáner.
    val scannerBlocked =
        state.productOptionsProduct != null || state.showPromotionChoice ||
            state.quantityPickerProduct != null || state.showCajaSelector || state.showAperturaPrompt
    LaunchedEffect(scannerBlocked) {
        if (scannerBlocked) showScanner = false
    }
    if (showScanner) {
        BarcodeScannerDialog(
            feedback = state.scanFeedback,
            isResolving = state.isScanningBarcode,
            cart = ScannerCartSummary(itemCount = state.cartItemCount, total = state.cartTotal),
            onCodeScanned = { code -> viewModel.onAction(DashboardSaleUiAction.ScanBarcode(code)) },
            onDismiss = { showScanner = false },
        )
    }

    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val searchFocusRequester = remember { FocusRequester() }

    LaunchedEffect(state.isSearchOpen) {
        if (state.isSearchOpen) {
            withFrameNanos { }
            searchFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    DisposableEffect(Unit) {
        SafeLog.d(DASHBOARD_LOG_TAG, "Dashboard composed")
        onDispose {
            SafeLog.d(DASHBOARD_LOG_TAG, "Dashboard disposed")
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var isFirstResume by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    if (!isFirstResume) {
                        viewModel.onAction(DashboardCatalogUiAction.RefreshCatalog)
                    }
                    isFirstResume = false
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val productsToShow: List<DashboardProduct> = if (state.bottomSelected == 1) state.bestSellers else state.products

    val gridReachedBottom by remember {
        derivedStateOf {
            val lastVisible =
                productGridState.layoutInfo.visibleItemsInfo
                    .lastOrNull()
                    ?.index ?: return@derivedStateOf false
            lastVisible >= productGridState.layoutInfo.totalItemsCount - PREFETCH_THRESHOLD_ITEMS
        }
    }

    val listReachedBottom by remember {
        derivedStateOf {
            val lastVisible =
                productListState.layoutInfo.visibleItemsInfo
                    .lastOrNull()
                    ?.index ?: return@derivedStateOf false
            lastVisible >= productListState.layoutInfo.totalItemsCount - PREFETCH_THRESHOLD_ITEMS
        }
    }

    LaunchedEffect(gridReachedBottom, listReachedBottom, state.viewMode, state.bottomSelected) {
        if (state.bottomSelected == 0 && (gridReachedBottom || listReachedBottom)) {
            viewModel.onAction(DashboardCatalogUiAction.LoadMoreProducts)
        }
    }

    // --- Snackbar for auto-close notifications ---
    val snackbarHostState = snackbarHostStateForPermission
    LaunchedEffect(state.autoCloseMessage) {
        state.autoCloseMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Long)
            viewModel.onAction(DashboardCajaUiAction.DismissAutoCloseMessage)
        }
    }

    LaunchedEffect(state.promotionMessage) {
        val msg = state.promotionMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        viewModel.onAction(DashboardSaleUiAction.ClearPromotionMessage)
    }

    state.automaticCloseTicketOffer?.let { offer ->
        val canPrint = offer.payload != null
        AlertDialog(
            onDismissRequest = {
                if (!state.isPrintingAutomaticCloseTicket) {
                    viewModel.onAction(DashboardCajaUiAction.DismissAutomaticCloseTicket)
                }
            },
            title = { Text("Imprimir cierre de caja") },
            text = {
                Text(
                    offer.unavailableReason
                        ?: "La caja anterior se cerró automáticamente. ¿Deseas imprimir el ticket con el resumen del cierre?",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.onAction(DashboardCajaUiAction.PrintAutomaticCloseTicket) },
                    enabled = !state.isPrintingAutomaticCloseTicket,
                ) {
                    Text(
                        when {
                            state.isPrintingAutomaticCloseTicket -> "Imprimiendo…"
                            canPrint -> "Imprimir"
                            else -> "Entendido"
                        },
                    )
                }
            },
            dismissButton = {
                if (canPrint) {
                    TextButton(
                        onClick = { viewModel.onAction(DashboardCajaUiAction.DismissAutomaticCloseTicket) },
                        enabled = !state.isPrintingAutomaticCloseTicket,
                    ) {
                        Text("No imprimir")
                    }
                }
            },
        )
    }

    if (state.showAvisoCajaAnterior) {
        AlertDialog(
            onDismissRequest = { viewModel.onAction(DashboardCajaUiAction.DismissAvisoCajaAnterior) },
            shape = RoundedCornerShape(20.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            icon = {
                Box(
                    modifier =
                        Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(PendingContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = null,
                        tint = WarningOrange,
                        modifier = Modifier.size(28.dp),
                    )
                }
            },
            title = {
                Text(
                    text = "Caja de día anterior abierta",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "La caja actual está abierta desde el ${state.cajaFechaApertura ?: "un día anterior"}.",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Para registrar las ventas en la jornada correspondiente y mantener los reportes al día, realiza el cierre de la jornada previa de esta caja.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = { viewModel.onAction(DashboardCajaUiAction.DismissAvisoCajaAnterior) },
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = "Continuar",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Button(
                        onClick = {
                            viewModel.onAction(DashboardCajaUiAction.RenovarCajaDiaAnterior)
                        },
                        shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = PosPalette.FixedWhite,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Cerrar y abrir",
                            color = PosPalette.FixedWhite,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
        )
    }

    // --- CajaSelectorSheet (replaces old AlertDialog) ---
    if (state.showCajaSelector) {
        CajaSelectorSheet(
            cajas = state.availableCajas,
            isLoading = state.isLoadingCajas,
            errorMessage = state.error,
            canDismiss = state.hasActiveCaja,
            selectedCajaId = state.activeCajaId,
            actions =
                CajaSelectorActions(
                    onSelectCaja = { caja -> viewModel.onAction(DashboardCajaUiAction.SelectCaja(caja)) },
                    onReload = { viewModel.onAction(DashboardCajaUiAction.Fetch(forceShowSelector = true)) },
                    onDismiss = {
                        if (state.hasActiveCaja) {
                            viewModel.onAction(DashboardCajaUiAction.SetSelectorVisible(false))
                        }
                    },
                ),
        )
    }

    state.aperturaCandidate?.takeIf { state.showAperturaPrompt }?.let { caja ->
        AperturaCajaDialog(
            caja = caja,
            isLoading = state.isLoadingCajas,
            onConfirm = { amount -> viewModel.onAction(DashboardCajaUiAction.ConfirmApertura(caja, amount)) },
            onDismiss = { viewModel.onAction(DashboardCajaUiAction.DismissApertura) },
        )
    }

    if (showSellerSheet) {
        SellerSelectorBottomSheet(
            sellers = state.availableSellers,
            selectedSellerId = state.currentSeller?.id,
            onSelect = { seller -> viewModel.onAction(DashboardSaleUiAction.SelectSeller(seller.id)) },
            onDismiss = { showSellerSheet = false },
        )
    }

    state.quantityPickerProduct?.let { product ->
        ProductQuantitySheet(
            product = product,
            onConfirm = { quantity ->
                viewModel.onAction(DashboardSaleUiAction.ConfirmProductQuantity(product, quantity))
            },
            onDismiss = { viewModel.onAction(DashboardSaleUiAction.DismissQuantityPicker) },
        )
    }

    state.pendingPromotionProduct?.takeIf { state.showPromotionChoice }?.let { product ->
        PromotionChoiceSheet(
            product = product,
            promotions = state.promotionOptions,
            onAddIndividual = { quantity ->
                viewModel.onAction(DashboardSaleUiAction.AddProductIndividualFromPromotionChoice(quantity))
            },
            onAddPromotion = { promo, times ->
                viewModel.onAction(DashboardSaleUiAction.AddPromotionFromChoice(promo, times))
            },
            onDismiss = { viewModel.onAction(DashboardSaleUiAction.DismissPromotionChoice) },
        )
    }

    state.productOptionsProduct?.let { product ->
        ProductOptionsSheet(
            product = product,
            groups = state.productOptionsGroups,
            isLoading = state.isLoadingProductOptions,
            errorMessage = state.productOptionsError,
            onConfirm = { quantity, composition ->
                viewModel.onAction(
                    DashboardSaleUiAction.ConfirmProductOptions(
                        product = product,
                        quantity = quantity,
                        composition = composition,
                    ),
                )
            },
            onDismiss = { viewModel.onAction(DashboardSaleUiAction.DismissProductOptions) },
        )
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            val navigate: (() -> Unit) -> () -> Unit = { action ->
                {
                    scope.launch {
                        drawerState.close()
                        action()
                    }
                }
            }
            PosDrawerContent(
                sucursalName = state.sucursalNombre,
                cajaName = state.cajaPrincipalNombre,
                onChangeCaja = navigate { viewModel.onAction(DashboardCajaUiAction.Fetch(forceShowSelector = true)) },
                onLogout = onLogout,
                sections =
                    listOf(
                        DrawerSection(
                            title = "Ventas",
                            items =
                                listOf(
                                    DrawerEntry(Icons.Default.PointOfSale, "Punto de venta", isSelected = true) {
                                        scope.launch { drawerState.close() }
                                    },
                                    DrawerEntry(Icons.Default.TableRestaurant, "Áreas y mesas", onClick = navigate(onNavigateToAreasMesas)),
                                    DrawerEntry(
                                        Icons.AutoMirrored.Filled.ListAlt,
                                        "Crear pedido",
                                        onClick =
                                            navigate {
                                                viewModel.onAction(DashboardSaleUiAction.StartNewOrder)
                                                onStartNewOrder() // Navega a selección de cliente
                                            },
                                    ),
                                    DrawerEntry(
                                        Icons.AutoMirrored.Filled.Assignment,
                                        "Pedidos por facturar",
                                        onClick = navigate(onNavigateToPedidos),
                                    ),
                                    DrawerEntry(Icons.Default.Description, "Facturas pendientes", onClick = navigate(onNavigateToDraftInvoices)),
                                ),
                        ),
                        DrawerSection(
                            title = "Gestión",
                            items =
                                listOf(
                                    DrawerEntry(Icons.Default.People, "Clientes", onClick = navigate(onNavigateToClients)),
                                    DrawerEntry(Icons.Default.ShoppingBag, "Productos", onClick = navigate(onNavigateToProducts)),
                                    DrawerEntry(Icons.Default.Payments, "Cobranza", onClick = navigate(onNavigateToCobranza)),
                                    DrawerEntry(
                                        Icons.AutoMirrored.Filled.ReceiptLong,
                                        "Historial de transacciones",
                                        onClick = navigate(onNavigateToHistory),
                                    ),
                                    DrawerEntry(
                                        Icons.AutoMirrored.Filled.AssignmentReturn,
                                        "Notas de crédito",
                                        onClick = navigate(onNavigateToCreditNotes),
                                    ),
                                    DrawerEntry(Icons.Default.BarChart, "Reportes", onClick = navigate(onNavigateToReports)),
                                ),
                        ),
                        DrawerSection(
                            title = "Caja y ajustes",
                            items =
                                listOf(
                                    DrawerEntry(Icons.Default.Lock, "Cerrar caja", onClick = navigate(onNavigateToCierreCaja)),
                                    DrawerEntry(Icons.Default.Settings, "Configuración POS", onClick = navigate(onNavigateToPrinterSettings)),
                                    DrawerEntry(Icons.Rounded.Tune, "Ajustes de visibilidad", onClick = navigate(onNavigateToOfflineSettings)),
                                    DrawerEntry(Icons.Default.Refresh, "Actualizar datos") {
                                        AppGraph.sync.enqueueManual(context)
                                        scope.launch { drawerState.close() }
                                    },
                                ),
                        ),
                    ),
            )
        },
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { snackbarData ->
                    val message = snackbarData.visuals.message
                    val isOnlineMessage = message.startsWith("Conexión restaurada")
                    val isOfflineMessage = message.startsWith("Sin conexión")
                    Snackbar(
                        snackbarData = snackbarData,
                        containerColor =
                            when {
                                isOnlineMessage -> OnlineGreen
                                isOfflineMessage -> OfflineRed
                                else -> MaterialTheme.colorScheme.inverseSurface
                            },
                        contentColor =
                            when {
                                isOnlineMessage || isOfflineMessage -> PosPalette.FixedWhite
                                else -> MaterialTheme.colorScheme.inverseOnSurface
                            },
                        actionColor = PosPalette.FixedWhite,
                        shape = MaterialTheme.shapes.medium,
                    )
                }
            },
            topBar = {
                TopAppBar(
                    title = {
                        if (state.isSearchOpen) {
                            TextField(
                                value = state.searchQuery,
                                onValueChange = { viewModel.onAction(DashboardCatalogUiAction.SetSearchQuery(it)) },
                                placeholder = { Text("Buscar…", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                                singleLine = true,
                                textStyle = TextStyle(fontSize = 16.sp, color = MaterialTheme.colorScheme.primary),
                                colors =
                                    TextFieldDefaults.colors(
                                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                                        focusedTextColor = MaterialTheme.colorScheme.primary,
                                        unfocusedTextColor = MaterialTheme.colorScheme.primary,
                                        cursorColor = MaterialTheme.colorScheme.primary,
                                        focusedIndicatorColor = PosPalette.Transparent,
                                        unfocusedIndicatorColor = PosPalette.Transparent,
                                    ),
                                shape = MaterialTheme.shapes.medium,
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .focusRequester(searchFocusRequester),
                            )
                        } else {
                            Text("Punto de venta", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                focusManager.clearFocus()
                                keyboardController?.hide()
                                scope.launch {
                                    // Same Throwable boundary as the original catch: defensive
                                    // last-resort guard around Compose drawer state transitions.
                                    runCatching {
                                        SafeLog.d(DASHBOARD_LOG_TAG, "Drawer requested")
                                        if (drawerState.isClosed) {
                                            // open() anima desde las anclas ya medidas; snapTo() podía dejar
                                            // el scrim visible con el panel fuera de pantalla (pantalla en blanco).
                                            drawerState.open()
                                            SafeLog.d(DASHBOARD_LOG_TAG, "Drawer opened")
                                        } else {
                                            SafeLog.d(DASHBOARD_LOG_TAG, "Drawer open request ignored")
                                        }
                                    }.onFailure { throwable ->
                                        SafeLog.e(DASHBOARD_LOG_TAG, "Unable to open drawer", throwable)
                                        runCatching { drawerState.close() }
                                    }
                                }
                            },
                        ) {
                            Icon(Icons.Default.Menu, contentDescription = "Menú", tint = MaterialTheme.colorScheme.primary)
                        }
                    },
                    actions = {
                        IconButton(onClick = {
                            if (state.isSearchOpen) {
                                focusManager.clearFocus()
                                keyboardController?.hide()
                            }
                            viewModel.onAction(DashboardCatalogUiAction.ToggleSearch)
                        }) {
                            Icon(
                                imageVector = if (state.isSearchOpen) Icons.Default.Close else Icons.Default.Search,
                                contentDescription = "Buscar",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        IconButton(onClick = {
                            focusManager.clearFocus()
                            keyboardController?.hide()
                            openScanner()
                        }) {
                            Icon(
                                Icons.Default.QrCodeScanner,
                                contentDescription = "Escanear código",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        IconButton(onClick = { viewModel.onAction(DashboardCatalogUiAction.ToggleViewMode) }) {
                            Icon(
                                imageVector =
                                    if (state.viewMode ==
                                        ProductViewMode.GRID
                                    ) {
                                        Icons.AutoMirrored.Filled.ViewList
                                    } else {
                                        Icons.Default.GridView
                                    },
                                contentDescription = "Cambiar vista",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
            },
            bottomBar = {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(bottom = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = PosExtraShapes.NavPill,
                        tonalElevation = 0.dp,
                        shadowElevation = 8.dp,
                        modifier =
                            Modifier
                                .padding(horizontal = 18.dp)
                                .height(58.dp)
                                .widthIn(max = 500.dp)
                                .fillMaxWidth(),
                    ) {
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            BottomPillItem(
                                selected = state.bottomSelected == 0,
                                onClick = { viewModel.onAction(DashboardCatalogUiAction.SetBottomSelected(0)) },
                                icon = Icons.Default.GridView,
                                label = "Catálogo",
                            )
                            BottomPillItem(
                                selected = state.bottomSelected == 1,
                                onClick = { viewModel.onAction(DashboardCatalogUiAction.SetBottomSelected(1)) },
                                icon = Icons.Default.StarBorder,
                                label = "Top ventas",
                            )
                            BottomPillItem(
                                selected = state.bottomSelected == 2,
                                onClick = { viewModel.onAction(DashboardCatalogUiAction.SetBottomSelected(2)) },
                                icon = Icons.Default.EditNote,
                                label = "Manual",
                            )
                        }
                    }
                }
            },
        ) { paddingValues ->
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(paddingValues),
            ) {
                if (isSyncRunning) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Sincronizando datos…",
                                style = TextStyle(fontSize = 12.sp, color = MaterialTheme.colorScheme.primary),
                            )
                        }
                    }
                }

                // Caja + filtros comparten una sola línea cuando la caja está abierta; los estados
                // que requieren acción (apertura/selección) ocupan el ancho completo.
                val cajaInlineWithFilters =
                    state.bottomSelected == 0 &&
                        state.cajaSession == CajaSessionStatus.ABIERTA &&
                        !state.isRenovandoCaja
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CajaStatusBanner(
                        session = state.cajaSession,
                        cajaName = state.cajaPrincipalNombre,
                        sucursalName = state.sucursalNombre,
                        almacenName = state.almacenNombre,
                        fechaApertura = state.cajaFechaApertura,
                        isDiaAnterior = state.isCajaDiaAnterior,
                        isRenovando = state.isRenovandoCaja,
                        onAperturar = { viewModel.onAction(DashboardCajaUiAction.RequestAperturaActive) },
                        onSeleccionar = { viewModel.onAction(DashboardCajaUiAction.Fetch(forceShowSelector = true)) },
                        onRenovar = { viewModel.onAction(DashboardCajaUiAction.RenovarCajaDiaAnterior) },
                        modifier = Modifier.weight(1f),
                    )
                    if (cajaInlineWithFilters) {
                        CatalogFilterButton(
                            activeFilterCount = state.activeFilterCount,
                            onClick = { viewModel.onAction(DashboardCatalogUiAction.SetFilterModalOpen(true)) },
                        )
                    }
                }

                val activeTable = selectedTable
                val activeSesion = sesionMesaId
                if (activeTable != null && activeSesion != null) {
                    MesaActiveOrderBanner(
                        mesaName = activeTable.mesa.displayName,
                        areaName = activeTable.area.displayName,
                        onReturnToComanda = {
                            onNavigateToComanda(activeTable.area.id, activeTable.mesa.id, activeSesion)
                        },
                    )
                }

                // --- Contenido Principal ---
                Box(modifier = Modifier.weight(1f)) {
                    if (state.bottomSelected == 2) {
                        // PESTAÑA 3: Entrada Manual
                        ManualEntryContent(
                            currentValue = state.manualEntryValue,
                            onKeyClick = { viewModel.onAction(DashboardSaleUiAction.ManualKey(it)) },
                            onClearClick = { viewModel.onAction(DashboardSaleUiAction.ManualClear) },
                            onBackspaceClick = { viewModel.onAction(DashboardSaleUiAction.ManualBackspace) },
                            onEnterClick = { viewModel.onAction(DashboardSaleUiAction.ManualSubmit) },
                        )
                    } else {
                        // PESTAÑAS 0 y 1: Grid o Lista de Productos
                        Column(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 16.dp),
                        ) {
                            val showFiltersInRow = state.bottomSelected == 0 && !cajaInlineWithFilters
                            if (state.bottomSelected == 1 || showFiltersInRow || state.allowChangeSeller) {
                                Row(
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(top = 4.dp, bottom = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (state.bottomSelected == 1) {
                                        Text(
                                            text = "Productos más vendidos",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f),
                                        )
                                    } else {
                                        Spacer(modifier = Modifier.weight(1f))
                                        if (showFiltersInRow) {
                                            CatalogFilterButton(
                                                activeFilterCount = state.activeFilterCount,
                                                onClick = { viewModel.onAction(DashboardCatalogUiAction.SetFilterModalOpen(true)) },
                                            )
                                        }
                                    }

                                    if (state.allowChangeSeller) {
                                        Surface(
                                            modifier =
                                                Modifier
                                                    .clickable { showSellerSheet = true },
                                            color = MaterialTheme.colorScheme.surface,
                                            shape = PosExtraShapes.Pill,
                                            shadowElevation = 1.dp,
                                        ) {
                                            Row(
                                                modifier =
                                                    Modifier
                                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, PosExtraShapes.Pill)
                                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Person,
                                                    contentDescription = "Vendedor",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                                Text(
                                                    text = state.currentSeller?.shortName() ?: "Vendedor",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.padding(start = 6.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (state.isLoading && state.bottomSelected == 0) {
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth().height(2.dp).padding(bottom = 4.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                )
                            } else {
                                Spacer(modifier = Modifier.height(4.dp))
                            }

                            if (state.isFilterModalOpen) {
                                ProductFilterModal(
                                    departments = state.departments,
                                    selectedDepartmentId = state.selectedDepartmentId,
                                    selectedItemType = state.selectedItemType,
                                    onDismissRequest = {
                                        viewModel.onAction(DashboardCatalogUiAction.SetFilterModalOpen(false))
                                    },
                                    onApplyFilters = { deptId, type ->
                                        viewModel.onAction(DashboardCatalogUiAction.ApplyFilters(deptId, type))
                                    },
                                    onClearFilters = {
                                        viewModel.onAction(DashboardCatalogUiAction.ClearFilters)
                                    },
                                )
                            }

                            Box(modifier = Modifier.weight(1f)) {
                                if (state.error != null && productsToShow.isEmpty()) {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text(
                                                text = state.error ?: "Error desconocido",
                                                color = MaterialTheme.colorScheme.error,
                                            )
                                            Spacer(modifier = Modifier.height(16.dp))
                                            Button(onClick = { viewModel.onAction(DashboardCatalogUiAction.Retry) }) {
                                                Text("Reintentar")
                                            }
                                        }
                                    }
                                } else if ((state.isInitialProductLoading || state.isInitialBestSellersLoading) &&
                                    productsToShow.isEmpty() && state.searchQuery.isBlank()
                                ) {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                                    }
                                } else if (productsToShow.isEmpty() && !state.isLoading && !state.isLoadingBestSellers) {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Icon(
                                                imageVector = Icons.Default.Search,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                                modifier = Modifier.size(48.dp),
                                            )
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Text(
                                                text =
                                                    if (state.searchQuery.isNotBlank()) {
                                                        "No se encontraron productos para \"${state.searchQuery}\""
                                                    } else {
                                                        "No hay productos disponibles"
                                                    },
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                } else {
                                    if (state.viewMode == ProductViewMode.GRID) {
                                        LazyVerticalGrid(
                                            state = productGridState,
                                            // 140dp: 2 columnas incluso en 320dp (densidad POS) sin
                                            // desbordar la fila de acciones de la tarjeta.
                                            columns = GridCells.Adaptive(minSize = 140.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(12.dp),
                                            contentPadding = PaddingValues(bottom = 120.dp),
                                        ) {
                                            items(productsToShow, key = { it.id }) { product ->
                                                ProductCard(
                                                    product = product,
                                                    onAddClick = {
                                                        viewModel.onAction(DashboardSaleUiAction.AddProduct(product))
                                                    },
                                                    onQuantityClick = {
                                                        viewModel.onAction(DashboardSaleUiAction.ShowQuantityPicker(product))
                                                    },
                                                )
                                            }
                                            if (state.isLoadingMore) {
                                                item(span = {
                                                    androidx.compose.foundation.lazy.grid
                                                        .GridItemSpan(maxLineSpan)
                                                }) {
                                                    Box(
                                                        modifier =
                                                            Modifier
                                                                .fillMaxWidth()
                                                                .padding(16.dp),
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        CircularProgressIndicator(
                                                            color = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(28.dp),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    } else {
                                        LazyColumn(
                                            state = productListState,
                                            verticalArrangement = Arrangement.spacedBy(12.dp),
                                            contentPadding = PaddingValues(bottom = 120.dp),
                                        ) {
                                            items(productsToShow, key = { it.id }) { product ->
                                                ProductListRow(
                                                    product = product,
                                                    onAddClick = {
                                                        viewModel.onAction(DashboardSaleUiAction.AddProduct(product))
                                                    },
                                                    onQuantityClick = {
                                                        viewModel.onAction(DashboardSaleUiAction.ShowQuantityPicker(product))
                                                    },
                                                )
                                            }
                                            if (state.isLoadingMore) {
                                                item {
                                                    Box(
                                                        modifier =
                                                            Modifier
                                                                .fillMaxWidth()
                                                                .padding(16.dp),
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        CircularProgressIndicator(
                                                            color = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(28.dp),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Botón flotante del carrito: entra deslizándose y da un pequeño "salto" en cada
                    // producto agregado, para confirmar la acción sin mirar el carrito.
                    val cartBump = remember { Animatable(1f) }
                    LaunchedEffect(state.cartItemCount) {
                        if (state.cartItemCount > 0) {
                            cartBump.animateTo(CART_BUMP_SCALE, tween(durationMillis = CART_BUMP_UP_MS))
                            cartBump.animateTo(
                                1f,
                                spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                            )
                        }
                    }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = state.cartItemCount > 0,
                        enter = slideInVertically { it } + fadeIn(),
                        exit = slideOutVertically { it } + fadeOut(),
                        modifier = Modifier.align(Alignment.BottomCenter),
                    ) {
                        PosGradientButton(
                            onClick = { viewModel.onAction(DashboardSaleUiAction.Checkout) },
                            modifier =
                                Modifier
                                    .graphicsLayer {
                                        scaleX = cartBump.value
                                        scaleY = cartBump.value
                                    }.padding(16.dp)
                                    .widthIn(max = 560.dp)
                                    .fillMaxWidth()
                                    .height(56.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f, fill = false),
                                ) {
                                    Icon(Icons.Default.ShoppingCart, null, tint = PosPalette.FixedWhite)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        if (state.cartItemCount == 1) "1 artículo" else "${state.cartItemCount} artículos",
                                        color = PosPalette.FixedWhite,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                // Total adaptive: montos grandes encogen sin recortarse en 320dp.
                                AdaptiveAmountText(
                                    text = "$${String.format(java.util.Locale.getDefault(), "%.2f", state.cartTotal)}",
                                    baseStyle = MaterialTheme.typography.titleMedium,
                                    color = PosPalette.FixedWhite,
                                    options =
                                        com.amaxonia.pos.ui.common.components.AdaptiveAmountOptions(
                                            fontWeight = FontWeight.Bold,
                                            minFontSizeSp = 13f,
                                            maxLines = 1,
                                        ),
                                )
                            }
                        }
                    }
                } // Fin Box Content
            } // Fin Column
        } // Fin Scaffold
    } // Fin ModalNavigationDrawer
} // <--- ESTA LLAVE FALTABA, CERRANDO LA FUNCION DashboardScreen

// AHORA ESTAS FUNCIONES ESTÁN FUERA, COMO DEBEN ESTAR

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProductQuantitySheet(
    product: DashboardProduct,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var quantityText by remember { mutableStateOf("1") }
    val quantity = quantityText.toIntOrNull() ?: 0
    val isValid = quantity >= 1

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Cantidad a agregar", fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
            Text(product.name, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)

            QuantityStepper(
                quantityText = quantityText,
                onQuantityTextChange = { quantityText = sanitizeQuantityInput(it) },
                onDecrease = { quantityText = ((quantityText.toIntOrNull() ?: 1) - 1).coerceAtLeast(1).toString() },
                onIncrease = { quantityText = ((quantityText.toIntOrNull() ?: 0) + 1).coerceAtLeast(1).toString() },
                onDone = { if (isValid) onConfirm(quantity) },
                isError = quantityText.isNotBlank() && !isValid,
                modifier = Modifier.fillMaxWidth(),
            )

            if (!isValid) {
                Text("La cantidad mínima es 1.", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Text("Cancelar")
                }
                Button(
                    onClick = { if (isValid) onConfirm(quantity) },
                    enabled = isValid,
                    modifier = Modifier.weight(1f).height(50.dp),
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Agregar")
                }
            }
        }
    }
}

@Composable
private fun BottomPillItem(
    selected: Boolean,
    onClick: () -> Unit,
    icon: ImageVector,
    label: String,
) {
    // Seleccionado: píldora sólida en el índigo principal de la marca; el cambio se anima.
    val primary = MaterialTheme.colorScheme.primary
    val bg by animateColorAsState(
        targetValue = if (selected) primary else PosPalette.Transparent,
        animationSpec = tween(durationMillis = PILL_ANIM_MS),
        label = "pillBg",
    )
    val tint by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(durationMillis = PILL_ANIM_MS),
        label = "pillTint",
    )
    val interactionSource = remember { MutableInteractionSource() }

    Surface(
        color = bg,
        shape = PosExtraShapes.Pill,
        modifier = Modifier.pressScale(interactionSource, pressedScale = PILL_PRESSED_SCALE),
    ) {
        Column(
            modifier =
                Modifier
                    .clickable(interactionSource = interactionSource, indication = ripple(), onClick = onClick)
                    .padding(horizontal = 18.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(24.dp))
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = tint,
                maxLines = 1,
            )
        }
    }
}

private const val PILL_ANIM_MS = 220
private const val CART_BUMP_SCALE = 1.04f
private const val CART_BUMP_UP_MS = 90
private const val PILL_PRESSED_SCALE = 0.92f

internal fun sanitizeQuantityInput(value: String): String =
    value
        .filter { it.isDigit() }
        .trimStart('0')
        .ifBlank { "" }
        .take(MAX_QUANTITY_DIGITS)

/**
 * Caja status banner with an urgency hierarchy: the happy path (ABIERTA) stays quiet and clean,
 * using soft rounded card styling aligned with the rest of the POS interface, while a caja needing
 * attention (PENDIENTE_APERTURA) or from a previous day is prominently styled.
 */
@Composable
private fun CajaStatusBanner(
    session: CajaSessionStatus,
    cajaName: String,
    sucursalName: String = "",
    almacenName: String = "",
    fechaApertura: String? = null,
    isDiaAnterior: Boolean = false,
    isRenovando: Boolean = false,
    onAperturar: () -> Unit,
    onSeleccionar: () -> Unit,
    onRenovar: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    when (session) {
        CajaSessionStatus.ABIERTA ->
            CajaStatusBannerOpen(
                modifier = modifier,
                cajaName = cajaName,
                sucursalName = sucursalName,
                almacenName = almacenName,
                fechaApertura = fechaApertura,
                isDiaAnterior = isDiaAnterior,
                isRenovando = isRenovando,
                onRenovar = onRenovar,
                onCambiarCaja = onSeleccionar,
            )
        CajaSessionStatus.PENDIENTE_APERTURA ->
            CajaStatusBannerAction(
                modifier = modifier,
                accent = WarningOrange,
                containerColor = PendingContainer,
                borderColor = WarningOrange.copy(alpha = 0.35f),
                icon = Icons.Rounded.Lock,
                title = "Caja cerrada · pendiente de apertura",
                subtitle = "Apertura $cajaName para poder facturar",
                actionLabel = "Aperturar",
                onAction = onAperturar,
            )
        CajaSessionStatus.SIN_CAJA ->
            CajaStatusBannerAction(
                modifier = modifier,
                accent = MaterialTheme.colorScheme.primary,
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                icon = Icons.Rounded.PointOfSale,
                title = "Sin caja seleccionada",
                subtitle = "Selecciona una caja para comenzar a vender",
                actionLabel = "Seleccionar",
                onAction = onSeleccionar,
            )
        CajaSessionStatus.VERIFICANDO ->
            CajaStatusBannerLoading(modifier)
    }
}

@Composable
private fun CajaStatusBannerOpen(
    cajaName: String,
    sucursalName: String = "",
    almacenName: String = "",
    fechaApertura: String? = null,
    isDiaAnterior: Boolean = false,
    isRenovando: Boolean = false,
    onRenovar: () -> Unit = {},
    onCambiarCaja: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    if (isRenovando) {
        Surface(
            color = PendingContainer,
            border = BorderStroke(1.dp, WarningOrange.copy(alpha = 0.35f)),
            shape = CAJA_BANNER_SHAPE,
            modifier = modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(
                    color = WarningOrange,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "Cerrando sesión anterior y abriendo nueva caja…",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = PendingContent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        return
    }

    val containerColor = if (isDiaAnterior) PendingContainer else ConfirmedContainer
    val borderColor = if (isDiaAnterior) WarningOrange.copy(alpha = 0.35f) else ConfirmedContent.copy(alpha = 0.18f)
    val contentColor = if (isDiaAnterior) PendingContent else ConfirmedContent
    val title = cajaName.ifBlank { "Caja abierta" }
    // Sucursal y almacén van con íconos en vez de prefijos "Sucursal:"/"Almacén:" para caber en una línea.
    val branch = sucursalName.removePrefix("Sucursal:").trim()
    val warehouse = almacenName.removePrefix("Almacén:").removePrefix("Almacen:").trim()

    Surface(
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        shape = CAJA_BANNER_SHAPE,
        modifier =
            modifier
                .fillMaxWidth()
                .height(CAJA_BANNER_HEIGHT)
                .clip(CAJA_BANNER_SHAPE)
                .clickable { if (isDiaAnterior) onRenovar() else onCambiarCaja() },
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(contentColor.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isDiaAnterior) Icons.Rounded.Warning else Icons.Rounded.PointOfSale,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(17.dp),
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isDiaAnterior) {
                        Text(
                            text = " · ${fechaApertura ?: "jornada anterior"}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = contentColor,
                            maxLines = 1,
                        )
                    }
                }
                if (branch.isNotBlank() || warehouse.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (branch.isNotBlank()) {
                            CajaMetaItem(
                                icon = Icons.Rounded.Storefront,
                                text = branch,
                                color = contentColor,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                        if (branch.isNotBlank() && warehouse.isNotBlank()) {
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        if (warehouse.isNotBlank()) {
                            CajaMetaItem(
                                icon = Icons.Rounded.Inventory2,
                                text = warehouse,
                                color = contentColor,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                    }
                }
            }
            IconButton(
                onClick = onCambiarCaja,
                modifier = Modifier.size(40.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SwapHoriz,
                    contentDescription = "Cambiar caja",
                    tint = contentColor,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun CajaMetaItem(
    icon: ImageVector,
    text: String,
    color: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color.copy(alpha = 0.75f),
            modifier = Modifier.size(12.dp),
        )
        Spacer(modifier = Modifier.width(3.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color.copy(alpha = 0.85f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CajaStatusBannerLoading(modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        shape = CAJA_BANNER_SHAPE,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(
                color = InfoBlue,
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                "Verificando caja…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
@Suppress("LongParameterList")
private fun CajaStatusBannerAction(
    modifier: Modifier = Modifier,
    accent: androidx.compose.ui.graphics.Color,
    containerColor: androidx.compose.ui.graphics.Color,
    borderColor: androidx.compose.ui.graphics.Color,
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Surface(
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        shape = CAJA_BANNER_SHAPE,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(19.dp))
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = accent,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = subtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = onAction,
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = accent),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text(
                    text = actionLabel,
                    color = PosPalette.FixedWhite,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

/**
 * Diálogo de confirmación de apertura de caja con monto de efectivo opcional.
 */
@Composable
private fun AperturaCajaDialog(
    caja: Caja,
    isLoading: Boolean,
    onConfirm: (Double) -> Unit,
    onDismiss: () -> Unit,
) {
    var amount by remember { mutableStateOf(0.0) }
    val cajaLabel = caja.caja ?: caja.descripcion ?: "seleccionada"
    AlertDialog(
        onDismissRequest = { if (!isLoading) onDismiss() },
        title = { Text("Aperturar caja") },
        text = {
            Column {
                Text(
                    "¿Deseas aperturar la caja \"$cajaLabel\"? Necesitas una caja abierta para poder facturar.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 14.sp,
                )
                Spacer(modifier = Modifier.height(12.dp))
                PosMoneyInput(
                    label = "Monto de efectivo de apertura (opcional)",
                    value = amount,
                    onValueChange = { amount = it },
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(amount) }, enabled = !isLoading) {
                Text(if (isLoading) "Aperturando…" else "Aperturar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isLoading) { Text("Cancelar") }
        },
    )
}

@Composable
private fun MesaActiveOrderBanner(
    mesaName: String,
    areaName: String,
    onReturnToComanda: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(12.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.Default.TableRestaurant,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Comanda activa: $mesaName",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (areaName.isNotBlank()) {
                        Text(
                            text = areaName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            FilledTonalButton(
                onClick = onReturnToComanda,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(8.dp),
            ) {
                Text(
                    "Volver",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun CatalogFilterButton(
    activeFilterCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasFilters = activeFilterCount > 0
    Box(modifier = modifier) {
        Surface(
            modifier =
                Modifier
                    .size(CAJA_BANNER_HEIGHT)
                    .clip(CAJA_BANNER_SHAPE)
                    .clickable(onClick = onClick),
            shape = CAJA_BANNER_SHAPE,
            color = if (hasFilters) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
            border =
                if (hasFilters) {
                    null
                } else {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                },
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = "Filtros",
                    tint = if (hasFilters) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        if (hasFilters) {
            Box(
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 5.dp, y = (-5).dp)
                        .size(18.dp)
                        .background(MaterialTheme.colorScheme.tertiary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = activeFilterCount.toString(),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onTertiary,
                )
            }
        }
    }
}

private val CAJA_BANNER_HEIGHT = 52.dp
private val CAJA_BANNER_SHAPE = RoundedCornerShape(14.dp)
