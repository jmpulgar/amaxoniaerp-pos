package com.amaxonia.pos.ui.clients

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amaxonia.pos.composition.AppGraph
import com.amaxonia.pos.domain.model.Client
import com.amaxonia.pos.ui.common.injectedViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClientSelectionScreen(
    viewModel: ClientListViewModel =
        injectedViewModel {
            AppGraph.clients.clientListViewModel()
        },
    formViewModel: ClientFormViewModel =
        injectedViewModel {
            AppGraph.clients.clientFormViewModel()
        },
    onBack: () -> Unit,
    onClientSelected: (Client) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    var showQuickCreateDialog by remember { mutableStateOf(false) }

    val reachedBottom: Boolean by remember {
        derivedStateOf {
            val lastVisibleItem = listState.layoutInfo.visibleItemsInfo.lastOrNull()
            lastVisibleItem?.index != 0 && lastVisibleItem?.index == listState.layoutInfo.totalItemsCount - 1
        }
    }

    LaunchedEffect(reachedBottom) {
        if (reachedBottom) viewModel.loadMoreClients()
    }

    if (showQuickCreateDialog) {
        QuickClientDialog(
            viewModel = formViewModel,
            onDismiss = { showQuickCreateDialog = false },
            onClientReady = { client ->
                showQuickCreateDialog = false
                onClientSelected(client)
            },
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { ClientsTopBar(title = "Seleccionar cliente", onBack = onBack) },
        floatingActionButton = {
            if (state.canCreateClients) {
                FloatingActionButton(
                    onClick = {
                        formViewModel.loadClient(null)
                        showQuickCreateDialog = true
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Nuevo cliente")
                }
            }
        },
    ) { padding ->
        ClientSelectionContent(
            state = state,
            viewModel = viewModel,
            listState = listState,
            onClientSelected = onClientSelected,
            modifier = Modifier.padding(padding),
        )
    }
}

@Composable
private fun ClientSelectionContent(
    state: ClientListState,
    viewModel: ClientListViewModel,
    listState: LazyListState,
    onClientSelected: (Client) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
    ) {
        ClientErrorCard(error = state.error, onRetry = viewModel::retry)
        ClientSearchField(
            value = state.searchQuery,
            onValueChange = viewModel::onSearchQueryChange,
        )
        if (state.isLoading && state.clients.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
        } else {
            ClientSelectionItems(
                state = state,
                viewModel = viewModel,
                listState = listState,
                onClientSelected = onClientSelected,
            )
        }
    }
}

@Composable
private fun ClientSelectionItems(
    state: ClientListState,
    viewModel: ClientListViewModel,
    listState: LazyListState,
    onClientSelected: (Client) -> Unit,
) {
    LazyColumn(
        state = listState,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 80.dp),
    ) {
        items(state.clients, key = { it.id }) { client ->
            Box(modifier = Modifier.animateItem()) {
                ClientSelectionItem(
                    client = client,
                    photoUrl = viewModel.getClientPhotoUrl(client),
                    onClick = { onClientSelected(client) },
                )
            }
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

@Composable
fun ClientSelectionItem(
    client: Client,
    photoUrl: String,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(0.dp),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ClientAvatarBox(photoUrl = photoUrl)
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${client.firstName} ${client.lastName}",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Doc: ${if (client.ruc.isNotEmpty()) client.ruc else client.cedula}",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = " ",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                )
            }
            // Indicador de selección
            RadioButton(
                selected = false, // No necesitamos estado interno, solo visual
                onClick = onClick,
                colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary),
            )
        }
    }
}

/**
 * Alta rápida desde el selector: pide sólo lo obligatorio según el país y el
 * tipo de cliente, busca la identificación (cliente existente / DGI) y deja
 * correo y teléfono como opcionales.
 */
@Composable
private fun QuickClientDialog(
    viewModel: ClientFormViewModel,
    onDismiss: () -> Unit,
    onClientReady: (Client) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Dialog(
        onDismissRequest = { if (!state.isSaving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(QUICK_DIALOG_WIDTH_FRACTION).heightIn(max = QUICK_DIALOG_MAX_HEIGHT.dp),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier =
                            Modifier
                                .size(40.dp)
                                .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Outlined.PersonAdd,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = "Nuevo cliente", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        Text(
                            text = "Se seleccionará para esta venta",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onDismiss, enabled = !state.isSaving) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar")
                    }
                }
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 12.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                )
                Column(
                    modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                ) {
                    QuickClientFields(state = state, viewModel = viewModel, onUseExisting = onClientReady)
                }
                state.error?.let { error -> ClientErrorBanner(message = error, modifier = Modifier.padding(top = 10.dp)) }
                QuickClientActions(
                    isSaving = state.isSaving,
                    enabled = !state.isLoading,
                    onDismiss = onDismiss,
                    onConfirm = { viewModel.saveClient(onClientReady) },
                )
            }
        }
    }
}

@Composable
private fun QuickClientFields(
    state: ClientFormState,
    viewModel: ClientFormViewModel,
    onUseExisting: (Client) -> Unit,
) {
    if (!state.isVenezuela) ClientTypeField(state, viewModel)
    TaxpayerTypeField(state, viewModel)
    ConsumidorFinalNotice(state)
    IdentificationFields(state, viewModel, onUseExisting = onUseExisting)
    NameFields(state, viewModel)
    if (state.showsForeignFields) ForeignCountryField(state, viewModel)
    if (state.quickShowsLocation) LocationFields(state, viewModel)
    if (state.quickShowsAddress) AddressDetailField(state, viewModel)
    ContactFields(state, viewModel)
}

@Composable
private fun QuickClientActions(
    isSaving: Boolean,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onDismiss, enabled = !isSaving) { Text("Cancelar") }
        Spacer(modifier = Modifier.width(8.dp))
        Button(onClick = onConfirm, enabled = enabled && !isSaving) {
            if (isSaving) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            } else {
                Text("Crear y seleccionar")
            }
        }
    }
}

private const val QUICK_DIALOG_WIDTH_FRACTION = 0.92f
private const val QUICK_DIALOG_MAX_HEIGHT = 640
