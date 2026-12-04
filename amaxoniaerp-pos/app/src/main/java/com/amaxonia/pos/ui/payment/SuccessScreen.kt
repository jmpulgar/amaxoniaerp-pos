package com.amaxonia.pos.ui.payment

import com.amaxonia.pos.ui.common.components.pressScale
import com.amaxonia.pos.ui.common.components.PosGradientButton
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.TableRestaurant
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amaxonia.pos.composition.AppGraph
import com.amaxonia.pos.domain.model.money.Money
import com.amaxonia.pos.domain.model.payment.PaymentSuccessPayload
import com.amaxonia.pos.ui.common.components.PosFeedbackCard
import com.amaxonia.pos.ui.common.components.PosStatusBadge
import com.amaxonia.pos.ui.common.components.PosVisualTone
import com.amaxonia.pos.ui.common.injectedViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private val WIDE_CONTENT_MAX_WIDTH = 480.dp
private const val SUCCESS_GLOW_STOP = 0.45f
private const val SUMMARY_BG_ALPHA = 0.55f

/** Verdes de confirmación (esmeralda), afinados para convivir con el índigo de la marca. */
internal object SuccessPalette {
    val accent = Color(0xFF10B981)
    val accentDeep = Color(0xFF059669)
    val content = Color(0xFF047857)
    val container = Color(0xFFECFDF5)
    val border = Color(0xFFA7F3D0)
    val glow = Color(0xFFE3F8EE)
}

/** Fracciones genéricas de progreso usadas por las animaciones de esta pantalla. */
private const val ANIMATION_START_FRACTION = 0f
private const val ANIMATION_END_FRACTION = 1f

/** Entrada escalonada de los bloques de la pantalla. */
private const val ENTRANCE_SLOTS = 5
private const val ENTRANCE_SLOT_CARD = 0
private const val ENTRANCE_SLOT_HEADLINE = 1
private const val ENTRANCE_SLOT_SUMMARY = 2
private const val ENTRANCE_SLOT_PRINT_BTN = 3
private const val ENTRANCE_SLOT_NEXT_BTN = 4
private const val ENTRANCE_SLIDE_DISTANCE_PX = 32f
private const val ENTRANCE_DURATION_MS = 360
private val ENTRANCE_DELAYS_MS = listOf(40, 160, 280, 400, 500)

/** Conteo ascendente del monto de cambio/vuelto. */
private const val CHANGE_COUNT_ZERO_THRESHOLD = 0.0
private const val CHANGE_COUNT_DURATION_MS = 800

/** Acción de la pantalla agrupada para mantener las firmas de los composables pequeñas. */
internal data class SuccessReceiptState(
    val isSendingReceiptEmail: Boolean = false,
    val isPrinting: Boolean = false,
)

internal class SuccessActions(
    val onPrintReceipt: () -> Unit,
    val onSendReceiptEmail: () -> Unit = {},
    val onNextOrder: () -> Unit,
    val receiptState: SuccessReceiptState = SuccessReceiptState(),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SuccessScreen(
    transactionId: String,
    onPrintReceipt: suspend (String) -> Result<String>,
    onNextOrder: () -> Unit,
) {
    val viewModel =
        injectedViewModel {
            AppGraph.payment.paymentSuccessViewModel(transactionId)
        }

    val uiState by viewModel.state.collectAsStateWithLifecycle()
    val payload = uiState.payload

    var isPrinting by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    SuccessSnackbarEffects(uiState = uiState, snackbarHostState = snackbarHostState)
    SuccessBackHandler(scope = scope, snackbarHostState = snackbarHostState)

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { paddingValues ->
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .background(
                        Brush.verticalGradient(
                            0f to SuccessPalette.glow,
                            SUCCESS_GLOW_STOP to MaterialTheme.colorScheme.background,
                        ),
                    ).statusBarsPadding()
                    .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            SuccessContent(
                isLoading = uiState.isLoading || payload == null,
                payload = payload,
                actions =
                    SuccessActions(
                        receiptState =
                            SuccessReceiptState(
                                isSendingReceiptEmail = uiState.isSendingReceiptEmail,
                                isPrinting = isPrinting,
                            ),
                        onPrintReceipt = {
                            val targetId = payload?.transactionId?.takeIf { it.isNotBlank() } ?: transactionId
                            if (targetId.isBlank()) {
                                scope.launch { snackbarHostState.showSnackbar("No hay transacción para imprimir") }
                                return@SuccessActions
                            }
                            scope.launch {
                                isPrinting = true
                                val result = onPrintReceipt(targetId)
                                val feedback =
                                    result.getOrElse { error ->
                                        error.message ?: "No se pudo procesar el recibo"
                                    }
                                snackbarHostState.showSnackbar(feedback)
                                isPrinting = false
                            }
                        },
                        onSendReceiptEmail = { viewModel.sendReceiptEmail() },
                        onNextOrder = onNextOrder,
                    ),
            )
        }
    }
}

