package com.amaxonia.kiosk.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import com.amaxonia.kiosk.core.money.Money
import com.amaxonia.kiosk.core.network.KioskFiscalPendingDto
import com.amaxonia.kiosk.domain.fiscal.PendingFiscalInvoice
import com.amaxonia.kiosk.ui.components.KioskButton
import com.amaxonia.kiosk.ui.components.KioskButtonStyle
import com.amaxonia.kiosk.ui.components.KioskTouchTarget
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val MAX_FISCAL_NUMBER_LENGTH = 8
private val SaleTime = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")

/** Registered sales without fiscal number: the staff prints them once the printer works again. */
@Composable
fun FiscalPendingDialog(
    uiState: FiscalPendingUiState,
    onPrint: (PendingFiscalInvoice) -> Unit,
    onCameOut: (PendingFiscalInvoice, String) -> Unit,
    onNotOut: (PendingFiscalInvoice) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    StaffListDialog(
        title = stringResource(R.string.admin_fiscal_title),
        help = stringResource(if (uiState.invoices.isEmpty()) R.string.admin_fiscal_empty else R.string.admin_fiscal_help),
        error = uiState.error,
        onDismiss = onDismiss,
        modifier = modifier,
    ) {
        uiState.invoices.forEach { invoice ->
            StaffListCard(title = invoice.sale.title(), subtitle = invoice.sale.time()) {
                if (invoice.lost) {
                    LostInvoiceActions(
                        invoice = invoice,
                        enabled = !uiState.isBusy,
                        onCameOut = { number -> onCameOut(invoice, number) },
                        onNotOut = { onNotOut(invoice) },
                    )
                } else {
                    KioskButton(
                        text = stringResource(R.string.admin_fiscal_print),
                        onClick = { onPrint(invoice) },
                        enabled = !uiState.isBusy,
                        height = KioskTouchTarget,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/** Printing it again without looking could leave two fiscal invoices for the same sale. */
@Composable
private fun LostInvoiceActions(
    invoice: PendingFiscalInvoice,
    enabled: Boolean,
    onCameOut: (String) -> Unit,
    onNotOut: () -> Unit,
) {
    var number by remember(invoice.sale.orderId) { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = stringResource(R.string.admin_fiscal_lost),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
        OutlinedTextField(
            value = number,
            onValueChange = { number = it.filter(Char::isDigit).take(MAX_FISCAL_NUMBER_LENGTH) },
            label = { Text(stringResource(R.string.admin_fiscal_number)) },
            singleLine = true,
            textStyle = MaterialTheme.typography.titleLarge,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            KioskButton(
                text = stringResource(R.string.admin_fiscal_came_out),
                onClick = { onCameOut(number) },
                enabled = enabled && number.isNotEmpty(),
                height = KioskTouchTarget,
                modifier = Modifier.weight(1f),
            )
            KioskButton(
                text = stringResource(R.string.admin_fiscal_not_out),
                onClick = onNotOut,
                enabled = enabled,
                style = KioskButtonStyle.Secondary,
                height = KioskTouchTarget,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

private fun KioskFiscalPendingDto.title(): String {
    val symbol = charge?.let { "${it.currency} " }.orEmpty()
    val amount = Money.fromString(charge?.amount ?: total).toDisplayString(symbol)
    return "$orderNumber · $amount"
}

private fun KioskFiscalPendingDto.time(): String =
    runCatching { SaleTime.format(Instant.parse(createdAt).atZone(ZoneId.systemDefault())) }.getOrDefault(createdAt)
