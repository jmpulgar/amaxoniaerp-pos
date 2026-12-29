package com.amaxonia.pos.ui.dashboard.scanner

import android.media.AudioManager
import android.media.ToneGenerator
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.amaxonia.pos.domain.model.money.PriceScale
import com.amaxonia.pos.ui.common.LocalPriceDecimals
import com.amaxonia.pos.ui.dashboard.BarcodeScanFeedback
import com.amaxonia.pos.ui.theme.OnlineGreen
import com.amaxonia.pos.ui.theme.PosPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** Resumen del carrito mostrado en la barra inferior del escáner. */
data class ScannerCartSummary(
    val itemCount: Int,
    val total: Double,
)

/**
 * Escáner de códigos a pantalla completa. Se queda abierto para escanear varios productos
 * seguidos: cada lectura dispara [onCodeScanned] y la animación de [feedback] confirma si el
 * producto se agregó al carrito o si el código no existe.
 */
@Composable
fun BarcodeScannerDialog(
    feedback: BarcodeScanFeedback?,
    isResolving: Boolean,
    cart: ScannerCartSummary,
    onCodeScanned: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties =
            DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
    ) {
        BarcodeScannerContent(
            feedback = feedback,
            isResolving = isResolving,
            cart = cart,
            onCodeScanned = onCodeScanned,
            onDismiss = onDismiss,
        )
    }
}

private enum class ScanVisualState { Idle, Success, NotFound }

