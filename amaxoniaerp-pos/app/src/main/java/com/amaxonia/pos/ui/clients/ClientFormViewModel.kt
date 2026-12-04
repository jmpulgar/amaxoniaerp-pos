package com.amaxonia.pos.ui.clients

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.amaxonia.pos.domain.model.AddressLevel
import com.amaxonia.pos.domain.model.Client
import com.amaxonia.pos.domain.model.ClientAlreadyExistsException
import com.amaxonia.pos.domain.model.ClientLookupResult
import com.amaxonia.pos.domain.model.ClientRules
import com.amaxonia.pos.domain.model.ClientTypeOption
import com.amaxonia.pos.domain.model.Country
import com.amaxonia.pos.domain.model.ForeignIdType
import com.amaxonia.pos.domain.model.TaxpayerType
import com.amaxonia.pos.domain.repository.AddressCatalogRepository
import com.amaxonia.pos.domain.repository.ClientFormCatalogSource
import com.amaxonia.pos.domain.repository.ClientRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Alta y edición de clientes, usado por el formulario completo y por el
 * formulario rápido del selector de cliente. Aplica las reglas por país de
 * [ClientRules] (espejo del backend, que es quien decide).
 *
 * @param countryCodeProvider país de la empresa ("PA" / "VE").
 * @param sellerIdProvider vendedor activo (el backend valida si puede crear clientes).
 */
