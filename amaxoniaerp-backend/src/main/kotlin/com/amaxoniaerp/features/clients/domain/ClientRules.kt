package com.amaxoniaerp.features.clients.domain

/**
 * Reglas de alta/edición de clientes por país de la empresa.
 *
 * Panamá replica el formulario de cliente del ERP administrativo
 * (`module/cliente/main.js`) y lo que The Factory HKA necesita para emitir:
 *
 * | Tipo (tipo_cliente)  | Identificación | DV | Natural/Jurídico | Ubicación (3 niveles) | Extranjero |
 * |----------------------|----------------|----|------------------|-----------------------|------------|
 * | 1 Contribuyente      | sí             | sí | ambos            | sí                    | —          |
 * | 2 Consumidor final   | opcional       | —  | ambos            | —                     | —          |
 *
 * Consumidor final (normativa DGI): nombre, cédula y DV son opcionales y no se
 * consultan contra la DGI. Si el cliente pide factura con sus datos se guardan
 * tal cual, manteniendo el tipo 02 y sin exigir DV.
 * | 3 Gobierno           | sí             | sí | solo jurídico    | sí                    | —          |
 * | 4 Extranjero         | sí             | —  | —                | —                     | tipo + país|
 *
 * Venezuela: nombre y RIF/cédula con prefijo válido siempre; dirección fiscal
 * para personas jurídicas (J, G, C). El tipo de cliente de VE es un catálogo
 * propio de cada empresa y no cambia las reglas.
 *
 * Correo y teléfono son opcionales en ambos países, pero si vienen se valida su
 * formato. Nunca se rellenan con valores ficticios al guardar: los valores de
 * relleno que pide el PAC se ponen al armar el documento fiscal.
 */
object ClientRules {
    const val CONTRIBUYENTE = 1
    const val CONSUMIDOR_FINAL = 2
    const val GOBIERNO = 3
    const val EXTRANJERO = 4

    const val TAXPAYER_NATURAL = 1
    const val TAXPAYER_JURIDICO = 2

    /** Identificación genérica de consumidor final en Panamá (igual que el administrativo). */
    const val PA_GENERIC_IDENTIFICATION = "00000"

    private const val NAME_MAX = 100
    private const val LAST_NAME_MAX = 20
    private const val IDENTIFICATION_MAX = 50
    private const val EMAIL_MAX = 50
    private const val PHONE_MAX = 50
    private const val ADDRESS_MAX = 200
    private const val PA_IDENTIFICATION_MIN = 5
    private const val VE_ADDRESS_MIN = 4
    private const val PA_PHONE_SUFFIX = 4
    private const val VE_PHONE_MIN_DIGITS = 7

    private val EMAIL_PATTERN = Regex("^[\\w.+-]+@[\\w-]+(\\.[\\w-]+)*\\.[a-zA-Z]{2,}$")
    private val PA_DV_PATTERN = Regex("^\\d{1,2}$")
    private val PA_PHONE_PATTERN = Regex("^\\d{3,4}-?\\d{4}$")
    private val VE_PHONE_PATTERN = Regex("^\\+?[\\d\\s()-]{7,20}$")
    private val VE_RIF_PATTERN = Regex("^[VEJGPC]\\d{5,10}$")
    private val VE_LEGAL_PREFIXES = setOf('J', 'G', 'C')
    private val FOREIGN_ID_TYPES = setOf("01", "02")

    fun validate(input: ClientFiscalInput): List<ClientFieldError> =
        when (input.countryCode.uppercase()) {
            "VE" -> validateVenezuela(input)
            else -> validatePanama(input)
        }

    /** Panamá: `00000` o vacío es la identificación genérica de consumidor final. */
    fun isGenericIdentification(
        countryCode: String,
        identification: String,
    ): Boolean {
        val value = identification.trim()
        if (value.isEmpty()) return true
        return if (countryCode.equals("VE", ignoreCase = true)) {
            veRifKey(value).drop(1).all { it == '0' }
        } else {
            value.all { it == '0' }
        }
    }

    /** RIF/cédula VE sin separadores y en mayúsculas: `j-12345678-9` → `J123456789`. */
    fun veRifKey(raw: String): String = raw.uppercase().filter { it.isLetterOrDigit() }

