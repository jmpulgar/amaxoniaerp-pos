package com.amaxonia.pos.ui.dashboard

import com.amaxonia.pos.domain.model.CartItem
import com.amaxonia.pos.domain.model.Client
import com.amaxonia.pos.domain.model.ClientBranch
import com.amaxonia.pos.domain.model.Product
import com.amaxonia.pos.domain.model.Promocion
import com.amaxonia.pos.domain.model.caja.Caja
import com.amaxonia.pos.domain.model.caja.CajaSessionStatus
import com.amaxonia.pos.domain.model.caja.CashCloseTicketPayload
import com.amaxonia.pos.domain.model.options.ProductComposition
import com.amaxonia.pos.domain.model.options.ProductOptionGroup
import com.amaxonia.pos.domain.model.seller.Seller
import com.amaxonia.pos.domain.repository.Department

enum class ProductViewMode {
    GRID,
    LIST,
}

data class AutomaticCloseTicketOffer(
    val payload: CashCloseTicketPayload?,
    val unavailableReason: String? = null,
)

enum class ItemTypeFilter(val label: String) {
    ALL("Todos"),
    PRODUCT("Productos"),
    SERVICE("Servicios"),
}

data class DashboardProduct(
    val id: String,
    val name: String,
    val price: Double,
    val taxRate: Double = 0.0,
    val isExempt: Boolean = false,
    val imageUrl: String? = null,
    val category: String = "General",
    val code: String? = null,
    val sku: String? = null,
    val barcode: String? = null,
    val isService: Boolean = false,
    val sourceProduct: Product? = null,
    val hasOptions: Boolean = false,
)

/**
 * Resultado del último escaneo por cámara. [id] cambia en cada escaneo para que la UI
 * reproduzca la animación aunque se repita el mismo código.
 */
data class BarcodeScanFeedback(
    val id: Long,
    val code: String,
    val product: DashboardProduct?,
)

data class DashboardState(
    val products: List<DashboardProduct> = emptyList(),
    val bestSellers: List<DashboardProduct> = emptyList(),
    // --- CAMBIOS PARA EL CARRITO ---
    val cartItems: List<CartItem> = emptyList(),
    val cartTotal: Double = 0.0,
    val cartItemCount: Int = 0,
    // -------------------------------
    // --- NUEVO CAMPO ---
    val selectedClient: Client? = null,
    val clientSucursales: List<ClientBranch> = emptyList(),
    val selectedClientSucursal: ClientBranch? = null,
    val currentSeller: Seller? = null,
    val availableSellers: List<Seller> = emptyList(),
    val allowChangeSeller: Boolean = false,
    val cajaPrincipalNombre: String = "Caja no seleccionada",
    val activeCajaId: String? = null,
    val sucursalNombre: String = "Sucursal",
    val almacenNombre: String = "Almacén principal",
    // -------------------
    // --- CAJA STATE ---
    val availableCajas: List<Caja> = emptyList(),
    val isLoadingCajas: Boolean = false,
    val showCajaSelector: Boolean = false,
    val hasActiveCaja: Boolean = false,
    val cajaSession: CajaSessionStatus = CajaSessionStatus.VERIFICANDO,
    val cajaFechaApertura: String? = null,
    val isCajaDiaAnterior: Boolean = false,
    val showAvisoCajaAnterior: Boolean = false,
    val isRenovandoCaja: Boolean = false,
    val showAperturaPrompt: Boolean = false,
    val aperturaCandidate: Caja? = null,
    // -------------------
    val selectedCategory: String = "Todos los productos",
    val departments: List<Department> = emptyList(),
    val selectedDepartmentId: Int? = null,
    val selectedItemType: ItemTypeFilter = ItemTypeFilter.ALL,
    val showDepartmentPicker: Boolean = false,
    val isFilterModalOpen: Boolean = false,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val page: Int = 1,
    val endOfListReached: Boolean = false,
    val isLoadingBestSellers: Boolean = false,
    val searchQuery: String = "",
    val isSearchOpen: Boolean = false,
    val viewMode: ProductViewMode = ProductViewMode.GRID,
    val bottomSelected: Int = 0,
    val error: String? = null,
    val manualEntryValue: String = "",
    val promotionOptions: List<Promocion> = emptyList(),
    val pendingPromotionProduct: DashboardProduct? = null,
    val showPromotionChoice: Boolean = false,
    val promotionMessage: String? = null,
    val isScanningBarcode: Boolean = false,
    val scanFeedback: BarcodeScanFeedback? = null,
    val quantityPickerProduct: DashboardProduct? = null,
    val productOptionsProduct: DashboardProduct? = null,
    val productOptionsGroups: List<ProductOptionGroup> = emptyList(),
    val isLoadingProductOptions: Boolean = false,
    val productOptionsError: String? = null,
    // --- AUTO-CLOSE ---
    val autoCloseMessage: String? = null,
    val automaticCloseTicketOffer: AutomaticCloseTicketOffer? = null,
    val isPrintingAutomaticCloseTicket: Boolean = false,
) {
    val isInitialProductLoading: Boolean
        get() = isLoading && products.isEmpty()

    val isInitialBestSellersLoading: Boolean
        get() = isLoadingBestSellers && bottomSelected == 1 && bestSellers.isEmpty()

    val activeFilterCount: Int
        get() {
            var count = 0
            if (selectedDepartmentId != null) count++
            if (selectedItemType != ItemTypeFilter.ALL) count++
            return count
        }

    val hasActiveFilters: Boolean
        get() = activeFilterCount > 0
}