class ClientFormViewModel(
    private val clientRepository: ClientRepository,
    private val addressCatalogRepository: AddressCatalogRepository,
    private val catalogSource: ClientFormCatalogSource,
    private val countryCodeProvider: suspend () -> String = { "PA" },
    private val sellerIdProvider: () -> Int? = { null },
) : ViewModel() {
    private val _state = MutableStateFlow(ClientFormState())
    val state: StateFlow<ClientFormState> = _state.asStateFlow()

    private var cachedLevel1: List<AddressLevel> = emptyList()
    private var cachedLevel2: List<AddressLevel> = emptyList()
    private var cachedLevel3: List<AddressLevel> = emptyList()
    private var lookupJob: Job? = null

    fun loadClient(clientId: String?) {
        viewModelScope.launch {
            val countryCode = countryCodeProvider().ifBlank { "PA" }.uppercase()
            _state.update {
                ClientFormState(isLoading = true, countryCode = countryCode, clientTypes = it.clientTypes, countries = it.countries)
            }

            // Catálogos en paralelo: no bloquean mostrar el cliente.
            launch { loadOnlineCatalogs(clientId) }

            if (clientId == null) {
                setClient(newClient(countryCode)) { it.copy(isLoading = false, isEditMode = false) }
            } else {
                clientRepository.getClientById(clientId).fold(
                    onSuccess = { client ->
                        val normalized = client.copy(ruc = client.ruc.ifBlank { client.cedula })
                        setClient(normalized) { it.copy(isLoading = false, isEditMode = true) }
                    },
                    onFailure = { exception ->
                        _state.update { it.copy(isLoading = false, error = exception.message) }
                    },
                )
            }
        }
    }

    private fun newClient(countryCode: String): Client =
        if (ClientRules.isVenezuela(countryCode)) {
            Client(id = "", countryId = 0, country = "", clientTypeId = 0)
        } else {
            Client(
                id = "",
                countryId = 0,
                country = "",
                clientTypeId = ClientRules.CONSUMIDOR_FINAL,
                taxpayerType = TaxpayerType.NATURAL,
                foreignIdType = ForeignIdType.PASAPORTE,
                addressLevel1 = ClientRules.PA_DEFAULT_LEVEL1,
                addressLevel2 = ClientRules.PA_DEFAULT_LEVEL2,
                addressLevel3 = ClientRules.PA_DEFAULT_LEVEL3,
            )
        }

    private suspend fun loadOnlineCatalogs(clientId: String?) {
        val catalogs = catalogSource.load()
        cachedLevel1 = catalogs.level1
        cachedLevel2 = catalogs.level2
        cachedLevel3 = catalogs.level3
        _state.update { state ->
            val current = state.client
            val companyCountry = catalogs.countries.firstOrNull { it.iso.equals(state.countryCode, ignoreCase = true) }
            val withCountry =
                when {
                    clientId == null && current.countryId == 0 && companyCountry != null ->
                        current.copy(countryId = companyCountry.id, country = companyCountry.name)
                    else ->
                        catalogs.countries
                            .find { it.id == current.countryId }
                            ?.let { current.copy(country = it.name) } ?: current
                }
            val withType =
                if (withCountry.clientTypeId == 0 || catalogs.clientTypes.none { it.id == withCountry.clientTypeId }) {
                    catalogs.clientTypes.firstOrNull()?.let { withCountry.copy(clientTypeId = it.id) } ?: withCountry
                } else {
                    withCountry
                }
            state.copy(
                countries = catalogs.countries,
                clientTypes = catalogs.clientTypes,
                client = withType,
                fieldErrors = ClientRules.validate(state.countryCode, withType),
            )
        }
        refreshAddressOptions()
    }

    // --- Selecciones ---

    fun onCountrySelected(country: Country) {
        viewModelScope.launch {
            val level1 =
                if (cachedLevel1.isNotEmpty()) {
                    cachedLevel1.filter { it.countryCode == country.iso }
                } else {
                    addressCatalogRepository.getAddressLevel1(country.iso)
                }
            setClient(
                _state.value.client.copy(
                    countryId = country.id,
                    country = country.name,
                    addressLevel1 = "",
                    addressLevel2 = "",
                    addressLevel3 = "",
                ),
            ) {
                it.copy(
                    addressLevel1Options = level1,
                    addressLevel2Options = emptyList(),
                    addressLevel3Options = emptyList(),
                )
            }
        }
    }

    fun onForeignCountrySelected(country: Country) {
        setClient(_state.value.client.copy(foreignCountryId = country.id))
    }

    fun onAddressLevel1Selected(level: AddressLevel) {
        val countryCode = selectedCountryCode()
        val level2 = cachedLevel2.filter { it.countryCode == countryCode && isChildLevel(it.code, level.code) }
        setClient(_state.value.client.copy(addressLevel1 = level.code, addressLevel2 = "", addressLevel3 = "")) {
            it.copy(addressLevel2Options = level2, addressLevel3Options = emptyList())
        }
    }

    fun onAddressLevel2Selected(level: AddressLevel) {
        val countryCode = selectedCountryCode()
        val level3 = cachedLevel3.filter { it.countryCode == countryCode && isChildLevel(it.code, level.code) }
        setClient(_state.value.client.copy(addressLevel2 = level.code, addressLevel3 = "")) {
            it.copy(addressLevel3Options = level3)
        }
    }

    fun onAddressLevel3Selected(level: AddressLevel) {
        setClient(_state.value.client.copy(addressLevel3 = level.code))
    }

    fun onClientTypeSelected(type: ClientTypeOption) {
        val state = _state.value
        val client = state.client
        val updated =
            if (state.isVenezuela) {
                client.copy(clientTypeId = type.id)
            } else {
                val withType =
                    client.copy(
                        clientTypeId = type.id,
                        taxpayerType = ClientRules.defaultTaxpayerType(type.id, client.taxpayerType),
                    )
                when {
                    // Cambiar a/desde extranjero mueve el documento al campo que corresponde.
                    type.id == ClientRules.EXTRANJERO && withType.foreignIdNumber.isBlank() ->
                        withType.copy(foreignIdNumber = client.ruc, ruc = "")
                    type.id != ClientRules.EXTRANJERO && client.clientTypeId == ClientRules.EXTRANJERO && withType.ruc.isBlank() ->
                        withType.copy(ruc = client.foreignIdNumber, foreignIdNumber = "")
                    // Consumidor final no lleva DV (no se valida con la DGI).
                    type.id == ClientRules.CONSUMIDOR_FINAL -> withType.copy(dv = "")
                    else -> withType
                }
            }
        setClient(updated) { it.copy(lookupMessage = null, existingClient = null) }
    }

    fun onTaxpayerTypeChange(type: TaxpayerType) {
        val client = _state.value.client
        if (_state.value.isVenezuela) return
        if (type !in ClientRules.allowedTaxpayerTypes(client.clientTypeId)) return
        setClient(client.copy(taxpayerType = type))
    }

    /** Cédula/RUC/RIF o documento extranjero, según el tipo de cliente. */
    fun onIdentificationChange(value: String) {
        val state = _state.value
        val client = state.client
        val updated =
            when {
                client.clientTypeId == ClientRules.EXTRANJERO && !state.isVenezuela -> client.copy(foreignIdNumber = value)
                state.isVenezuela -> {
                    val isLegal = ClientRules.requiresAddress(state.countryCode, value)
                    client.copy(ruc = value.uppercase(), taxpayerType = if (isLegal) TaxpayerType.JURIDICO else TaxpayerType.NATURAL)
                }
                else -> client.copy(ruc = value)
            }
        lookupJob?.cancel()
        setClient(updated) { it.copy(lookupMessage = null, existingClient = null, isLookingUp = false) }
    }

    fun updateField(block: Client.() -> Client) {
        setClient(_state.value.client.block())
    }

    /**
     * Busca la identificación: si ya existe en la empresa se ofrece seleccionarla;
     * en Panamá, si la DGI la conoce, rellena DV, nombre y natural/jurídico.
     * Sin conexión o sin datos, el operador sigue escribiendo a mano.
     */
    fun lookupIdentification() {
        val state = _state.value
        val client = state.client
        val identification = ClientRules.identificationOf(client)
        if (!canLookup(state, identification)) return

        val taxpayer =
            if (state.isVenezuela || client.clientTypeId == ClientRules.CONSUMIDOR_FINAL) null else client.taxpayerType
        _state.update { it.copy(isLookingUp = true, lookupMessage = null, existingClient = null) }
        lookupJob =
            viewModelScope.launch {
                clientRepository.lookupClient(identification, taxpayer, client.clientTypeId).fold(
                    onSuccess = { result -> applyLookup(identification, result) },
                    onFailure = { error ->
                        _state.update {
                            it.copy(
                                isLookingUp = false,
                                lookupMessage =
                                    "No se pudo verificar la identificación (${error.message ?: "sin detalle"}). " +
                                        "Complete los datos manualmente.",
                            )
                        }
                    },
                )
            }
    }

    /** No se busca al editar, para extranjeros de Panamá ni con identificaciones genéricas. */
    private fun canLookup(
        state: ClientFormState,
        identification: String,
    ): Boolean =
        !state.isEditMode &&
            !state.isLookingUp &&
            (state.isVenezuela || state.client.clientTypeId != ClientRules.EXTRANJERO) &&
            !ClientRules.isGenericIdentification(state.countryCode, identification)

    private fun applyLookup(
        identification: String,
        result: ClientLookupResult,
    ) {
        val current = _state.value
        if (ClientRules.identificationOf(current.client) != identification) return
        when (result) {
            is ClientLookupResult.Existing ->
                _state.update {
                    it.copy(
                        isLookingUp = false,
                        existingClient = result.client,
                        lookupMessage = "Ya existe: ${result.client.code} ${result.client.firstName} ${result.client.lastName}".trim(),
                    )
                }
            is ClientLookupResult.Registry -> {
                val client = current.client
                val taxpayer =
                    result.taxpayerType
                        ?.takeIf { it in ClientRules.allowedTaxpayerTypes(client.clientTypeId) }
                        ?: client.taxpayerType
                val filled =
                    client.copy(
                        dv = result.dv,
                        firstName = result.name,
                        lastName = if (taxpayer == TaxpayerType.JURIDICO) client.lastName else "",
                        taxpayerType = taxpayer,
                    )
                setClient(filled) { it.copy(isLookingUp = false, lookupMessage = "Datos encontrados en la DGI") }
            }
            is ClientLookupResult.NotFound ->
                _state.update { it.copy(isLookingUp = false, lookupMessage = result.message.ifBlank { null }) }
        }
    }

    fun saveClient(onSuccess: (Client) -> Unit) {
        val state = _state.value
        if (state.isSaving) return
        val errors = ClientRules.validate(state.countryCode, state.client)
        if (errors.isNotEmpty()) {
            _state.update {
                it.copy(fieldErrors = errors, showFieldErrors = true, error = "Complete los campos marcados")
            }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isSaving = true, error = null, showFieldErrors = true) }
            val client = _state.value.client
            val result =
                if (_state.value.isEditMode) {
                    clientRepository.saveClient(client).map { client }
                } else {
                    clientRepository.createClient(client, sellerIdProvider())
                }
            result.fold(
                onSuccess = { saved ->
                    _state.update { it.copy(isSaving = false) }
                    onSuccess(saved)
                },
                onFailure = { ex -> onSaveFailure(ex) },
            )
        }
    }

    private suspend fun onSaveFailure(ex: Throwable) {
        val existing =
            (ex as? ClientAlreadyExistsException)
                ?.let { clientRepository.getClientById(it.existingClientId).getOrNull() }
        _state.update {
            it.copy(
                isSaving = false,
                error = ex.message ?: "No se pudo guardar el cliente",
                existingClient = existing ?: it.existingClient,
            )
        }
    }

    private fun setClient(
        client: Client,
        extra: (ClientFormState) -> ClientFormState = { it },
    ) {
        _state.update { state ->
            extra(
                state.copy(
                    client = client,
                    fieldErrors = ClientRules.validate(state.countryCode, client),
                    error = if (state.showFieldErrors) state.error else null,
                ),
            )
        }
    }

    private fun refreshAddressOptions() {
        val currentState = _state.value
        val client = currentState.client
        val selectedCountry = currentState.countries.firstOrNull { it.id == client.countryId } ?: return

        val level1Opts = cachedLevel1.filter { it.countryCode == selectedCountry.iso }
        val level2Opts =
            cachedLevel2.filter {
                it.countryCode == selectedCountry.iso && isChildLevel(it.code, client.addressLevel1)
            }
        val level3Opts =
            cachedLevel3.filter {
                it.countryCode == selectedCountry.iso && isChildLevel(it.code, client.addressLevel2)
            }

        _state.update {
            it.copy(
                addressLevel1Options = level1Opts,
                addressLevel2Options = level2Opts,
                addressLevel3Options = level3Opts,
            )
        }
    }

    private fun selectedCountryCode(): String =
        _state.value.countries
            .firstOrNull { it.id == _state.value.client.countryId }
            ?.iso
            .orEmpty()
}

/**
 * `8-8` es hijo de `8` pero `10-1` no lo es de `1`: con códigos con guion se
 * compara el prefijo completo; sin guion se mantiene el prefijo simple.
 */
private fun isChildLevel(
    child: String,
    parent: String,
): Boolean =
    parent.isNotBlank() &&
        if (child.contains('-')) child.startsWith("$parent-") else child.startsWith(parent) && child != parent
