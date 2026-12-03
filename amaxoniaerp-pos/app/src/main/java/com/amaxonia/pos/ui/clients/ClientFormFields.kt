package com.amaxonia.pos.ui.clients

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.amaxonia.pos.domain.model.Client
import com.amaxonia.pos.domain.model.ClientField
import com.amaxonia.pos.domain.model.ClientRules
import com.amaxonia.pos.domain.model.ForeignIdType
import com.amaxonia.pos.domain.model.TaxpayerType
import com.amaxonia.pos.ui.common.components.PosDropdown
import com.amaxonia.pos.ui.common.components.PosTextInput

/*
 * Campos del cliente compartidos por el formulario completo y el formulario
 * rápido del selector. Las etiquetas con "*" son obligatorias según el país y
 * el tipo de cliente (ClientRules).
 */

private fun required(
    label: String,
    isRequired: Boolean,
): String = if (isRequired) "$label *" else label

private val ClientFormState.isForeign: Boolean
    get() = !isVenezuela && client.clientTypeId == ClientRules.EXTRANJERO

@Composable
internal fun ClientTypeField(
    state: ClientFormState,
    viewModel: ClientFormViewModel,
) {
    val selected = state.clientTypes.firstOrNull { it.id == state.client.clientTypeId }
    PosDropdown(
        label = required("Tipo de cliente", !state.isVenezuela),
        options = state.clientTypes.map { it.name },
        selectedOption = selected?.name ?: if (state.clientTypes.isEmpty()) "Cargando..." else "",
        enabled = state.clientTypes.isNotEmpty(),
        error = state.errorFor(ClientField.CLIENT_TYPE),
        onOptionSelected = { name ->
            state.clientTypes.firstOrNull { it.name == name }?.let(viewModel::onClientTypeSelected)
        },
    )
}

/** Natural / jurídico: en Panamá según el tipo (como el administrativo); en Venezuela sale del RIF. */
@Composable
internal fun TaxpayerTypeField(
    state: ClientFormState,
    viewModel: ClientFormViewModel,
) {
    if (state.isVenezuela || state.isForeign) return
    val allowed = ClientRules.allowedTaxpayerTypes(state.client.clientTypeId)
    PosDropdown(
        label = required("Contribuyente", true),
        options = allowed.map { it.label },
        selectedOption = state.client.taxpayerType.label,
        enabled = allowed.size > 1,
        error = state.errorFor(ClientField.TAXPAYER_TYPE),
        onOptionSelected = { label ->
            allowed.find { it.label == label }?.let(viewModel::onTaxpayerTypeChange)
        },
    )
}

/**
 * Identificación (+ DV en Panamá) con botón de búsqueda: detecta clientes ya
 * creados y, en Panamá, trae DV y razón social de la DGI.
 */
