package com.amaxonia.pos.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.Monitor
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Receipt
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amaxonia.pos.R
import com.amaxonia.pos.composition.AppGraph
import com.amaxonia.pos.domain.model.printer.PrinterType
import com.amaxonia.pos.ui.common.injectedViewModel
import com.amaxonia.pos.ui.theme.InfoCyan
import com.amaxonia.pos.ui.theme.NeutralGray
import com.amaxonia.pos.ui.theme.SuccessGreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel =
        injectedViewModel {
            AppGraph.settings.settingsViewModel()
        },
) {
    val selectedPrinterType by viewModel.selectedPrinterType.collectAsStateWithLifecycle()
    val availablePrinterTypes by viewModel.availablePrinterTypes.collectAsStateWithLifecycle()
    val allowEditPrices by viewModel.allowEditPrices.collectAsStateWithLifecycle()
    val allowDiscounts by viewModel.allowDiscounts.collectAsStateWithLifecycle()
    val allowChangeSeller by viewModel.allowChangeSeller.collectAsStateWithLifecycle()
    val customerDisplayEnabled by viewModel.customerDisplayEnabled.collectAsStateWithLifecycle()
    val isSecondaryDisplayAvailable by viewModel.isSecondaryDisplayAvailable.collectAsStateWithLifecycle()
    val noPrinterPdfFormat by viewModel.noPrinterPdfFormat.collectAsStateWithLifecycle()
    val ticketFontSize by viewModel.ticketFontSize.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val isVE = PrinterType.THE_FACTORY_HKA in availablePrinterTypes
    val isPA = PrinterType.SUNMI_V2 in availablePrinterTypes

    SnackbarMessageEffects(viewModel = viewModel, snackbarHostState = snackbarHostState)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { SettingsTopAppBar(onBack = onBack) },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { paddingValues ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SettingsGroup(
                icon = Icons.Rounded.Print,
                title = "Impresora",
                subtitle = "Elige la impresora conectada a este dispositivo.",
            ) {
                PrinterTypeSection(
                    selectedPrinterType = selectedPrinterType,
                    isVE = isVE,
                    isPA = isPA,
                    onSelectPrinterType = viewModel::onPrinterTypeSelected,
                )
            }

            if (selectedPrinterType == PrinterType.NONE) {
                SettingsGroup(
                    icon = Icons.Rounded.PictureAsPdf,
                    title = "Comprobante en PDF",
                    subtitle = "Formato del comprobante digital cuando cobras sin impresora.",
                ) {
                    NoPrinterPdfFormatSection(
                        selectedFormat = noPrinterPdfFormat,
                        onSelectFormat = viewModel::onNoPrinterPdfFormatSelected,
                    )
                }
            }

            SettingsGroup(
                icon = Icons.Rounded.TextFields,
                title = "Tamaño de letra del ticket",
                subtitle = "Aplica a la impresión y a la vista en PDF.",
            ) {
                TicketFontSizeSection(
                    selectedSize = ticketFontSize,
                    onSelectSize = viewModel::onTicketFontSizeSelected,
                )
            }

            SettingsGroup(
                icon = Icons.Rounded.AdminPanelSettings,
                title = "Permisos de venta",
                subtitle = "Lo que el cajero puede cambiar desde el carrito.",
            ) {
                SalesPermissionsCard(
                    allowEditPrices = allowEditPrices,
                    allowDiscounts = allowDiscounts,
                    allowChangeSeller = allowChangeSeller,
                    onAllowEditPricesChange = viewModel::onAllowEditPricesChanged,
                    onAllowDiscountsChange = viewModel::onAllowDiscountsChanged,
                    onAllowChangeSellerChange = viewModel::onAllowChangeSellerChanged,
                )
            }

            SettingsGroup(
                icon = Icons.Rounded.Monitor,
                title = "Pantalla del cliente",
                subtitle = "Muestra el carrito y los totales en una pantalla secundaria.",
            ) {
                CustomerDisplaySettingsCard(
                    enabled = customerDisplayEnabled,
                    isSecondaryDisplayAvailable = isSecondaryDisplayAvailable,
                    onToggle = viewModel::onToggleCustomerDisplay,
                )
            }

            if (selectedPrinterType == PrinterType.THE_FACTORY_HKA) {
                TheFactoryConfigCard(
                    viewModel = viewModel,
                    scope = scope,
                    snackbarHostState = snackbarHostState,
                )
            }

            SettingsGroup(
                icon = Icons.Rounded.FactCheck,
                title = "Prueba de impresión",
                subtitle = "Envía un recibo de prueba para verificar la conexión.",
            ) {
                PrintTestSection(
                    selectedPrinterType = selectedPrinterType,
                    viewModel = viewModel,
                    scope = scope,
                    snackbarHostState = snackbarHostState,
                )
            }
        }
    }
}