@Composable
private fun BarcodeScannerContent(
    feedback: BarcodeScanFeedback?,
    isResolving: Boolean,
    cart: ScannerCartSummary,
    onCodeScanned: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val currentOnCodeScanned by rememberUpdatedState(onCodeScanned)
    val analyzer = remember { ZxingBarcodeAnalyzer { code -> currentOnCodeScanned(code) } }
    var torchOn by remember { mutableStateOf(false) }
    var hasTorch by remember { mutableStateOf(false) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var visualState by remember { mutableStateOf(ScanVisualState.Idle) }
    var shownFeedback by remember { mutableStateOf<BarcodeScanFeedback?>(null) }
    // El feedback que ya existía al abrir pertenece a un escaneo anterior: no se reproduce.
    val initialFeedbackId = remember { feedback?.id }
    val toneGenerator = remember { runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, TONE_VOLUME) }.getOrNull() }
    DisposableEffect(Unit) { onDispose { toneGenerator?.release() } }

    val pulse = remember { Animatable(1f) }
    val ring = remember { Animatable(0f) }
    val shake = remember { Animatable(0f) }

    LaunchedEffect(feedback?.id) {
        val current = feedback ?: return@LaunchedEffect
        if (current.id == initialFeedbackId) return@LaunchedEffect
        shownFeedback = current
        if (current.product != null) {
            visualState = ScanVisualState.Success
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP, TONE_DURATION_MS)
            launch {
                ring.snapTo(0f)
                ring.animateTo(1f, tween(RING_DURATION_MS, easing = FastOutSlowInEasing))
            }
            pulse.snapTo(1f)
            pulse.animateTo(PULSE_SCALE, tween(PULSE_IN_MS, easing = FastOutSlowInEasing))
            pulse.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
        } else {
            visualState = ScanVisualState.NotFound
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            toneGenerator?.startTone(ToneGenerator.TONE_PROP_NACK, TONE_DURATION_MS)
            shake.snapTo(0f)
            shake.animateTo(
                0f,
                keyframes {
                    durationMillis = SHAKE_DURATION_MS
                    SHAKE_DISTANCE at SHAKE_STEP_MS
                    -SHAKE_DISTANCE at SHAKE_STEP_MS * 2
                    SHAKE_DISTANCE / 2 at SHAKE_STEP_MS * 3
                    -SHAKE_DISTANCE / 2 at SHAKE_STEP_MS * 4
                },
            )
        }
        delay(RESUME_SCAN_DELAY_MS)
        visualState = ScanVisualState.Idle
        analyzer.paused.set(false)
        delay(CARD_VISIBLE_MS - RESUME_SCAN_DELAY_MS)
        if (shownFeedback?.id == current.id) shownFeedback = null
    }

    // Si la búsqueda terminó sin producir feedback nuevo (p. ej. caja cerrada), se reanuda la lectura.
    LaunchedEffect(isResolving) {
        if (!isResolving && visualState == ScanVisualState.Idle) {
            delay(RESUME_SCAN_DELAY_MS)
            if (visualState == ScanVisualState.Idle) analyzer.paused.set(false)
        }
    }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(PosPalette.FixedBlack),
    ) {
        CameraPreview(
            analyzer = analyzer,
            onCameraReady = { boundCamera ->
                camera = boundCamera
                hasTorch = boundCamera.cameraInfo.hasFlashUnit()
            },
        )

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val windowWidth = maxWidth * WINDOW_WIDTH_FRACTION
            val windowHeight = windowWidth * WINDOW_ASPECT
            val windowTop = (maxHeight - windowHeight) / 2 - WINDOW_LIFT
            val windowRect =
                with(density) {
                    Rect(
                        offset = Offset(((maxWidth - windowWidth) / 2).toPx(), windowTop.toPx()),
                        size = Size(windowWidth.toPx(), windowHeight.toPx()),
                    )
                }
            ScannerViewfinder(
                windowRect = windowRect,
                visualState = visualState,
                scale = pulse.value,
                shakeOffsetPx = with(density) { shake.value.dp.toPx() },
                ringProgress = ring.value,
            )

            // Check central que aparece con rebote al agregar.
            AnimatedVisibility(
                visible = visualState == ScanVisualState.Success,
                enter = scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy)) + fadeIn(),
                exit = scaleOut(tween(EXIT_MS)) + fadeOut(tween(EXIT_MS)),
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = windowTop + windowHeight / 2 - CHECK_SIZE / 2),
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(CHECK_SIZE)
                            .clip(CircleShape)
                            .background(OnlineGreen),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = null,
                        tint = PosPalette.FixedWhite,
                        modifier = Modifier.size(CHECK_SIZE * 0.6f),
                    )
                }
            }

            Text(
                text =
                    if (isResolving) {
                        "Buscando producto…"
                    } else {
                        "Alinea el código de barras dentro del marco"
                    },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = PosPalette.FixedWhite.copy(alpha = 0.9f),
                textAlign = TextAlign.Center,
                modifier =
                    Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = windowTop + windowHeight + 20.dp)
                        .padding(horizontal = 32.dp),
            )
        }

        ScannerTopBar(
            torchOn = torchOn,
            hasTorch = hasTorch,
            onToggleTorch = {
                torchOn = !torchOn
                camera?.cameraControl?.enableTorch(torchOn)
            },
            onClose = onDismiss,
        )

        Column(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .systemBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 16.dp)
                    .widthIn(max = 520.dp)
                    .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AnimatedVisibility(
                visible = shownFeedback != null,
                enter =
                    slideInVertically(spring(dampingRatio = Spring.DampingRatioLowBouncy)) { it } +
                        fadeIn(tween(FADE_MS)),
                exit = slideOutVertically(tween(EXIT_MS)) { it / 2 } + fadeOut(tween(EXIT_MS)),
            ) {
                shownFeedback?.let { ScanFeedbackCard(feedback = it) }
            }
            ScannerCartBar(cart = cart, isResolving = isResolving, onDone = onDismiss)
        }
    }
}