/** Muestra como snackbars los mensajes de error y de recibo impreso. */
@Composable
private fun SuccessSnackbarEffects(
    uiState: PaymentSuccessUiState,
    snackbarHostState: SnackbarHostState,
) {
    LaunchedEffect(uiState.errorMessage) {
        val msg = uiState.errorMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(uiState.payload?.receiptPrintMessage) {
        val message = uiState.payload?.receiptPrintMessage.orEmpty()
        if (message.isNotBlank()) {
            snackbarHostState.showSnackbar(message)
        }
    }
}

/** Back bloqueado: guía al usuario hacia Nueva orden. */
@Composable
private fun SuccessBackHandler(
    scope: CoroutineScope,
    snackbarHostState: SnackbarHostState,
) {
    BackHandler(enabled = true) {
        scope.launch {
            snackbarHostState.showSnackbar(
                message = "Usa «Nueva orden» para finalizar y limpiar el estado de venta",
            )
        }
    }
}

/**
 * Capa de presentación visual de la pantalla de éxito de cobro:
 * Tarjeta blanca flotante sobre fondo azul con héroe animado, resumen de pago
 * y botones inferiores de imprimir recibo y siguiente orden.
 */
@Composable
internal fun SuccessContent(
    isLoading: Boolean,
    payload: PaymentSuccessPayload?,
    actions: SuccessActions,
    modifier: Modifier = Modifier,
) {
    val entrances = rememberStaggeredEntrance()

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .widthIn(max = WIDE_CONTENT_MAX_WIDTH)
                    .weight(1f, fill = false),
            contentAlignment = Alignment.Center,
        ) {
            if (isLoading || payload == null) {
                LoadingConfirmationCard()
            } else {
                SuccessMainCard(
                    payload = payload,
                    cardProgress = entrances[ENTRANCE_SLOT_CARD],
                    headlineProgress = entrances[ENTRANCE_SLOT_HEADLINE],
                    summaryProgress = entrances[ENTRANCE_SLOT_SUMMARY],
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Botones de acción inferiores
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .widthIn(max = WIDE_CONTENT_MAX_WIDTH),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PrintReceiptButton(
                isPrinting = actions.receiptState.isPrinting,
                onPrintReceipt = actions.onPrintReceipt,
                entranceProgress = entrances[ENTRANCE_SLOT_PRINT_BTN],
            )
            NextOrderButton(
                onNextOrder = actions.onNextOrder,
                entranceProgress = entrances[ENTRANCE_SLOT_NEXT_BTN],
            )
        }
    }
}

/** Tarjeta blanca principal que contiene el héroe animado, título y resumen. */
@Composable
private fun SuccessMainCard(
    payload: PaymentSuccessPayload,
    cardProgress: Float,
    headlineProgress: Float,
    summaryProgress: Float,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(26.dp),
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier =
            modifier
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = cardProgress
                    scaleX = 0.90f + 0.10f * cardProgress
                    scaleY = 0.90f + 0.10f * cardProgress
                    translationY = ENTRANCE_SLIDE_DISTANCE_PX * (ANIMATION_END_FRACTION - cardProgress)
                },
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CelebrationHero()

            Spacer(modifier = Modifier.height(14.dp))

            SuccessHeadline(
                payload = payload,
                entranceProgress = headlineProgress,
            )

            payload.feError?.takeIf { it.isNotBlank() }?.let { feError ->
                Spacer(modifier = Modifier.height(12.dp))
                PosFeedbackCard(
                    title = "Confirmación fiscal pendiente",
                    message = feError,
                    tone = PosVisualTone.Warning,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (payload.isTableSale) {
                Spacer(modifier = Modifier.height(10.dp))
                PosStatusBadge(
                    label =
                        if (payload.tableSessionClosed) {
                            "Mesa cerrada y disponible"
                        } else {
                            "Mesa con saldo o consumo pendiente"
                        },
                    tone = if (payload.tableSessionClosed) PosVisualTone.Success else PosVisualTone.Info,
                    icon = Icons.Default.TableRestaurant,
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            BluePaymentSummaryCard(
                payload = payload,
                entranceProgress = summaryProgress,
            )
        }
    }
}

/** Título y nota de servicio al cliente. */
@Composable
private fun SuccessHeadline(
    payload: PaymentSuccessPayload,
    entranceProgress: Float,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .entrance(entranceProgress),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "¡Transacción exitosa!",
            style =
                MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 23.sp,
                ),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "No olvides sonreírle al cliente.",
            style =
                MaterialTheme.typography.bodySmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp,
                ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        if (payload.codFactura.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = SuccessPalette.container,
                border = BorderStroke(1.dp, SuccessPalette.border),
            ) {
                Text(
                    text = "Factura #${payload.codFactura}",
                    style =
                        MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp,
                        ),
                    color = SuccessPalette.content,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                )
            }
        }
    }
}