/** Bloque de ajustes: ícono, título, descripción y su contenido, sobre una superficie con borde suave. */
@Composable
private fun SettingsGroup(
    icon: ImageVector,
    title: String,
    subtitle: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = GROUP_BORDER_ALPHA)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier =
                        Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = ICON_TILE_ALPHA)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurface)
                    Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 16.sp)
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            content()
        }
    }
}

private const val GROUP_BORDER_ALPHA = 0.7f
private const val ICON_TILE_ALPHA = 0.1f

/** Efectos que muestran los mensajes de error/estado del ViewModel como snackbars. */
@Composable
private fun SnackbarMessageEffects(
    viewModel: SettingsViewModel,
    snackbarHostState: SnackbarHostState,
) {
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    LaunchedEffect(errorMessage) {
        val message = errorMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short)
        viewModel.clearErrorMessage()
    }

    LaunchedEffect(statusMessage) {
        val message = statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short)
        viewModel.clearStatusMessage()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsTopAppBar(onBack: () -> Unit) {
    TopAppBar(
        title = {
            Column {
                Text("Configuración POS", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    "Impresión, permisos y pantallas de este dispositivo",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Volver",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
    )
}

/** Encabezado estándar de sección (título + subtítulo). */
@Composable
internal fun SettingsSectionHeader(
    title: String,
    subtitle: String,
    bottomPadding: Int,
) {
    Text(
        text = title,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Text(
        text = subtitle,
        fontSize = 13.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp, bottom = bottomPadding.dp),
    )
}

/** Sección de selección de tipo de impresora según el país. */
@Composable
private fun PrinterTypeSection(
    selectedPrinterType: PrinterType,
    isVE: Boolean,
    isPA: Boolean,
    onSelectPrinterType: (PrinterType) -> Unit,
) {

    PrinterOptionCard(
        visual = PrinterOptionVisual(icon = Icons.Rounded.Cancel, iconTint = NeutralGray),
        title = "Sin impresora",
        description = "No se imprimirán recibos. Los comprobantes se envían solo de forma digital.",
        isSelected = selectedPrinterType == PrinterType.NONE,
        onSelect = { onSelectPrinterType(PrinterType.NONE) },
    )

    if (isVE) {
        Spacer(modifier = Modifier.height(12.dp))

        PrinterOptionCard(
            visual = PrinterOptionVisual(icon = Icons.Rounded.Receipt, iconTint = MaterialTheme.colorScheme.primary),
            title = "The Factory HKA (Fiscal)",
            description = "Impresora fiscal homologada. Requiere la app The Factory HKA instalada en el dispositivo.",
            isSelected = selectedPrinterType == PrinterType.THE_FACTORY_HKA,
            onSelect = { onSelectPrinterType(PrinterType.THE_FACTORY_HKA) },
        )
    }

    Spacer(modifier = Modifier.height(12.dp))

    PrinterOptionCard(
        visual = PrinterOptionVisual(icon = Icons.Rounded.Bluetooth, iconTint = InfoCyan),
        title = "Genérica (Bluetooth)",
        description = "Impresora térmica genérica por Bluetooth. Compatible con la mayoría de impresoras ESC/POS.",
        isSelected = selectedPrinterType == PrinterType.GENERIC_BLUETOOTH,
        onSelect = { onSelectPrinterType(PrinterType.GENERIC_BLUETOOTH) },
    )

    Spacer(modifier = Modifier.height(12.dp))

    if (isPA || com.amaxonia.pos.data.printer.sunmi.SunmiDeviceDetector.isSunmiDevice()) {
        PrinterOptionCard(
            visual = PrinterOptionVisual(icon = Icons.Rounded.PhoneAndroid, iconTint = SuccessGreen),
            title = "SUNMI",
            description = "Impresora integrada en terminales Sunmi V2 y V2 Pro. Conexión directa sin Bluetooth.",
            isSelected = selectedPrinterType == PrinterType.SUNMI_V2,
            onSelect = { onSelectPrinterType(PrinterType.SUNMI_V2) },
        )
    }

    if (isPA || isVE || com.amaxonia.pos.data.printer.imin.IminDeviceDetector.isIminDevice()) {
        Spacer(modifier = Modifier.height(12.dp))

        PrinterOptionCard(
            visual = PrinterOptionVisual(icon = Icons.Rounded.PhoneAndroid, iconTint = SuccessGreen),
            title = "iMin Swift 2",
            description = "Impresora integrada en terminales iMin Swift 2 (I23M01). Conexión directa sin Bluetooth.",
            isSelected = selectedPrinterType == PrinterType.IMIN_SWIFT,
            onSelect = { onSelectPrinterType(PrinterType.IMIN_SWIFT) },
        )
    }

    if (isPA || isVE || com.amaxonia.pos.data.printer.senraise.SenraiseDeviceDetector.isSenraiseDevice()) {
        Spacer(modifier = Modifier.height(12.dp))

        PrinterOptionCard(
            visual = PrinterOptionVisual(icon = Icons.Rounded.PhoneAndroid, iconTint = SuccessGreen),
            title = "Senraise H10S",
            description = "Impresora integrada en terminales Senraise H10S. Conexión directa sin Bluetooth.",
            isSelected = selectedPrinterType == PrinterType.SENRAISE_H10S,
            onSelect = { onSelectPrinterType(PrinterType.SENRAISE_H10S) },
        )
    }
}

/** Sección de selección de formato de PDF cuando no hay impresora configurada. */
@Composable
private fun NoPrinterPdfFormatSection(
    selectedFormat: com.amaxonia.pos.domain.model.printer.NoPrinterPdfFormat,
    onSelectFormat: (com.amaxonia.pos.domain.model.printer.NoPrinterPdfFormat) -> Unit,
) {

    PrinterOptionCard(
        visual = PrinterOptionVisual(icon = Icons.Rounded.Description, iconTint = MaterialTheme.colorScheme.primary),
        title = "Factura digital (carta)",
        description = "Documento oficial tamaño carta emitido por la entidad fiscal (PAC / DGI).",
        isSelected = selectedFormat == com.amaxonia.pos.domain.model.printer.NoPrinterPdfFormat.FACTURA_CARTA,
        onSelect = { onSelectFormat(com.amaxonia.pos.domain.model.printer.NoPrinterPdfFormat.FACTURA_CARTA) },
    )

    Spacer(modifier = Modifier.height(12.dp))

    PrinterOptionCard(
        visual = PrinterOptionVisual(icon = Icons.AutoMirrored.Rounded.ReceiptLong, iconTint = SuccessGreen),
        title = "Ticket térmico (PDF)",
        description = "Comprobante en formato ticket de rollo (80mm) con detalle de productos, promociones y QR.",
        isSelected = selectedFormat == com.amaxonia.pos.domain.model.printer.NoPrinterPdfFormat.TICKET_TERMICO,
        onSelect = { onSelectFormat(com.amaxonia.pos.domain.model.printer.NoPrinterPdfFormat.TICKET_TERMICO) },
    )
}

/** Sección de selección de tamaño de fuente para el ticket impreso y PDF. */
@Composable
private fun TicketFontSizeSection(
    selectedSize: com.amaxonia.pos.domain.model.printer.TicketFontSize,
    onSelectSize: (com.amaxonia.pos.domain.model.printer.TicketFontSize) -> Unit,
) {

    PrinterOptionCard(
        visual = PrinterOptionVisual(icon = Icons.Rounded.Receipt, iconTint = MaterialTheme.colorScheme.primary),
        title = "Normal",
        description = "Tamaño estándar (16pt térmico / 7pt PDF). Formato optimizado para punto de venta.",
        isSelected = selectedSize == com.amaxonia.pos.domain.model.printer.TicketFontSize.NORMAL,
        onSelect = { onSelectSize(com.amaxonia.pos.domain.model.printer.TicketFontSize.NORMAL) },
    )

    Spacer(modifier = Modifier.height(12.dp))

    PrinterOptionCard(
        visual = PrinterOptionVisual(icon = Icons.AutoMirrored.Rounded.ReceiptLong, iconTint = SuccessGreen),
        title = "Pequeña",
        description = "Tamaño compacto (14pt térmico / 6pt PDF). Optimiza el espacio y reduce el consumo de papel.",
        isSelected = selectedSize == com.amaxonia.pos.domain.model.printer.TicketFontSize.COMPACT,
        onSelect = { onSelectSize(com.amaxonia.pos.domain.model.printer.TicketFontSize.COMPACT) },
    )
}

/** Tarjeta de permisos de venta (edición de precios y descuentos en carrito). */
@Composable
private fun SalesPermissionsCard(
    allowEditPrices: Boolean,
    allowDiscounts: Boolean,
    allowChangeSeller: Boolean,
    onAllowEditPricesChange: (Boolean) -> Unit,
    onAllowDiscountsChange: (Boolean) -> Unit,
    onAllowChangeSellerChange: (Boolean) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        PermissionSwitchRow(
            label = "Editar precios",
            description = "Permite cambiar el precio unitario desde el carrito.",
            checked = allowEditPrices,
            onCheckedChange = onAllowEditPricesChange,
        )

        SettingsRowDivider()

        PermissionSwitchRow(
            label = "Aplicar descuentos",
            description = "Permite un descuento porcentual por artículo.",
            checked = allowDiscounts,
            onCheckedChange = onAllowDiscountsChange,
        )

        SettingsRowDivider()

        PermissionSwitchRow(
            label = "Cambiar de vendedor",
            description = "Muestra el botón para cambiar de vendedor en el catálogo.",
            checked = allowChangeSeller,
            onCheckedChange = onAllowChangeSellerChange,
        )
    }
}

@Composable
private fun PermissionSwitchRow(
    label: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, fontWeight = FontWeight.SemiBold)
            Text(
                description,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
private fun SettingsRowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 10.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = GROUP_BORDER_ALPHA),
    )
}