@Composable
private fun CameraPreview(
    analyzer: ZxingBarcodeAnalyzer,
    onCameraReady: (Camera) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor: ExecutorService = remember { Executors.newSingleThreadExecutor() }
    val previewView =
        remember {
            PreviewView(context).apply {
                scaleType = PreviewView.ScaleType.FILL_CENTER
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            }
        }

    DisposableEffect(lifecycleOwner) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        var disposed = false
        providerFuture.addListener(
            {
                if (disposed) return@addListener
                val cameraProvider = runCatching { providerFuture.get() }.getOrNull() ?: return@addListener
                provider = cameraProvider
                val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                val analysis =
                    ImageAnalysis
                        .Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setResolutionSelector(
                            ResolutionSelector
                                .Builder()
                                .setResolutionStrategy(
                                    ResolutionStrategy(
                                        android.util.Size(ANALYSIS_WIDTH, ANALYSIS_HEIGHT),
                                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                                    ),
                                ).build(),
                        )
                        .build()
                        .also { it.setAnalyzer(executor, analyzer) }
                runCatching {
                    cameraProvider.unbindAll()
                    val bound =
                        cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            analysis,
                        )
                    onCameraReady(bound)
                }
            },
            ContextCompat.getMainExecutor(context),
        )
        onDispose {
            disposed = true
            provider?.unbindAll()
            executor.shutdown()
        }
    }

    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
}

@Composable
private fun ScannerViewfinder(
    windowRect: Rect,
    visualState: ScanVisualState,
    scale: Float,
    shakeOffsetPx: Float,
    ringProgress: Float,
) {
    val idleColor = PosPalette.FixedWhite
    val accent = MaterialTheme.colorScheme.secondary
    val lavender = MaterialTheme.colorScheme.tertiary
    val error = MaterialTheme.colorScheme.error
    val cornerColor by animateColorAsState(
        targetValue =
            when (visualState) {
                ScanVisualState.Idle -> idleColor
                ScanVisualState.Success -> OnlineGreen
                ScanVisualState.NotFound -> error
            },
        animationSpec = tween(FADE_MS),
        label = "scannerCorner",
    )
    val laser = rememberInfiniteTransition(label = "scannerLaser")
    val laserProgress by laser.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(LASER_DURATION_MS, easing = LinearEasing), RepeatMode.Reverse),
        label = "scannerLaserProgress",
    )

    Canvas(
        modifier =
            Modifier
                .fillMaxSize()
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen),
    ) {
        val rect = windowRect.translate(Offset(shakeOffsetPx, 0f))
        val radius = CornerRadius(WINDOW_RADIUS.toPx())
        drawRect(Color.Black.copy(alpha = SCRIM_ALPHA))
        drawRoundRect(
            color = Color.Transparent,
            topLeft = rect.topLeft,
            size = rect.size,
            cornerRadius = radius,
            blendMode = BlendMode.Clear,
        )

        if (visualState == ScanVisualState.Success) {
            drawRoundRect(
                color = OnlineGreen.copy(alpha = SUCCESS_TINT_ALPHA),
                topLeft = rect.topLeft,
                size = rect.size,
                cornerRadius = radius,
            )
        }
        if (ringProgress in 0.001f..0.999f) {
            drawCircle(
                color = OnlineGreen.copy(alpha = (1f - ringProgress) * RING_ALPHA),
                radius = rect.width * RING_MAX_RADIUS_FRACTION * ringProgress,
                center = rect.center,
                style = Stroke(width = RING_STROKE.toPx()),
            )
        }

        val scaled =
            Rect(
                left = rect.center.x - rect.width / 2 * scale,
                top = rect.center.y - rect.height / 2 * scale,
                right = rect.center.x + rect.width / 2 * scale,
                bottom = rect.center.y + rect.height / 2 * scale,
            )
        drawCornerBrackets(scaled, cornerColor)

        if (visualState == ScanVisualState.Idle) {
            val inset = LASER_INSET.toPx()
            val y = rect.top + inset + (rect.height - inset * 2) * laserProgress
            drawLine(
                brush =
                    Brush.horizontalGradient(
                        colors = listOf(Color.Transparent, accent, lavender, accent, Color.Transparent),
                        startX = rect.left + inset,
                        endX = rect.right - inset,
                    ),
                start = Offset(rect.left + inset, y),
                end = Offset(rect.right - inset, y),
                strokeWidth = LASER_STROKE.toPx(),
                cap = StrokeCap.Round,
            )
        }
    }
}

