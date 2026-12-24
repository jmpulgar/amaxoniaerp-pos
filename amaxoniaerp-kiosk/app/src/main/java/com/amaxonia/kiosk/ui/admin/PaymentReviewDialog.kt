package com.amaxonia.kiosk.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.amaxonia.kiosk.R
import com.amaxonia.kiosk.data.db.PendingPayment
import com.amaxonia.kiosk.ui.components.KioskButton
import com.amaxonia.kiosk.ui.components.KioskButtonStyle
import com.amaxonia.kiosk.ui.components.KioskTouchTarget
import com.amaxonia.kiosk.ui.theme.KioskDialog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val MAX_REFERENCE_LENGTH = 20

/** Card charges without an answer: the staff compares each one with the terminal and settles it. */
@Composable
fun PaymentReviewDialog(
    uiState: PaymentReviewUiState,
    onCharged: (PendingPayment, String) -> Unit,
    onNotCharged: (PendingPayment) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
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
                Text(text = stringResource(R.string.admin_review_title), style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(12.dp))
                Text(
                    text =
                        stringResource(
                            if (uiState.payments.isEmpty()) R.string.admin_review_empty else R.string.admin_review_help,
                        ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
                uiState.error?.let {
                    Spacer(Modifier.height(12.dp))
                    Text(text = it, style = MaterialTheme.typography.bodyMedium, color = colors.error)
                }
                Spacer(Modifier.height(24.dp))
                Column(
                    modifier = Modifier.heightIn(max = 1000.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    uiState.payments.forEach { payment ->
                        PaymentReviewCard(
                            payment = payment,
                            enabled = !uiState.isBusy,
                            onCharged = { reference -> onCharged(payment, reference) },
                            onNotCharged = { onNotCharged(payment) },
                        )
                    }
                }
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

/** The reference printed on the terminal's voucher is required to register a charge as paid. */
@Composable
private fun PaymentReviewCard(
    payment: PendingPayment,
    enabled: Boolean,
    onCharged: (String) -> Unit,
    onNotCharged: () -> Unit,
) {
    var reference by remember(payment.orderId) { mutableStateOf("") }
    val time = remember(payment.createdAt) { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(Date(payment.createdAt)) }
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(modifier = Modifier.fillMaxWidth().padding(28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                text = listOf(payment.orderNumber.orEmpty(), payment.chargeText ?: payment.amount).joinToString(" · "),
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(text = time, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                value = reference,
                onValueChange = { reference = it.trim().take(MAX_REFERENCE_LENGTH) },
                label = { Text(stringResource(R.string.admin_review_reference)) },
                singleLine = true,
                textStyle = MaterialTheme.typography.titleLarge,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                KioskButton(
                    text = stringResource(R.string.admin_review_charged),
                    onClick = { onCharged(reference) },
                    enabled = enabled && reference.isNotBlank(),
                    height = KioskTouchTarget,
                    modifier = Modifier.weight(1f),
                )
                KioskButton(
                    text = stringResource(R.string.admin_review_not_charged),
                    onClick = onNotCharged,
                    enabled = enabled,
                    style = KioskButtonStyle.Secondary,
                    height = KioskTouchTarget,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
