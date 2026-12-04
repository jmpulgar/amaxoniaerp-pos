package com.amaxonia.pos.ui.clients

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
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
        selectedOption = selected?.name ?: if (state.clientTypes.isEmpty()) "Cargando…" else "",
        enabled = state.clientTypes.isNotEmpty(),
        error = state.errorFor(ClientField.CLIENT_TYPE),
        placeholder = "Selecciona el tipo de cliente",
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
    ChoiceChipGroup(
        label = required("Contribuyente", true),
        options = allowed.map { it.label },
        selected = state.client.taxpayerType.label,
        error = state.errorFor(ClientField.TAXPAYER_TYPE),
        onSelect = { label -> allowed.find { it.label == label }?.let(viewModel::onTaxpayerTypeChange) },
    )
}

/** Aviso de consumidor final (Panamá): datos opcionales y sin consulta a la DGI. */
@Composable
internal fun ConsumidorFinalNotice(state: ClientFormState) {
    if (state.isVenezuela || state.client.clientTypeId != ClientRules.CONSUMIDOR_FINAL) return
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            Icon(
                Icons.Outlined.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text =
                    "Consumidor final: nombre y cédula son opcionales y no se validan con la DGI. " +
                        "Complétalos solo si el cliente pide la factura a su nombre.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoiceChipGroup(
    label: String,
    options: List<String>,
    selected: String?,
    error: String?,
    onSelect: (String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Medium,
        )
        Spacer(modifier = Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { option ->
                val isSelected = option == selected
                FilterChip(
                    selected = isSelected,
                    onClick = { if (options.size > 1) onSelect(option) },
                    label = { Text(option, fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal) },
                    leadingIcon =
                        if (isSelected) {
                            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else {
                            null
                        },
                    shape = RoundedCornerShape(10.dp),
                    colors =
                        FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    modifier = Modifier.height(40.dp),
                )
            }
        }
        if (error != null) {
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 4.dp, start = 4.dp),
            )
        }
    }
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
            modifier = Modifier.weight(1f),
            error = state.errorFor(ClientField.IDENTIFICATION),
            blurError = state.formatErrorFor(ClientField.IDENTIFICATION, value),
            placeholder = identificationPlaceholder(state),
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
        val isConsumidorFinal = client.clientTypeId == ClientRules.CONSUMIDOR_FINAL
        if (!state.isVenezuela && !state.isForeign && !isConsumidorFinal) {
            PosTextInput(
                label = required("DV", ClientRules.requiresDv(state.countryCode, client.clientTypeId)),
                value = client.dv,
                modifier = Modifier.width(DV_FIELD_WIDTH),
                error = state.errorFor(ClientField.DV),
                placeholder = "00",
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
        label = required(if (isLegal) "Razón social" else "Nombre", ClientRules.requiresName(state.countryCode, client.clientTypeId)),
        value = client.firstName,
        error = state.errorFor(ClientField.NAME),
        blurError = state.formatErrorFor(ClientField.NAME, client.firstName),
        placeholder = if (isLegal) "Ej. Distribuidora Panamá, S.A." else "Ej. María",
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
        onValueChange = { viewModel.updateField { copy(firstName = it) } },
    )
    PosTextInput(
        label = if (isLegal) "Nombre comercial" else "Apellido",
        value = client.lastName,
        error = state.errorFor(ClientField.LAST_NAME),
        blurError = state.formatErrorFor(ClientField.LAST_NAME, client.lastName),
        placeholder = if (isLegal) "Ej. Distribuidora Panamá" else "Ej. González",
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
        blurError = state.formatErrorFor(ClientField.EMAIL, state.client.email),
        placeholder = "nombre@correo.com",
        leadingIcon = Icons.Outlined.Email,
        supportingText = "Aquí se envía la factura electrónica",
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
        onValueChange = { viewModel.updateField { copy(email = it.trim().take(EMAIL_INPUT_MAX)) } },
    )
    PosTextInput(
        label = "Teléfono",
        value = state.client.phone,
        error = state.errorFor(ClientField.PHONE),
        blurError = state.formatErrorFor(ClientField.PHONE, state.client.phone),
        placeholder = if (state.isVenezuela) "0414-1234567" else "6000-0000",
        leadingIcon = Icons.Outlined.Phone,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
        onValueChange = { raw ->
            val cleaned =
                if (state.isVenezuela) {
                    raw.filter { it.isDigit() || it in "+-() " }.take(VE_PHONE_INPUT_MAX)
                } else {
                    formatPanamaPhone(raw)
                }
            viewModel.updateField { copy(phone = cleaned) }
        },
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
        placeholder = "Selecciona el país",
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
        placeholder = "Selecciona la provincia",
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
        placeholder = "Selecciona el distrito",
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
        placeholder = "Selecciona el corregimiento",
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
        placeholder = if (state.isVenezuela) "Av. principal, edificio, piso, ciudad" else "Ej. Calle 50, Edificio Global, piso 3",
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
        onValueChange = { viewModel.updateField { copy(addressDetail = it) } },
    )
}

/** Error exacto del backend o de validación, visible y con ícono (no un texto genérico). */
@Composable
internal fun ClientErrorBanner(
    message: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            Icon(
                Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
    }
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

private val DV_FIELD_WIDTH = 96.dp
private const val EMAIL_INPUT_MAX = 100
private const val VE_PHONE_INPUT_MAX = 20
private const val PA_PHONE_DIGITS = 8
private const val PA_PHONE_GROUP = 4

/**
 * Teléfono de Panamá mientras se escribe: sólo dígitos y guion, máximo 8 dígitos;
 * con 8 dígitos sin guion lo formatea como 9999-9999.
 */
internal fun formatPanamaPhone(raw: String): String {
    val filtered = raw.filter { it.isDigit() || it == '-' }
    val digits = filtered.filter { it.isDigit() }.take(PA_PHONE_DIGITS)
    return when {
        digits.length == PA_PHONE_DIGITS -> digits.take(PA_PHONE_GROUP) + "-" + digits.drop(PA_PHONE_GROUP)
        filtered.count { it == '-' } > 1 -> digits
        else -> filtered.take(PA_PHONE_DIGITS + 1)
    }
}

private fun identificationPlaceholder(state: ClientFormState): String =
    when {
        state.isVenezuela -> "V12345678"
        state.client.clientTypeId == ClientRules.EXTRANJERO -> "Número del documento"
        state.client.taxpayerType == TaxpayerType.JURIDICO -> "155123456-2-2021"
        else -> "8-123-4567"
    }