private fun DrawScope.drawCornerBrackets(
    rect: Rect,
    color: Color,
) {
    val length = CORNER_LENGTH.toPx()
    val stroke = Stroke(width = CORNER_STROKE.toPx(), cap = StrokeCap.Round)
    val r = WINDOW_RADIUS.toPx()
    val corners =
        listOf(
            Triple(rect.topLeft, 1f, 1f),
            Triple(Offset(rect.right, rect.top), -1f, 1f),
            Triple(Offset(rect.left, rect.bottom), 1f, -1f),
            Triple(rect.bottomRight, -1f, -1f),
        )
    corners.forEach { (corner, dx, dy) ->
        val path =
            Path().apply {
                moveTo(corner.x, corner.y + dy * length)
                lineTo(corner.x, corner.y + dy * r)
                quadraticTo(corner.x, corner.y, corner.x + dx * r, corner.y)
                lineTo(corner.x + dx * length, corner.y)
            }
        drawPath(path = path, color = color, style = stroke)
    }
}

@Composable
private fun ScannerTopBar(
    torchOn: Boolean,
    hasTorch: Boolean,
    onToggleTorch: () -> Unit,
    onClose: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .systemBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundGlassButton(onClick = onClose) {
            Icon(Icons.Default.Close, contentDescription = "Cerrar escáner", tint = PosPalette.FixedWhite)
        }
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Rounded.QrCodeScanner,
                contentDescription = null,
                tint = PosPalette.FixedWhite,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Escanear producto",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = PosPalette.FixedWhite,
            )
        }
        if (hasTorch) {
            RoundGlassButton(onClick = onToggleTorch, highlighted = torchOn) {
                Icon(
                    if (torchOn) Icons.Default.FlashOn else Icons.Default.FlashOff,
                    contentDescription = if (torchOn) "Apagar linterna" else "Encender linterna",
                    tint = if (torchOn) MaterialTheme.colorScheme.primary else PosPalette.FixedWhite,
                )
            }
        } else {
            Spacer(modifier = Modifier.size(GLASS_BUTTON_SIZE))
        }
    }
}

@Composable
private fun RoundGlassButton(
    onClick: () -> Unit,
    highlighted: Boolean = false,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = if (highlighted) PosPalette.FixedWhite else PosPalette.FixedBlack.copy(alpha = GLASS_ALPHA),
        modifier = Modifier.size(GLASS_BUTTON_SIZE),
    ) {
        IconButton(onClick = onClick) { content() }
    }
}

