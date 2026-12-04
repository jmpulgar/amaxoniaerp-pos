package com.amaxonia.pos.domain.model

/** Campos del formulario de cliente que pueden tener error. */
enum class ClientField {
    CLIENT_TYPE,
    TAXPAYER_TYPE,
    IDENTIFICATION,
    DV,
    NAME,
    LAST_NAME,
    ADDRESS,
    ADDRESS_LEVEL,
    PHONE,
    EMAIL,
    FOREIGN_ID_TYPE,
    FOREIGN_COUNTRY,
}

/**
 * Espejo en el POS de las reglas del backend (`ClientRules` del backend), que es
 * quien decide. Aquí sólo sirven para marcar campos y habilitar "Guardar".
 *
 * Panamá (como el formulario de cliente del ERP administrativo):
 *  - 1 Contribuyente / 3 Gobierno: identificación, DV, natural/jurídico y
 *    provincia/distrito/corregimiento. Gobierno sólo jurídico.
 *  - 2 Consumidor final: todo opcional (nombre, cédula, DV) y sin consulta a la
 *    DGI. Si el cliente da sus datos se guardan tal cual, sin exigir DV.
 *  - 4 Extranjero: identificación/pasaporte, tipo y país.
 * Venezuela: nombre y RIF/cédula con prefijo V/E/J/G/P/C; dirección si es J/G/C.
 * Correo y teléfono siempre opcionales, con formato validado.
 */
object ClientRules {
    const val CONTRIBUYENTE = 1
    const val CONSUMIDOR_FINAL = 2
    const val GOBIERNO = 3
    const val EXTRANJERO = 4

    const val PA_GENERIC_IDENTIFICATION = "00000"

    /** Ubicación que el administrativo precarga en Panamá (Panamá / Panamá / San Francisco). */
    const val PA_DEFAULT_LEVEL1 = "8"
    const val PA_DEFAULT_LEVEL2 = "8-8"
    const val PA_DEFAULT_LEVEL3 = "8-8-9"

    private const val NAME_MAX = 100
    private const val LAST_NAME_MAX = 20
    private const val EMAIL_MAX = 50
    private const val PA_IDENTIFICATION_MIN = 5
    private const val VE_ADDRESS_MIN = 4
    private const val VE_PHONE_MIN_DIGITS = 7

    private val EMAIL_PATTERN = Regex("^[\\w.+-]+@[\\w-]+(\\.[\\w-]+)*\\.[a-zA-Z]{2,}$")
    private val PA_DV_PATTERN = Regex("^\\d{1,2}$")
    private val PA_PHONE_PATTERN = Regex("^\\d{3,4}-?\\d{4}$")
    private val VE_PHONE_PATTERN = Regex("^\\+?[\\d\\s()-]{7,20}$")
    private val VE_RIF_PATTERN = Regex("^[VEJGPC]\\d{5,10}$")
    private val VE_LEGAL_PREFIXES = setOf('J', 'G', 'C')

    fun isVenezuela(countryCode: String): Boolean = countryCode.equals("VE", ignoreCase = true)

    /** Identificación que se enviará: la del extranjero o la cédula/RUC. */
    fun identificationOf(client: Client): String =
        if (client.clientTypeId == EXTRANJERO) {
            client.foreignIdNumber.trim()
        } else {
            client.ruc.ifBlank { client.cedula }.trim()
        }

    /** Panamá: tipos que admiten natural/jurídico (igual que el administrativo). */
    fun allowedTaxpayerTypes(clientTypeId: Int): List<TaxpayerType> =
        when (clientTypeId) {
            GOBIERNO -> listOf(TaxpayerType.JURIDICO)
            EXTRANJERO -> emptyList()
            else -> listOf(TaxpayerType.NATURAL, TaxpayerType.JURIDICO)
        }

    /** Tipo de contribuyente por defecto al elegir un tipo de cliente en Panamá. */
    fun defaultTaxpayerType(
        clientTypeId: Int,
        current: TaxpayerType,
    ): TaxpayerType =
        when (clientTypeId) {
            GOBIERNO -> TaxpayerType.JURIDICO
            CONSUMIDOR_FINAL -> TaxpayerType.NATURAL
            else -> current
        }

    fun requiresDv(
        countryCode: String,
        clientTypeId: Int,
    ): Boolean = !isVenezuela(countryCode) && (clientTypeId == CONTRIBUYENTE || clientTypeId == GOBIERNO)

    fun requiresLocation(
        countryCode: String,
        clientTypeId: Int,
    ): Boolean = requiresDv(countryCode, clientTypeId)

    /** Panamá: el consumidor final puede quedar sin nombre (normativa DGI). */
    fun requiresName(
        countryCode: String,
        clientTypeId: Int,
    ): Boolean = isVenezuela(countryCode) || clientTypeId != CONSUMIDOR_FINAL

    fun requiresIdentification(
        countryCode: String,
        clientTypeId: Int,
    ): Boolean = isVenezuela(countryCode) || clientTypeId != CONSUMIDOR_FINAL

    fun requiresAddress(
        countryCode: String,
        identification: String,
    ): Boolean = isVenezuela(countryCode) && veRifKey(identification).firstOrNull() in VE_LEGAL_PREFIXES

    fun veRifKey(raw: String): String = raw.uppercase().filter { it.isLetterOrDigit() }

    fun isGenericIdentification(
        countryCode: String,
        identification: String,
    ): Boolean {
        val value = identification.trim()
        if (value.isEmpty()) return true
        return if (isVenezuela(countryCode)) veRifKey(value).drop(1).all { it == '0' } else value.all { it == '0' }
    }