sealed interface DashboardUiAction

sealed interface DashboardCajaUiAction : DashboardUiAction {
    data class Fetch(
        val forceShowSelector: Boolean = false,
    ) : DashboardCajaUiAction

    data class SelectAndOpen(
        val caja: Caja,
        val openingAmount: Double,
    ) : DashboardCajaUiAction

    data class SetSelectorVisible(
        val show: Boolean,
    ) : DashboardCajaUiAction

    /** Selecciona una caja desde el selector y sincroniza su estado de sesión. */
    data class SelectCaja(
        val caja: Caja,
    ) : DashboardCajaUiAction

    /** Solicita mostrar el diálogo de apertura para la [caja] indicada. */
    data class RequestApertura(
        val caja: Caja,
    ) : DashboardCajaUiAction

    /** Solicita aperturar la caja actualmente seleccionada (CTA del banner de estado). */
    data object RequestAperturaActive : DashboardCajaUiAction

    /** Confirma la apertura de la [caja] con el [openingAmount] indicado. */
    data class ConfirmApertura(
        val caja: Caja,
        val openingAmount: Double,
    ) : DashboardCajaUiAction

    data object DismissApertura : DashboardCajaUiAction

    data object DismissAutoCloseMessage : DashboardCajaUiAction

    data object PrintAutomaticCloseTicket : DashboardCajaUiAction

    data object DismissAutomaticCloseTicket : DashboardCajaUiAction

    data object DismissAvisoCajaAnterior : DashboardCajaUiAction
    data object RenovarCajaDiaAnterior : DashboardCajaUiAction
}

sealed interface DashboardSaleUiAction : DashboardUiAction {
    sealed interface Product : DashboardSaleUiAction

    sealed interface Manual : DashboardSaleUiAction

    sealed interface Session : DashboardSaleUiAction

    data class AddProduct(
        val product: DashboardProduct,
        val quantity: Int = 1,
    ) : Product

    data class ShowQuantityPicker(
        val product: DashboardProduct,
    ) : Product

    data object DismissQuantityPicker : Product

    data class ConfirmProductQuantity(
        val product: DashboardProduct,
        val quantity: Int,
    ) : Product

    data class AddProductIndividualFromPromotionChoice(
        val quantity: Int = 1,
    ) : Product

    data class AddPromotionFromChoice(
        val promotion: Promocion,
        val times: Int = 1,
    ) : Product

    data object DismissPromotionChoice : Product

    data object ClearPromotionMessage : Product

    data class OpenProductOptions(
        val product: DashboardProduct,
    ) : Product

    data object DismissProductOptions : Product

    data class ConfirmProductOptions(
        val product: DashboardProduct,
        val quantity: Int,
        val composition: ProductComposition,
    ) : Product

    data class ManualKey(
        val key: String,
    ) : Manual

    data object ManualClear : Manual

    data object ManualBackspace : Manual

    data object ManualSubmit : Manual

    data object StartNewOrder : Session

    data class SelectSeller(
        val sellerId: Int,
    ) : Session

    data object Checkout : DashboardSaleUiAction

    /** Código leído por la cámara: busca el producto y lo agrega al carrito. */
    data class ScanBarcode(
        val code: String,
    ) : DashboardSaleUiAction
}

sealed interface DashboardUiEffect {
    data object NavigateToCart : DashboardUiEffect
}

sealed interface DashboardCatalogUiAction : DashboardUiAction {
    sealed interface Paging : DashboardCatalogUiAction

    sealed interface Search : DashboardCatalogUiAction

    sealed interface View : DashboardCatalogUiAction

    sealed interface Department : DashboardCatalogUiAction

    sealed interface Filter : DashboardCatalogUiAction

    data object LoadMoreProducts : Paging

    data object ToggleSearch : Search

    data class SetSearchQuery(
        val value: String,
    ) : Search

    data object ToggleViewMode : View

    data class SetBottomSelected(
        val index: Int,
    ) : View

    data object Retry : Paging

    data object RefreshCatalog : Paging

    data class SetDepartmentPicker(
        val show: Boolean,
    ) : Department

    data class SelectDepartment(
        val departmentId: Int?,
    ) : Department

    data class SetFilterModalOpen(
        val open: Boolean,
    ) : Filter

    data class SelectItemType(
        val type: ItemTypeFilter,
    ) : Filter

    data object ClearFilters : Filter

    data class ApplyFilters(
        val departmentId: Int?,
        val itemType: ItemTypeFilter,
    ) : Filter
}