@Composable
internal fun IdentificationFields(
    state: ClientFormState,
    viewModel: ClientFormViewModel,
    onUseExisting: ((Client) -> Unit)? = null,
) {
    val client = state.client
    val identificationRequired = ClientRules.requiresIdentification(state.countryCode, client.clientTypeId)
    val label =
        when {
            state.isVenezuela -> "RIF / Cédula (ej. V12345678)"
            state.isForeign -> if (client.foreignIdType == ForeignIdType.PASAPORTE) "Pasaporte" else "Identificación"
            client.taxpayerType == TaxpayerType.JURIDICO -> "RUC"
            else -> "Cédula"
        }
    val value = if (state.isForeign) client.foreignIdNumber else client.ruc
    val canLookup = !state.isEditMode && !state.isForeign

    if (state.isForeign) {
        PosDropdown(
            label = required("Tipo de identificación", true),
            options = ForeignIdType.entries.map { it.label },
            selectedOption = client.foreignIdType.label,
            onOptionSelected = { selected ->
                ForeignIdType.entries.find { it.label == selected }?.let { type ->
                    viewModel.updateField { copy(foreignIdType = type) }
                }
            },
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PosTextInput(
            label = required(label, identificationRequired),
            value = value,
            modifier = Modifier.weight(DOCUMENT_FIELD_WEIGHT),
            error = state.errorFor(ClientField.IDENTIFICATION),
            keyboardOptions =
                KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    imeAction = if (canLookup) ImeAction.Search else ImeAction.Next,
                ),
            keyboardActions = KeyboardActions(onSearch = { viewModel.lookupIdentification() }),
            trailingIcon =
                if (canLookup) {
                    { LookupButton(isLooking = state.isLookingUp, onClick = viewModel::lookupIdentification) }
                } else {
                    null
                },
            onValueChange = viewModel::onIdentificationChange,
        )
        if (!state.isVenezuela && !state.isForeign) {
            PosTextInput(
                label = required("DV", ClientRules.requiresDv(state.countryCode, client.clientTypeId)),
                value = client.dv,
                modifier = Modifier.weight(DV_FIELD_WEIGHT),
                error = state.errorFor(ClientField.DV),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                onValueChange = { dv -> viewModel.updateField { copy(dv = dv.filter { it.isDigit() }.take(2)) } },
            )
        }
    }
    LookupFeedback(state = state, onUseExisting = onUseExisting)
}

@Composable
private fun LookupButton(
    isLooking: Boolean,
    onClick: () -> Unit,
) {
    if (isLooking) {
        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
    } else {
        IconButton(onClick = onClick) {
            Icon(Icons.Default.Search, contentDescription = "Buscar identificación")
        }
    }
}

@Composable
private fun LookupFeedback(
    state: ClientFormState,
    onUseExisting: ((Client) -> Unit)?,
) {
    val existing = state.existingClient
    if (existing != null) {
        Card(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Este cliente ya existe: ${existing.code} ${existing.firstName} ${existing.lastName}".trim(),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                if (onUseExisting != null) {
                    Button(onClick = { onUseExisting(existing) }) { Text("Usar este cliente") }
                }
            }
        }
    } else {
        state.lookupMessage?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
    }
}

/** Nombre/razón social (+ apellido o nombre comercial). */
@Composable
internal fun NameFields(
    state: ClientFormState,
    viewModel: ClientFormViewModel,
) {
    val client = state.client
    val isLegal = client.taxpayerType == TaxpayerType.JURIDICO && !state.isForeign
    PosTextInput(
        label = required(if (isLegal) "Razón social" else "Nombre", true),
        value = client.firstName,
        error = state.errorFor(ClientField.NAME),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
        onValueChange = { viewModel.updateField { copy(firstName = it) } },
    )
    PosTextInput(
        label = if (isLegal) "Nombre comercial" else "Apellido",
        value = client.lastName,
        error = state.errorFor(ClientField.LAST_NAME),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
        onValueChange = { viewModel.updateField { copy(lastName = it) } },
    )
}

@Composable
internal fun ContactFields(
    state: ClientFormState,
    viewModel: ClientFormViewModel,
) {
    PosTextInput(
        label = "Correo electrónico",
        value = state.client.email,
        error = state.errorFor(ClientField.EMAIL),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
        onValueChange = { viewModel.updateField { copy(email = it.trim()) } },
    )
    PosTextInput(
        label = if (state.isVenezuela) "Teléfono" else "Teléfono (9999-9999)",
        value = state.client.phone,
        error = state.errorFor(ClientField.PHONE),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
        onValueChange = { viewModel.updateField { copy(phone = it) } },
    )
}

/** País del cliente extranjero (catálogo de países). */
@Composable
internal fun ForeignCountryField(
    state: ClientFormState,
    viewModel: ClientFormViewModel,
) {
    if (!state.isForeign) return
    val selected = state.countries.firstOrNull { it.id == state.client.foreignCountryId }
    PosDropdown(
        label = required("País del cliente", true),
        options = state.countries.map { it.name },
        selectedOption = selected?.name.orEmpty(),
        enabled = state.countries.isNotEmpty(),
        error = state.errorFor(ClientField.FOREIGN_COUNTRY),
        onOptionSelected = { name ->
            state.countries.firstOrNull { it.name == name }?.let(viewModel::onForeignCountrySelected)
        },
    )
}

