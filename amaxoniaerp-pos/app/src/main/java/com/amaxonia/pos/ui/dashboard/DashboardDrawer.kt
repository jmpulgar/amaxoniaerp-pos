package com.amaxonia.pos.ui.dashboard

import com.amaxonia.pos.ui.common.components.pressScale
import androidx.compose.runtime.remember
import androidx.compose.material3.ripple
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amaxonia.pos.R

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

/** Colores de marca del flavor (Flow ERP: índigo, azul, lavanda). */
private data class DrawerPalette(
    val indigo: Color,
    val blue: Color,
    val lavender: Color,
    /** Color de acento legible sobre la superficie: índigo en claro, lavanda en oscuro. */
    val accent: Color,
)

@Composable
private fun drawerPalette(): DrawerPalette {
    val indigo = colorResource(R.color.brand_gradient_start)
    val lavender = colorResource(R.color.brand_gradient_end)
    val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < DARK_SURFACE_LUMINANCE
    return DrawerPalette(
        indigo = indigo,
        blue = colorResource(R.color.brand_gradient_mid),
        lavender = lavender,
        accent = if (isDarkSurface) lavender else indigo,
    )
}

/**
 * Sidebar minimalista: superficie clara, logo a color, una línea fina con el
 * degradado de la marca como firma y el ítem activo resaltado en índigo.
 */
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
        drawerContainerColor = MaterialTheme.colorScheme.surface,
        drawerContentColor = MaterialTheme.colorScheme.onSurface,
        drawerShape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp),
        modifier = Modifier.width(300.dp).fillMaxHeight(),
    ) {
        DrawerBrandHeader(palette = palette)
        DrawerCajaCard(
            sucursalName = sucursalName,
            cajaName = cajaName,
            palette = palette,
            onClick = onChangeCaja,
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
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = SECTION_ALPHA),
                    modifier = Modifier.padding(start = 28.dp, top = 18.dp, bottom = 4.dp),
                )
                section.items.forEach { entry -> DrawerItem(entry = entry, palette = palette) }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = DIVIDER_ALPHA))
        DrawerItem(
            entry = DrawerEntry(Icons.AutoMirrored.Filled.ExitToApp, "Cerrar sesión", onClick = onLogout),
            palette = palette,
            modifier = Modifier.padding(vertical = 10.dp),
        )
    }
}

@Composable
private fun DrawerBrandHeader(palette: DrawerPalette) {
    Column(modifier = Modifier.padding(start = 24.dp, end = 20.dp, top = 24.dp, bottom = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(id = R.drawable.brand_mark),
                contentDescription = stringResource(R.string.brand_logo_description),
                modifier = Modifier.size(34.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.brand_name),
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                color = palette.accent,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "POS",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = palette.lavender,
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.lavender.copy(alpha = TAG_BG_ALPHA))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        // Firma de la marca: línea fina con el degradado índigo → azul → lavanda.
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(Brush.horizontalGradient(listOf(palette.indigo, palette.blue, palette.lavender))),
        )
    }
}

@Composable
private fun DrawerCajaCard(
    sucursalName: String,
    cajaName: String,
    palette: DrawerPalette,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = palette.accent.copy(alpha = CARD_BG_ALPHA),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (cajaName.isBlank()) palette.lavender else STATUS_OPEN),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = sucursalName.ifBlank { "Sucursal" },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = cajaName.ifBlank { "Seleccionar caja" },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                Icons.Default.UnfoldMore,
                contentDescription = "Cambiar caja",
                tint = palette.accent.copy(alpha = ICON_MUTED_ALPHA),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun DrawerItem(
    entry: DrawerEntry,
    palette: DrawerPalette,
    modifier: Modifier = Modifier,
) {
    val selected = entry.isSelected
    val contentColor = if (selected) palette.accent else MaterialTheme.colorScheme.onSurface
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 1.dp)
                .pressScale(interactionSource, pressedScale = DRAWER_PRESSED_SCALE)
                .clip(RoundedCornerShape(12.dp))
                .background(if (selected) palette.accent.copy(alpha = SELECTED_ALPHA) else Color.Transparent)
                .clickable(interactionSource = interactionSource, indication = ripple(), onClick = entry.onClick)
                .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            entry.icon,
            contentDescription = null,
            tint = if (selected) palette.accent else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = entry.label,
            color = contentColor,
            fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Box(
                modifier =
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(palette.lavender),
            )
        }
    }
}

private const val DARK_SURFACE_LUMINANCE = 0.5f
private val STATUS_OPEN = Color(0xFF22C55E)
private const val SECTION_ALPHA = 0.8f
private const val DIVIDER_ALPHA = 0.6f
private const val TAG_BG_ALPHA = 0.16f
private const val CARD_BG_ALPHA = 0.06f
private const val ICON_MUTED_ALPHA = 0.7f
private const val SELECTED_ALPHA = 0.09f
private const val DRAWER_PRESSED_SCALE = 0.97f