/** Resumen del cobro: método de pago y cambio (destacado en verde, con conteo ascendente). */
@Composable
private fun BluePaymentSummaryCard(
    payload: PaymentSuccessPayload,
    entranceProgress: Float,
) {
    val countFraction = rememberChangeCountFraction(changeDue = payload.changeDue)
    val hasChange = payload.changeDue > 0.0

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = SUMMARY_BG_ALPHA),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier =
            Modifier
                .fillMaxWidth()
                .entrance(entranceProgress),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SummaryRow(
                label = "Método de pago",
                value = payload.paymentMethodsLabel.ifBlank { "Efectivo" },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Cambio",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "$ ${Money.format(Money.fromDouble(if (hasChange) payload.changeDue * countFraction else 0.0))}",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                    color = if (hasChange) SuccessPalette.content else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
            }
            SecondaryCurrencyLine(payload = payload, hasChange = hasChange, countFraction = countFraction)
        }
    }
}

@Composable
private fun SummaryRow(
    label: String,
    value: String,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1.4f),
        )
    }
}

/** Monto en moneda secundaria (multimoneda): cambio en Bs, o el total si no hubo cambio. */
@Composable
private fun SecondaryCurrencyLine(
    payload: PaymentSuccessPayload,
    hasChange: Boolean,
    countFraction: Float,
) {
    val text =
        when {
            payload.isMultiCurrency && payload.changeDueBs > 0.0 ->
                "${payload.abrMonedaSecundaria} " +
                    String.format(Locale.getDefault(), "%.2f", payload.changeDueBs * countFraction)
            payload.isMultiCurrency && payload.totalBs > 0.0 && !hasChange ->
                "Total: ${payload.abrMonedaSecundaria} " +
                    String.format(Locale.getDefault(), "%.2f", payload.totalBs)
            else -> null
        } ?: return
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.End,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Tarjeta de carga mientras se confirma la factura. */
@Composable
private fun LoadingConfirmationCard() {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(26.dp),
        shadowElevation = 6.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp),
                strokeWidth = 3.dp,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "Confirmando transacción…",
                style =
                    MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                    ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Imprimir recibo: botón secundario con borde índigo. */
@Composable
private fun PrintReceiptButton(
    isPrinting: Boolean,
    onPrintReceipt: () -> Unit,
    entranceProgress: Float,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    OutlinedButton(
        onClick = onPrintReceipt,
        enabled = !isPrinting,
        interactionSource = interactionSource,
        modifier =
            modifier
                .fillMaxWidth()
                .height(52.dp)
                .entrance(entranceProgress)
                .pressScale(interactionSource),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
        colors =
            ButtonDefaults.outlinedButtonColors(
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary,
            ),
    ) {
        if (isPrinting) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = "Imprimiendo…", fontWeight = FontWeight.Bold)
        } else {
            Icon(imageVector = Icons.Default.Print, contentDescription = null, modifier = Modifier.size(19.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = "Imprimir recibo", fontWeight = FontWeight.Bold)
        }
    }
}

/** Siguiente venta: acción principal, botón sólido en el índigo de la marca. */
@Composable
private fun NextOrderButton(
    onNextOrder: () -> Unit,
    entranceProgress: Float,
    modifier: Modifier = Modifier,
) {
    PosGradientButton(
        onClick = onNextOrder,
        shape = RoundedCornerShape(16.dp),
        modifier =
            modifier
                .fillMaxWidth()
                .height(56.dp)
                .entrance(entranceProgress),
    ) {
        Text(
            text = "Siguiente venta",
            fontWeight = FontWeight.ExtraBold,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** Anima una fracción 0→1 para el conteo ascendente del cambio devuelto. */
@Composable
private fun rememberChangeCountFraction(changeDue: Double): Float {
    val fraction = remember(changeDue) { Animatable(ANIMATION_START_FRACTION) }
    LaunchedEffect(changeDue) {
        if (changeDue > CHANGE_COUNT_ZERO_THRESHOLD) {
            fraction.animateTo(
                targetValue = ANIMATION_END_FRACTION,
                animationSpec = tween(durationMillis = CHANGE_COUNT_DURATION_MS, easing = FastOutSlowInEasing),
            )
        } else {
            fraction.snapTo(ANIMATION_END_FRACTION)
        }
    }
    return fraction.value
}

// ─────────────────────────────────────────────────────────────────────────────
// Entrada escalonada del contenido.
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun rememberStaggeredEntrance(): List<Float> {
    val animatables = remember { List(ENTRANCE_SLOTS) { Animatable(ANIMATION_START_FRACTION) } }
    LaunchedEffect(Unit) {
        ENTRANCE_DELAYS_MS.forEachIndexed { slot, delayMillis ->
            launch {
                delay(delayMillis.toLong())
                animatables[slot].animateTo(
                    targetValue = ANIMATION_END_FRACTION,
                    animationSpec = tween(durationMillis = ENTRANCE_DURATION_MS, easing = FastOutSlowInEasing),
                )
            }
        }
    }
    return animatables.map { it.value }
}

private fun Modifier.entrance(progress: Float): Modifier =
    graphicsLayer {
        alpha = progress
        translationY = ENTRANCE_SLIDE_DISTANCE_PX * (ANIMATION_END_FRACTION - progress)
    }
