package com.amaxonia.pos.ui.clients

import com.amaxonia.pos.domain.model.AddressLevel
import com.amaxonia.pos.domain.model.Client
import com.amaxonia.pos.domain.model.ClientField
import com.amaxonia.pos.domain.model.ClientTypeOption
import com.amaxonia.pos.domain.model.Country

data class ClientFormState(
    val client: Client = Client(),
    /** País de la empresa ("PA" / "VE"): decide qué campos se piden. */
    val countryCode: String = "PA",
    val clientTypes: List<ClientTypeOption> = emptyList(),
    val countries: List<Country> = emptyList(),
    val addressLevel1Options: List<AddressLevel> = emptyList(),
    val addressLevel2Options: List<AddressLevel> = emptyList(),
    val addressLevel3Options: List<AddressLevel> = emptyList(),
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val isEditMode: Boolean = false,
    val error: String? = null,
    /** Errores por campo; sólo se muestran después del primer intento de guardar. */
    val fieldErrors: Map<ClientField, String> = emptyMap(),
    val showFieldErrors: Boolean = false,
    val isLookingUp: Boolean = false,
    /** Resultado de la búsqueda de identificación (DGI o mensaje). */
    val lookupMessage: String? = null,
    /** Cliente que ya existe con esa identificación: se ofrece seleccionarlo. */
    val existingClient: Client? = null,
) {
    val isVenezuela: Boolean get() = countryCode.equals("VE", ignoreCase = true)

    fun errorFor(field: ClientField): String? = if (showFieldErrors) fieldErrors[field] else null

    /**
     * Error de formato para validar en vivo (al salir del campo): sólo si el
     * campo tiene contenido, así un campo vacío no se marca antes de guardar.
     */
    fun formatErrorFor(
        field: ClientField,
        value: String,
    ): String? = fieldErrors[field].takeIf { value.isNotBlank() }
}