@Composable
private fun ScanFeedbackCard(feedback: BarcodeScanFeedback) {
    val product = feedback.product
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 12.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (product != null) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.errorContainer
                            },
                        ),
                contentAlignment = Alignment.Center,
            ) {
                if (product == null) {
                    Icon(
                        Icons.Rounded.SearchOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(28.dp),
                    )
                } else if (product.imageUrl.isNullOrBlank()) {
                    Icon(
                        Icons.Default.ShoppingCart,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp),
                    )
                } else {
                    AsyncImage(
                        model = product.imageUrl,
                        contentDescription = product.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (product != null) "Agregado al carrito" else "Producto no encontrado",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (product != null) OnlineGreen else MaterialTheme.colorScheme.error,
                )
                Text(
                    text = product?.name ?: "Código ${feedback.code}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (product == null) {
                    Text(
                        text = "Verifica que el código esté registrado en el catálogo",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (product != null) {
                Spacer(modifier = Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = formatMoney(product.price, LocalPriceDecimals.current),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = OnlineGreen.copy(alpha = 0.12f),
                    ) {
                        Text(
                            text = "+1",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = OnlineGreen,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScannerCartBar(
    cart: ScannerCartSummary,
    isResolving: Boolean,
    onDone: () -> Unit,
) {
    val bounce = remember { Animatable(1f) }
    var lastCount by remember { mutableStateOf(cart.itemCount) }
    LaunchedEffect(cart.itemCount) {
        if (cart.itemCount > lastCount) {
            bounce.snapTo(1f)
            bounce.animateTo(BADGE_BOUNCE_SCALE, tween(PULSE_IN_MS))
            bounce.animateTo(1f, spring(dampingRatio = Spring.DampingRatioHighBouncy))
        }
        lastCount = cart.itemCount
    }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.fillMaxWidth().height(64.dp),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.scale(bounce.value)) {
                Icon(Icons.Default.ShoppingCart, contentDescription = null, tint = PosPalette.FixedWhite)
                if (cart.itemCount > 0) {
                    Box(
                        modifier =
                            Modifier
                                .offset { IntOffset(BADGE_OFFSET_X, -BADGE_OFFSET_Y) }
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.tertiary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = cart.itemCount.coerceAtMost(MAX_BADGE_COUNT).toString(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = PosPalette.FixedWhite,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text =
                        when (cart.itemCount) {
                            0 -> "Carrito vacío"
                            1 -> "1 artículo"
                            else -> "${cart.itemCount} artículos"
                        },
                    style = MaterialTheme.typography.labelMedium,
                    color = PosPalette.FixedWhite.copy(alpha = 0.8f),
                )
                Text(
                    text = formatMoney(cart.total),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = PosPalette.FixedWhite,
                )
            }
            if (isResolving) {
                CircularProgressIndicator(
                    color = PosPalette.FixedWhite,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
            }
            Button(
                onClick = onDone,
                shape = RoundedCornerShape(14.dp),
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = PosPalette.FixedWhite,
                        contentColor = MaterialTheme.colorScheme.primary,
                    ),
                modifier = Modifier.height(48.dp),
            ) {
                Text("Listo", fontWeight = FontWeight.Bold)
            }
        }
    }
}

private fun formatMoney(
    value: Double,
    decimals: Int = PriceScale.DEFAULT,
): String = "$" + String.format(Locale.US, "%,.${decimals}f", value)

private val WINDOW_LIFT = 48.dp
private val WINDOW_RADIUS = 20.dp
private val CORNER_LENGTH = 34.dp
private val CORNER_STROKE = 4.dp
private val LASER_STROKE = 3.dp
private val LASER_INSET = 14.dp
private val RING_STROKE = 3.dp
private val CHECK_SIZE = 64.dp
private val GLASS_BUTTON_SIZE = 44.dp
private const val WINDOW_WIDTH_FRACTION = 0.82f
private const val WINDOW_ASPECT = 0.62f
private const val SCRIM_ALPHA = 0.58f
private const val SUCCESS_TINT_ALPHA = 0.18f
private const val RING_ALPHA = 0.9f
private const val RING_MAX_RADIUS_FRACTION = 0.75f
private const val GLASS_ALPHA = 0.45f
private const val PULSE_SCALE = 1.06f
private const val BADGE_BOUNCE_SCALE = 1.3f
private const val BADGE_OFFSET_X = 26
private const val BADGE_OFFSET_Y = 18
private const val MAX_BADGE_COUNT = 99
private const val SHAKE_DISTANCE = 10f
private const val SHAKE_STEP_MS = 60
private const val SHAKE_DURATION_MS = 300
private const val PULSE_IN_MS = 120
private const val RING_DURATION_MS = 650
private const val LASER_DURATION_MS = 1400
private const val FADE_MS = 180
private const val EXIT_MS = 220
private const val TONE_VOLUME = 70
private const val TONE_DURATION_MS = 120
private const val RESUME_SCAN_DELAY_MS = 1100L
private const val CARD_VISIBLE_MS = 2600L
private const val ANALYSIS_WIDTH = 1280
private const val ANALYSIS_HEIGHT = 720