    /**
     * Panamá: `66667777` → `6666-7777` y `2223333` → `222-3333` (formato que pide
     * el PAC). Cualquier otro valor se devuelve recortado, sin inventar nada.
     */
    fun normalizePhone(
        countryCode: String,
        raw: String,
    ): String {
        val phone = raw.trim()
        if (countryCode.equals("VE", ignoreCase = true) || !PA_PHONE_PATTERN.matches(phone)) return phone
        val digits = phone.filter { it.isDigit() }
        return "${digits.dropLast(PA_PHONE_SUFFIX)}-${digits.takeLast(PA_PHONE_SUFFIX)}"
    }

    /** Natural/jurídico implícito en el prefijo del RIF venezolano. */
    fun veTaxpayerType(identification: String): Int =
        if (veRifKey(identification).firstOrNull() in VE_LEGAL_PREFIXES) TAXPAYER_JURIDICO else TAXPAYER_NATURAL

    private fun validatePanama(input: ClientFiscalInput): List<ClientFieldError> {
        val errors = mutableListOf<ClientFieldError>()
        validateCommon(input, errors, nameRequired = input.clientTypeId != CONSUMIDOR_FINAL)
        val identification = input.identification.trim()
        when (input.clientTypeId) {
            CONTRIBUYENTE, GOBIERNO -> {
                val typeLabel = if (input.clientTypeId == GOBIERNO) "gobierno" else "contribuyente"
                if (isGenericIdentification("PA", identification) || identification.length < PA_IDENTIFICATION_MIN) {
                    errors += ClientFieldError("identification", "La cédula/RUC es obligatoria para un cliente $typeLabel")
                }
                if (!PA_DV_PATTERN.matches(input.dv.trim())) {
                    errors += ClientFieldError("dv", "El DV es obligatorio (1 o 2 dígitos) para un cliente $typeLabel")
                }
                if (input.taxpayerTypeId !in setOf(TAXPAYER_NATURAL, TAXPAYER_JURIDICO)) {
                    errors += ClientFieldError("taxpayerTypeId", "Seleccione si el cliente es natural o jurídico")
                }
                if (input.clientTypeId == GOBIERNO && input.taxpayerTypeId != TAXPAYER_JURIDICO) {
                    errors += ClientFieldError("taxpayerTypeId", "Un cliente gobierno debe ser jurídico")
                }
                if (input.addressLevel1.isBlank() || input.addressLevel2.isBlank() || input.addressLevel3.isBlank()) {
                    errors += ClientFieldError("addressLevel", "Seleccione provincia, distrito y corregimiento")
                }
            }
            CONSUMIDOR_FINAL -> {
                if (input.dv.isNotBlank() && !PA_DV_PATTERN.matches(input.dv.trim())) {
                    errors += ClientFieldError("dv", "El DV debe tener 1 o 2 dígitos")
                }
            }
            EXTRANJERO -> {
                if (identification.isEmpty()) {
                    errors += ClientFieldError("identification", "El número de identificación o pasaporte es obligatorio")
                }
                if (input.foreignAuthTypeId?.trim() !in FOREIGN_ID_TYPES) {
                    errors += ClientFieldError("foreignAuthTypeId", "Seleccione el tipo de identificación extranjera")
                }
                if ((input.foreignCountryId ?: 0) <= 0) {
                    errors += ClientFieldError("foreignCountryId", "Seleccione el país del cliente extranjero")
                }
            }
            else -> errors += ClientFieldError("clientTypeId", "Seleccione un tipo de cliente válido")
        }
        val phone = input.phone.trim()
        if (phone.isNotEmpty() && !PA_PHONE_PATTERN.matches(phone)) {
            errors += ClientFieldError("phone", "El teléfono debe tener el formato 9999-9999")
        }
        return errors
    }

    private fun validateVenezuela(input: ClientFiscalInput): List<ClientFieldError> {
        val errors = mutableListOf<ClientFieldError>()
        validateCommon(input, errors)
        val rif = veRifKey(input.identification)
        if (rif.isEmpty()) {
            errors += ClientFieldError("identification", "El RIF o la cédula es obligatorio")
        } else if (!VE_RIF_PATTERN.matches(rif) || isGenericIdentification("VE", rif)) {
            errors +=
                ClientFieldError(
                    "identification",
                    "El RIF/cédula debe empezar por V, E, J, G, P o C seguido de números (ej. V12345678, J123456789)",
                )
        } else if (rif.first() in VE_LEGAL_PREFIXES && input.address.trim().length < VE_ADDRESS_MIN) {
            errors += ClientFieldError("address", "La dirección fiscal es obligatoria para personas jurídicas")
        }
        val phone = input.phone.trim()
        if (phone.isNotEmpty() && (!VE_PHONE_PATTERN.matches(phone) || phone.count { it.isDigit() } < VE_PHONE_MIN_DIGITS)) {
            errors += ClientFieldError("phone", "El teléfono no tiene un formato válido")
        }
        return errors
    }

