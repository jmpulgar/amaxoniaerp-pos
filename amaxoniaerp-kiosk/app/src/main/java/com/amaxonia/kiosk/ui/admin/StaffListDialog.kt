package com.amaxonia.kiosk.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.amaxonia.kiosk.R
import com.amaxonia.kiosk.ui.components.KioskButton
import com.amaxonia.kiosk.ui.components.KioskButtonStyle
import com.amaxonia.kiosk.ui.components.KioskTouchTarget
import com.amaxonia.kiosk.ui.theme.KioskDialog

/** Frame of the staff lists (payments to check, pending fiscal invoices). */
@Composable
internal fun StaffListDialog(
    title: String,
    help: String,
    error: String?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    items: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    KioskDialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = modifier.widthIn(max = 900.dp).padding(horizontal = 48.dp),
            shape = MaterialTheme.shapes.extraLarge,
            color = colors.surface,
            shadowElevation = 16.dp,
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(40.dp)) {
                Text(text = title, style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(12.dp))
                Text(text = help, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                error?.let {
                    Spacer(Modifier.height(12.dp))
                    Text(text = it, style = MaterialTheme.typography.bodyMedium, color = colors.error)
                }
                Spacer(Modifier.height(24.dp))
                Column(
                    modifier = Modifier.heightIn(max = 1000.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    content = items,
                )
                Spacer(Modifier.height(28.dp))
                KioskButton(
                    text = stringResource(R.string.admin_close),
                    onClick = onDismiss,
                    style = KioskButtonStyle.Secondary,
                    height = KioskTouchTarget,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
internal fun StaffListCard(
    title: String,
    subtitle: String,
    actions: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.medium, color = colors.surfaceVariant) {
        Column(modifier = Modifier.fillMaxWidth().padding(28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(text = title, style = MaterialTheme.typography.headlineSmall)
            Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            actions()
        }
    }
}
