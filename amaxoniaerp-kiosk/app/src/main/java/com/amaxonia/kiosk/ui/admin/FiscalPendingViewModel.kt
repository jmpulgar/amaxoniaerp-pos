package com.amaxonia.kiosk.ui.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.amaxonia.kiosk.domain.fiscal.FiscalInvoiceResult
import com.amaxonia.kiosk.domain.fiscal.FiscalInvoiceUseCase
import com.amaxonia.kiosk.domain.fiscal.PendingFiscalInvoice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FiscalPendingUiState(
    val invoices: List<PendingFiscalInvoice> = emptyList(),
    val isBusy: Boolean = false,
    val error: String? = null,
)

/** Staff list of sales whose fiscal invoice was not printed (printer off, no paper, no network). */
class FiscalPendingViewModel(
    private val fiscalInvoices: FiscalInvoiceUseCase,
) : ViewModel() {
    private val _uiState = MutableStateFlow(FiscalPendingUiState())
    val uiState: StateFlow<FiscalPendingUiState> = _uiState.asStateFlow()

    fun refresh() = run { null }

    fun print(invoice: PendingFiscalInvoice) = run { fiscalInvoices.print(invoice.sale.orderId) }

    fun confirmPrinted(
        invoice: PendingFiscalInvoice,
        fiscalNumber: String,
    ) = run { fiscalInvoices.confirmPrinted(invoice.sale.orderId, fiscalNumber) }

    fun confirmNotPrinted(invoice: PendingFiscalInvoice) = run { fiscalInvoices.confirmNotPrinted(invoice.sale.orderId) }

    private fun run(action: suspend () -> FiscalInvoiceResult?) {
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(isBusy = true, error = null) }
        viewModelScope.launch {
            val problem = (action() as? FiscalInvoiceResult.Pending)?.message
            val pending = fiscalInvoices.pending()
            _uiState.update { state ->
                FiscalPendingUiState(
                    invoices = pending.getOrDefault(state.invoices),
                    error = problem ?: pending.exceptionOrNull()?.message,
                )
            }
        }
    }
}