    fun validate(
        countryCode: String,
        client: Client,
    ): Map<ClientField, String> {
        val errors = linkedMapOf<ClientField, String>()
        val nameRequired = isVenezuela(countryCode) || client.clientTypeId != CONSUMIDOR_FINAL
        validateCommon(client, errors, nameRequired)
        if (isVenezuela(countryCode)) validateVenezuela(client, errors) else validatePanama(client, errors)
        return errors
    }

    private fun validatePanama(
        client: Client,
        errors: MutableMap<ClientField, String>,
    ) {
        when (client.clientTypeId) {
            CONTRIBUYENTE, GOBIERNO -> validatePanamaTaxpayer(client, errors)
            CONSUMIDOR_FINAL ->
                if (client.dv.isNotBlank() && !PA_DV_PATTERN.matches(client.dv.trim())) {
                    errors[ClientField.DV] = "El DV debe tener 1 o 2 dígitos"
                }
            EXTRANJERO -> validatePanamaForeign(client, errors)
            else -> errors[ClientField.CLIENT_TYPE] = "Seleccione el tipo de cliente"
        }
        val phone = client.phone.trim()
        if (phone.isNotEmpty() && !PA_PHONE_PATTERN.matches(phone)) {
            errors[ClientField.PHONE] = "Usa el formato 6000-0000"
        }
    }

    /** Contribuyente (1) y gobierno (3). */
    private fun validatePanamaTaxpayer(
        client: Client,
        errors: MutableMap<ClientField, String>,
    ) {
        val identification = identificationOf(client)
        if (isGenericIdentification("PA", identification) || identification.length < PA_IDENTIFICATION_MIN) {
            errors[ClientField.IDENTIFICATION] = "La cédula/RUC es obligatoria"
        }
        if (!PA_DV_PATTERN.matches(client.dv.trim())) {
            errors[ClientField.DV] = "DV obligatorio"
        }
        if (client.clientTypeId == GOBIERNO && client.taxpayerType != TaxpayerType.JURIDICO) {
            errors[ClientField.TAXPAYER_TYPE] = "Un cliente gobierno debe ser jurídico"
        }
        if (client.addressLevel1.isBlank() || client.addressLevel2.isBlank() || client.addressLevel3.isBlank()) {
            errors[ClientField.ADDRESS_LEVEL] = "Seleccione provincia, distrito y corregimiento"
        }
    }

    private fun validatePanamaForeign(
        client: Client,
        errors: MutableMap<ClientField, String>,
    ) {
        if (identificationOf(client).isEmpty()) {
            errors[ClientField.IDENTIFICATION] = "El número de identificación o pasaporte es obligatorio"
        }
        if ((client.foreignCountryId ?: 0) <= 0) {
            errors[ClientField.FOREIGN_COUNTRY] = "Seleccione el país del cliente"
        }
    }

    private fun validateVenezuela(
        client: Client,
        errors: MutableMap<ClientField, String>,
    ) {
        val rif = veRifKey(identificationOf(client))
        when {
            rif.isEmpty() -> errors[ClientField.IDENTIFICATION] = "El RIF o la cédula es obligatorio"
            !VE_RIF_PATTERN.matches(rif) || isGenericIdentification("VE", rif) ->
                errors[ClientField.IDENTIFICATION] = "Debe empezar por V, E, J, G, P o C seguido de números"
            rif.first() in VE_LEGAL_PREFIXES && client.addressDetail.trim().length < VE_ADDRESS_MIN ->
                errors[ClientField.ADDRESS] = "La dirección fiscal es obligatoria para personas jurídicas"
        }
        val phone = client.phone.trim()
        if (phone.isNotEmpty() && (!VE_PHONE_PATTERN.matches(phone) || phone.count { it.isDigit() } < VE_PHONE_MIN_DIGITS)) {
            errors[ClientField.PHONE] = "Teléfono no válido"
        }
    }

    private fun validateCommon(
        client: Client,
        errors: MutableMap<ClientField, String>,
        nameRequired: Boolean,
    ) {
        val name = client.firstName.trim()
        if (name.isEmpty() && nameRequired) {
            errors[ClientField.NAME] = "El nombre es obligatorio"
        } else if (name.length > NAME_MAX) {
            errors[ClientField.NAME] = "Máximo $NAME_MAX caracteres"
        }
        if (client.lastName.trim().length > LAST_NAME_MAX) {
            errors[ClientField.LAST_NAME] = "Máximo $LAST_NAME_MAX caracteres"
        }
        val email = client.email.trim()
        if (email.isNotEmpty() && (email.length > EMAIL_MAX || !EMAIL_PATTERN.matches(email))) {
            errors[ClientField.EMAIL] = "Correo no válido (ej. nombre@correo.com)"
        }
    }
}

/** Resultado de buscar una identificación antes de crear un cliente. */
sealed interface ClientLookupResult {
    /** Ya existe en la empresa: se selecciona en vez de duplicarlo. */
    data class Existing(
        val client: Client,
    ) : ClientLookupResult

    /** Datos del registro de la DGI (Panamá, vía The Factory HKA). */
    data class Registry(
        val dv: String,
        val name: String,
        val taxpayerType: TaxpayerType?,
    ) : ClientLookupResult

    /** Sin datos: el operador los escribe. [message] explica por qué, si aplica. */
    data class NotFound(
        val message: String,
    ) : ClientLookupResult
}

/** El backend rechazó el cliente por datos incompletos o inválidos. */
class ClientValidationException(
    message: String,
) : IllegalArgumentException(message)

/** Ya existe un cliente con esa identificación. */
class ClientAlreadyExistsException(
    message: String,
    val existingClientId: String,
) : IllegalStateException(message)
