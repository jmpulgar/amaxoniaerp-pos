package com.amaxonia.pos.ui.products

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Store
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.amaxonia.pos.composition.AppGraph
import com.amaxonia.pos.core.logging.SafeLog
import com.amaxonia.pos.domain.model.ProductStock
import com.amaxonia.pos.domain.model.ProductWarehouseStock
import com.amaxonia.pos.ui.common.injectedViewModel
import com.amaxonia.pos.ui.common.unitPriceText
import com.amaxonia.pos.ui.theme.PosPalette

/**
 * Listado de productos del POS (búsqueda + consulta de stock).
 *
 * D1 (ADR-007 / PLAN §0): el catálogo se administra EXCLUSIVAMENTE desde el
 * ERP/web. Este screen es de solo lectura: sin alta ni edición de productos.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductListScreen(
    viewModel: ProductListViewModel =
        injectedViewModel {
            AppGraph.products.productListViewModel()
        },
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    var selectedStock by remember { mutableStateOf<ProductStock?>(null) }

    val reachedBottom: Boolean by remember {
        derivedStateOf {
            val lastVisibleItem = listState.layoutInfo.visibleItemsInfo.lastOrNull()
            lastVisibleItem?.index != 0 && lastVisibleItem?.index == listState.layoutInfo.totalItemsCount - 1
        }
    }

    LaunchedEffect(reachedBottom) {
        if (reachedBottom) viewModel.loadMoreProducts()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { ProductsTopBar(onBack = onBack) },
    ) { padding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp),
        ) {
            ProductListErrorCard(error = state.error, onRetry = viewModel::retry)
            ProductSearchField(
                value = state.searchQuery,
                onValueChange = viewModel::onSearchQueryChange,
            )
            if (state.isLoading && state.products.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            } else {
                ProductListItems(
                    state = state,
                    viewModel = viewModel,
                    listState = listState,
                    onSelectStock = { stock -> selectedStock = stock },
                )
            }
        }

        selectedStock?.let { stock ->
            ProductStockDialog(
                stock = stock,
                onDismiss = { selectedStock = null },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProductsTopBar(onBack: () -> Unit) {
    TopAppBar(
        title = { Text("Inventario", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver", tint = MaterialTheme.colorScheme.primary)
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
    )
}

@Composable
private fun ProductListErrorCard(
    error: String?,
    onRetry: () -> Unit,
) {
    if (error == null) return
    Card(
        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                error,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            TextButton(onClick = onRetry) {
                Text("Reintentar")
            }
        }
    }
}

@Composable
private fun ProductSearchField(
    value: String,
    onValueChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
        placeholder = { Text("Buscar producto, referencia o código") },
        leadingIcon = { Icon(Icons.Default.Search, null) },
        shape = RoundedCornerShape(12.dp),
        colors =
            OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            ),
    )
}

@Composable
private fun ProductListItems(
    state: ProductListState,
    viewModel: ProductListViewModel,
    listState: LazyListState,
    onSelectStock: (ProductStock) -> Unit,
) {
    LazyColumn(
        state = listState,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 80.dp),
    ) {
        items(state.products, key = { it.id }) { product ->
            LaunchedEffect(product.id) {
                viewModel.ensureStockLoaded(product.id)
            }
            val imageUrl = viewModel.getProductImageUrl(product.photoUrl)
            ProductItem(
                product = product,
                imageUrl = imageUrl,
                stock = state.stockByProductId[product.id],
                isStockLoading = state.loadingStockIds.contains(product.id),
                actions =
                    ProductItemActions(
                        onStockClick = {
                            val stock = state.stockByProductId[product.id]
                            if (stock != null) onSelectStock(stock)
                        },
                    ),
            )
        }
        if (state.isLoading) {
            item {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

/** Acciones de la tarjeta de producto en la lista. */
class ProductItemActions(
    val onStockClick: () -> Unit,
)

@Composable
fun ProductItem(
    product: com.amaxonia.pos.domain.model.Product,
    imageUrl: String,
    stock: ProductStock?,
    isStockLoading: Boolean,
    actions: ProductItemActions,
) {
    val onStockClick = actions.onStockClick
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(1.dp),
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(60.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                if (imageUrl.isNotBlank()) {
                    AsyncImage(
                        model = imageUrl,
                        contentDescription = product.description,
                        modifier = Modifier.fillMaxSize(),
                        onError = { SafeLog.w("ProductImage", "Product list image load failed") },
                        onSuccess = { SafeLog.d("ProductImage", "Product list image loaded") },
                    )
                } else {
                    Icon(Icons.Default.Inventory2, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(product.description, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                val stockText =
                    when {
                        isStockLoading -> "Cant.: ..."
                        stock != null -> "Cant.: ${formatStock(stock.stockTotalDisponible)}"
                        else -> "Cant.: --"
                    }
                Text(
                    "Ref: ${product.reference.ifBlank { product.code }}",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.clickable(onClick = onStockClick),
                ) {
                    Text(
                        text = stockText,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    "$${unitPriceText(product.prices.firstOrNull()?.pricePlusTax ?: 0.0)}",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 16.sp,
                )
                Text("Precio A (Inc. Imp)", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ProductStockDialog(
    stock: ProductStock,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cerrar") }
        },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Store, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Stock por almacén")
            }
        },
        text = {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
            ) {
                Text(
                    "Disponible total: ${formatStock(stock.stockTotalDisponible)}",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(stock.almacenes, key = { it.almacenId }) { almacen ->
                        AlmacenStockCard(almacen = almacen)
                    }
                }
            }
        },
    )
}

/** Tarjeta con el detalle de stock de un almacén. */
@Composable
private fun AlmacenStockCard(almacen: ProductWarehouseStock) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = almacen.almacenNombre.ifBlank { "Almacén ${almacen.almacenId}" },
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "Tipo: ${almacen.almacenTipo.ifBlank { "N/A" }}",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "Cant.: ${formatStock(almacen.cantidad)} | Muestra: ${formatStock(almacen.cantidadMuestra)}",
                fontSize = 12.sp,
            )
            Text(
                "Precomp.: ${formatStock(
                    almacen.cantidadPrecomprometida,
                )} | Disp.: ${formatStock(almacen.cantidadDisponible)}",
                fontSize = 12.sp,
            )
            Text(
                "Min/Max: ${formatStock(almacen.stockMinimo)} / ${formatStock(almacen.stockMaximo)}",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun formatStock(value: Double): String {
    val rounded = String.format(java.util.Locale.getDefault(), "%.2f", value)
    return rounded.trimEnd('0').trimEnd('.').ifBlank { "0" }
}
