package com.amaxonia.pos.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class DashboardViewModel(
    private val catalogCoordinator: DashboardCatalogCoordinator,
    private val cartCoordinator: DashboardCartCoordinator,
    private val cajaCoordinator: DashboardCajaCoordinator,
) : ViewModel() {
    private val mutableState = MutableStateFlow(DashboardState())
    val state: StateFlow<DashboardState> = mutableState.asStateFlow()

    private val mutableEffects = MutableSharedFlow<DashboardUiEffect>(extraBufferCapacity = 1)
    val effects: SharedFlow<DashboardUiEffect> = mutableEffects.asSharedFlow()

    init {
        catalogCoordinator.start(viewModelScope, mutableState)
        cartCoordinator.start(viewModelScope, mutableState)
        cajaCoordinator.start(viewModelScope, mutableState)
    }

    fun onAction(action: DashboardUiAction) {
        when (action) {
            is DashboardCatalogUiAction -> catalogCoordinator.onAction(action, viewModelScope, mutableState)
            is DashboardCajaUiAction -> cajaCoordinator.onAction(action, viewModelScope, mutableState)
            DashboardSaleUiAction.Checkout -> {
                if (cajaCoordinator.canProceed(viewModelScope, mutableState)) {
                    mutableEffects.tryEmit(DashboardUiEffect.NavigateToCart)
                }
            }
            is DashboardSaleUiAction.ScanBarcode -> onBarcodeScanned(action.code)
            is DashboardSaleUiAction -> cartCoordinator.onAction(action, viewModelScope, mutableState)
        }
    }

    private fun onBarcodeScanned(code: String) {
        val trimmed = code.trim()
        if (trimmed.isEmpty() || mutableState.value.isScanningBarcode) return
        mutableState.update { it.copy(isScanningBarcode = true) }
        viewModelScope.launch {
            // UPC-A (12 dígitos) se lee a veces como EAN-13 con un 0 inicial.
            val product =
                catalogCoordinator.findByBarcode(trimmed)
                    ?: trimmed
                        .takeIf { it.length == EAN13_LENGTH && it.startsWith('0') }
                        ?.let { catalogCoordinator.findByBarcode(it.drop(1)) }
            if (product != null && !cajaCoordinator.canProceed(viewModelScope, mutableState)) {
                // Sin caja abierta: el coordinador ya abrió el selector/apertura; no se reporta como agregado.
                mutableState.update { it.copy(isScanningBarcode = false) }
                return@launch
            }
            if (product != null) {
                cartCoordinator.onAction(DashboardSaleUiAction.AddProduct(product), viewModelScope, mutableState)
            }
            mutableState.update {
                it.copy(
                    isScanningBarcode = false,
                    scanFeedback = BarcodeScanFeedback(id = System.nanoTime(), code = trimmed, product = product),
                )
            }
        }
    }

    private companion object {
        const val EAN13_LENGTH = 13
    }
}