/** Sección de prueba de impresión para la impresora seleccionada. */
@Composable
private fun PrintTestSection(
    selectedPrinterType: PrinterType,
    viewModel: SettingsViewModel,
    scope: CoroutineScope,
    snackbarHostState: SnackbarHostState,
) {
    var isTestingPrint by remember { mutableStateOf(false) }
    val brandPrintTestMessage = stringResource(R.string.brand_print_test_message)

    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        CurrentPrinterRow(selectedPrinterType = selectedPrinterType)

        Spacer(modifier = Modifier.height(16.dp))

        TestPrintButton(
            isTestingPrint = isTestingPrint,
            onClick = {
                if (selectedPrinterType == PrinterType.NONE) {
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            "Selecciona una impresora primero",
                            duration = SnackbarDuration.Short,
                        )
                    }
                } else {
                    isTestingPrint = true
                    scope.launch {
                        runPrintTest(
                            printerType = selectedPrinterType,
                            brandPrintTestMessage = brandPrintTestMessage,
                            viewModel = viewModel,
                            snackbarHostState = snackbarHostState,
                        )
                        isTestingPrint = false
                    }
                }
            },
        )
    }
}

@Composable
private fun CustomerDisplaySettingsCard(
    enabled: Boolean,
    isSecondaryDisplayAvailable: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (isSecondaryDisplayAvailable) "Pantalla secundaria detectada" else "No se detecta una segunda pantalla",
                fontWeight = FontWeight.SemiBold,
                color = if (isSecondaryDisplayAvailable) SuccessGreen else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Compatible con SUNMI D3 PRO o un monitor externo.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = enabled, onCheckedChange = onToggle)
    }
}