/** Provincia / distrito / corregimiento (Panamá). */
@Composable
internal fun LocationFields(
    state: ClientFormState,
    viewModel: ClientFormViewModel,
) {
    val client = state.client
    val isRequired = ClientRules.requiresLocation(state.countryCode, client.clientTypeId)
    val error = state.errorFor(ClientField.ADDRESS_LEVEL)
    val level1Label = state.addressLevel1Options.firstOrNull { it.code == client.addressLevel1 }?.name ?: client.addressLevel1
    val level2Label = state.addressLevel2Options.firstOrNull { it.code == client.addressLevel2 }?.name ?: client.addressLevel2
    val level3Label = state.addressLevel3Options.firstOrNull { it.code == client.addressLevel3 }?.name ?: client.addressLevel3

    PosDropdown(
        label = required("Provincia", isRequired),
        options = state.addressLevel1Options.map { it.name },
        selectedOption = level1Label,
        enabled = state.addressLevel1Options.isNotEmpty(),
        error = error.takeIf { client.addressLevel1.isBlank() },
        onOptionSelected = { name ->
            state.addressLevel1Options.firstOrNull { it.name == name }?.let(viewModel::onAddressLevel1Selected)
        },
    )
    PosDropdown(
        label = required("Distrito", isRequired),
        options = state.addressLevel2Options.map { it.name },
        selectedOption = level2Label,
        enabled = client.addressLevel1.isNotBlank() && state.addressLevel2Options.isNotEmpty(),
        error = error.takeIf { client.addressLevel1.isNotBlank() && client.addressLevel2.isBlank() },
        onOptionSelected = { name ->
            state.addressLevel2Options.firstOrNull { it.name == name }?.let(viewModel::onAddressLevel2Selected)
        },
    )
    PosDropdown(
        label = required("Corregimiento", isRequired),
        options = state.addressLevel3Options.map { it.name },
        selectedOption = level3Label,
        enabled = client.addressLevel2.isNotBlank() && state.addressLevel3Options.isNotEmpty(),
        error = error.takeIf { client.addressLevel2.isNotBlank() && client.addressLevel3.isBlank() },
        onOptionSelected = { name ->
            state.addressLevel3Options.firstOrNull { it.name == name }?.let(viewModel::onAddressLevel3Selected)
        },
    )
}

@Composable
internal fun AddressDetailField(
    state: ClientFormState,
    viewModel: ClientFormViewModel,
) {
    val isRequired = ClientRules.requiresAddress(state.countryCode, ClientRules.identificationOf(state.client))
    PosTextInput(
        label = required(if (state.isVenezuela) "Dirección fiscal" else "Dirección exacta", isRequired),
        value = state.client.addressDetail,
        error = state.errorFor(ClientField.ADDRESS),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
        onValueChange = { viewModel.updateField { copy(addressDetail = it) } },
    )
}

/** Panamá y no extranjero: muestra la ubicación por niveles. */
internal val ClientFormState.showsLocation: Boolean
    get() = !isVenezuela && !isForeign

/** El formulario rápido sólo muestra la ubicación cuando es obligatoria o ya tiene datos que revisar. */
internal val ClientFormState.quickShowsLocation: Boolean
    get() = showsLocation && ClientRules.requiresLocation(countryCode, client.clientTypeId)

/** El formulario rápido sólo muestra la dirección cuando es obligatoria. */
internal val ClientFormState.quickShowsAddress: Boolean
    get() = ClientRules.requiresAddress(countryCode, ClientRules.identificationOf(client))

internal val ClientFormState.showsForeignFields: Boolean
    get() = isForeign

private const val DOCUMENT_FIELD_WEIGHT = 0.7f
private const val DV_FIELD_WEIGHT = 0.3f
