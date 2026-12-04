package com.amaxonia.pos.ui.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PointOfSale
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amaxonia.pos.R
import com.amaxonia.pos.ui.theme.PosExtraShapes
import com.amaxonia.pos.ui.theme.PosPalette

data class DrawerEntry(
    val icon: ImageVector,
    val label: String,
    val isSelected: Boolean = false,
    val onClick: () -> Unit,
)

data class DrawerSection(
    val title: String,
    val items: List<DrawerEntry>,
)

/** Colores del sidebar tomados de la marca del flavor (Flow ERP: índigo, azul, lavanda). */
private data class DrawerPalette(
    val base: Color,
    val accent: Color,
    val highlight: Color,
)

@Composable
private fun drawerPalette() =
    DrawerPalette(
        base = colorResource(R.color.brand_gradient_start),
        accent = colorResource(R.color.brand_gradient_mid),
        highlight = colorResource(R.color.brand_gradient_end),
    )

@Composable
fun PosDrawerContent(
    sucursalName: String,
    cajaName: String,
    sections: List<DrawerSection>,
    onChangeCaja: () -> Unit,
    onLogout: () -> Unit,
) {
    val palette = drawerPalette()
    ModalDrawerSheet(
        drawerContainerColor = palette.base,
        drawerContentColor = PosPalette.FixedWhite,
        modifier = Modifier.width(304.dp).fillMaxHeight(),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Un único resplandor suave de marca en la esquina superior; el resto es color sólido.
            Canvas(modifier = Modifier.fillMaxWidth().height(260.dp)) {
                drawCircle(
                    brush =
                        Brush.radialGradient(
                            colors = listOf(palette.accent.copy(alpha = GLOW_ALPHA), Color.Transparent),
                            center = Offset(size.width, 0f),
                            radius = size.width * GLOW_RADIUS_FRACTION,
                        ),
                    radius = size.width * GLOW_RADIUS_FRACTION,
                    center = Offset(size.width, 0f),
                )
            }
            Column(modifier = Modifier.fillMaxSize()) {
                DrawerHeader(
                    sucursalName = sucursalName,
                    cajaName = cajaName,
                    palette = palette,
                    onChangeCaja = onChangeCaja,
                )
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 8.dp),
                ) {
                    sections.forEach { section ->
                        Text(
                            text = section.title,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = PosPalette.FixedWhite.copy(alpha = SECTION_ALPHA),
                            modifier = Modifier.padding(start = 28.dp, top = 18.dp, bottom = 6.dp),
                        )
                        section.items.forEach { entry -> DrawerItem(entry = entry, palette = palette) }
                    }
                }
                OutlinedButton(
                    onClick = onLogout,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, PosPalette.FixedWhite.copy(alpha = OUTLINE_ALPHA)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = PosPalette.FixedWhite),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 16.dp)
                            .height(48.dp),
                ) {
                    Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Cerrar sesión", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun DrawerHeader(
    sucursalName: String,
    cajaName: String,
    palette: DrawerPalette,
    onChangeCaja: () -> Unit,
) {
    Column(modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier =
                    Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(PosPalette.FixedWhite),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(id = R.drawable.brand_mark),
                    contentDescription = stringResource(R.string.brand_logo_description),
                    modifier = Modifier.size(32.dp),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.brand_name),
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = PosPalette.FixedWhite,
                modifier = Modifier.weight(1f),
            )
            Surface(shape = PosExtraShapes.Pill, color = palette.highlight) {
                Text(
                    "Pro+",
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                    color = PosPalette.FixedWhite,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
        Spacer(modifier = Modifier.height(22.dp))
        if (sucursalName.isNotBlank()) {
            Text(
                text = sucursalName,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                color = PosPalette.FixedWhite,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(12.dp))
        }
        Surface(
            color = PosPalette.FixedWhite.copy(alpha = CARD_ALPHA),
            border = BorderStroke(1.dp, PosPalette.FixedWhite.copy(alpha = CARD_BORDER_ALPHA)),
            shape = RoundedCornerShape(14.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onChangeCaja),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(palette.accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.PointOfSale,
                        contentDescription = null,
                        tint = PosPalette.FixedWhite,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Caja activa",
                        style = MaterialTheme.typography.labelSmall,
                        color = PosPalette.FixedWhite.copy(alpha = SECTION_ALPHA),
                    )
                    Text(
                        text = cajaName.ifBlank { "Seleccionar caja" },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = PosPalette.FixedWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    Icons.Default.KeyboardArrowDown,
                    contentDescription = "Cambiar caja",
                    tint = PosPalette.FixedWhite.copy(alpha = ICON_ALPHA),
                )
            }
        }
    }
}

@Composable
private fun DrawerItem(
    entry: DrawerEntry,
    palette: DrawerPalette,
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 1.dp)
                .clip(shape)
                .background(if (entry.isSelected) PosPalette.FixedWhite.copy(alpha = SELECTED_ALPHA) else Color.Transparent)
                .clickable(onClick = entry.onClick)
                .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Indicador lateral lavanda para la pantalla actual.
        Box(
            modifier =
                Modifier
                    .width(3.dp)
                    .height(20.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (entry.isSelected) palette.highlight else Color.Transparent),
        )
        Spacer(modifier = Modifier.width(13.dp))
        Icon(
            entry.icon,
            contentDescription = null,
            tint = if (entry.isSelected) palette.highlight else PosPalette.FixedWhite.copy(alpha = ICON_ALPHA),
            modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = entry.label,
            color = PosPalette.FixedWhite.copy(alpha = if (entry.isSelected) 1f else LABEL_ALPHA),
            fontSize = 15.sp,
            fontWeight = if (entry.isSelected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private const val GLOW_ALPHA = 0.45f
private const val GLOW_RADIUS_FRACTION = 0.95f
private const val SECTION_ALPHA = 0.55f
private const val OUTLINE_ALPHA = 0.3f
private const val CARD_ALPHA = 0.08f
private const val CARD_BORDER_ALPHA = 0.14f
private const val ICON_ALPHA = 0.8f
private const val LABEL_ALPHA = 0.92f
private const val SELECTED_ALPHA = 0.12f