    private fun validateCommon(
        input: ClientFiscalInput,
        errors: MutableList<ClientFieldError>,
        nameRequired: Boolean = true,
    ) {
        val name = input.name.trim()
        if (name.isEmpty() && nameRequired) {
            errors += ClientFieldError("name", "El nombre o razón social es obligatorio")
        } else if (name.length > NAME_MAX) {
            errors += ClientFieldError("name", "El nombre no puede superar $NAME_MAX caracteres")
        }
        if (input.lastName.trim().length > LAST_NAME_MAX) {
            errors += ClientFieldError("lastName", "El apellido no puede superar $LAST_NAME_MAX caracteres")
        }
        if (input.identification.trim().length > IDENTIFICATION_MAX) {
            errors += ClientFieldError("identification", "La identificación no puede superar $IDENTIFICATION_MAX caracteres")
        }
        if (input.address.trim().length > ADDRESS_MAX) {
            errors += ClientFieldError("address", "La dirección no puede superar $ADDRESS_MAX caracteres")
        }
        if (input.phone.trim().length > PHONE_MAX) {
            errors += ClientFieldError("phone", "El teléfono no puede superar $PHONE_MAX caracteres")
        }
        val email = input.email.trim()
        if (email.isNotEmpty()) {
            if (email.length > EMAIL_MAX) {
                errors += ClientFieldError("email", "El correo no puede superar $EMAIL_MAX caracteres")
            } else if (!EMAIL_PATTERN.matches(email)) {
                errors += ClientFieldError("email", "El correo electrónico no es válido")
            }
        }
    }
}

/** Datos del cliente que deciden si puede guardarse (ya combinados con los actuales en una edición). */
data class ClientFiscalInput(
    val countryCode: String,
    val clientTypeId: Int,
    val taxpayerTypeId: Int,
    val identification: String,
    val dv: String = "",
    val name: String,
    val lastName: String = "",
    val address: String = "",
    val addressLevel1: String = "",
    val addressLevel2: String = "",
    val addressLevel3: String = "",
    val phone: String = "",
    val email: String = "",
    val foreignAuthTypeId: String? = null,
    val foreignCountryId: Int? = null,
)

data class ClientFieldError(
    val field: String,
    val message: String,
)

fun CreateClientRequest.toFiscalInput(countryCode: String): ClientFiscalInput =
    ClientFiscalInput(
        countryCode = countryCode,
        clientTypeId = clientTypeId,
        taxpayerTypeId = taxpayerTypeId,
        identification = identification,
        dv = dv,
        name = name,
        lastName = lastName,
        address = address,
        addressLevel1 = addressLevel1,
        addressLevel2 = addressLevel2,
        addressLevel3 = addressLevel3,
        phone = phone,
        email = email,
        foreignAuthTypeId = foreignAuthTypeId,
        foreignCountryId = foreignCountryId,
    )

/**
 * Edición: el repositorio conserva el valor actual cuando la petición trae en
 * blanco identificación, dirección, ubicación, teléfono, correo, tipo o país
 * extranjero; la validación debe ver ese mismo resultado.
 */
fun CreateClientRequest.toFiscalInput(
    countryCode: String,
    existing: Client,
): ClientFiscalInput =
    toFiscalInput(countryCode).copy(
        clientTypeId = if (clientTypeId > 0) clientTypeId else existing.clientTypeId,
        taxpayerTypeId = if (taxpayerTypeId > 0) taxpayerTypeId else existing.taxpayerTypeId,
        identification = identification.ifBlank { existing.identification },
        address = address.ifBlank { existing.address },
        addressLevel1 = addressLevel1.ifBlank { existing.addressLevel1 },
        addressLevel2 = addressLevel2.ifBlank { existing.addressLevel2 },
        addressLevel3 = addressLevel3.ifBlank { existing.addressLevel3 },
        phone = phone.ifBlank { existing.phone },
        email = email.ifBlank { existing.email },
        foreignAuthTypeId = foreignAuthTypeId?.takeIf { it.isNotBlank() } ?: existing.foreignAuthTypeId,
        foreignCountryId = foreignCountryId?.takeIf { it > 0 } ?: existing.foreignCountryId,
    )
