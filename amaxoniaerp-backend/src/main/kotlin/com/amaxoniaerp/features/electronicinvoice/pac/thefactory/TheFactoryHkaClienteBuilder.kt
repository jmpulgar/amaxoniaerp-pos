package com.amaxoniaerp.features.electronicinvoice.pac.thefactory

import com.amaxoniaerp.features.electronicinvoice.domain.InvoiceFEContext

private val PHONE_PATTERN = Regex("^\\d{4}-\\d{4}$")
private val EMAIL_PATTERN = Regex("^[\\w.+-]+@[\\w.-]+\\.[a-zA-Z]{2,}$")
private const val DEFAULT_PHONE = "9999-9999"
private const val DEFAULT_EMAIL = "email@correo.com"
private const val DEFAULT_RUC = "00000"
private const val DEFAULT_DV = "00"
private const val DEFAULT_COUNTRY_ISO = "PA"
private const val CONSUMIDOR_FINAL = "02"
private const val EXTRANJERO = "04"
private const val TIPO_CONTRIBUYENTE_NATURAL = "1"
private const val MIN_IDENTIFICATION_LENGTH = 5
private const val EMAIL_MIN_LENGTH = 7
private const val ADDRESS_MIN_LENGTH = 4
private const val ADDRESS_MAX_LENGTH = 100
private const val DEFAULT_ADDRESS_CONTRIBUYENTE = "PANAMA"

/** Nombres de relleno que nunca deben viajar como razón social de un consumidor final. */
private val GENERIC_NAMES = setOf("consumidorfinal", "clientegeneral", "clientecontado", "contado", "general")

/**
 * Construye el bloque cliente del payload The Factory HKA:
 * normalización de tipo de contribuyente, RUC, teléfono, correo y
 * manejo de clientes extranjeros (tipo 04) y consumidor final (tipo 02).
 */
internal fun buildCliente(ctx: InvoiceFEContext): TheFactoryHkaCliente {
    val cliente = ctx.cliente

    // TipoClienteFE: si viene "0" o vacío, forzar a "02" (Consumidor Final)
    val tipoClienteFE = normalizeTipoClienteFE(cliente.tipoClienteFE)
    if (tipoClienteFE == CONSUMIDOR_FINAL) return buildConsumidorFinal(ctx)
    val esExtranjero = tipoClienteFE == EXTRANJERO
    val correoBase = cliente.correo?.takeIf { it.isNotBlank() } ?: DEFAULT_EMAIL

    return TheFactoryHkaCliente(
        tipoClienteFE = tipoClienteFE,
        tipoContribuyente = if (esExtranjero) null else cliente.tipoContribuyente,
        numeroRUC = rucFor(esExtranjero, cliente.identificacion),
        digitoVerificadorRUC =
            if (esExtranjero) null else cliente.dv?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_DV,
        razonSocial = cliente.nombre,
        direccion = direccionFor(tipoClienteFE, cliente.direccion),
        codigoUbicacion = if (esExtranjero) null else cliente.codigoUbicacion?.takeIf { it.isNotBlank() },
        telefono1 = telefonoFor(cliente.telefono),
        correoElectronico1 = correoFor(ctx.factura.tipoFactura, correoBase),
        tipoIdentificacion = if (esExtranjero) "01" else null,
        nroIdentificacionExtranjero = if (esExtranjero) cliente.identificacion else null,
        pais = if (esExtranjero) null else cliente.paisIso,
        paisExtranjero = if (esExtranjero) cliente.paisExtranjeroIso else null,
    )
}

/**
 * Consumidor final (02), según el ejemplo oficial de The Factory
 * (felwiki: `factura_a_consumidor_final`): solo `tipoClienteFE` y `pais` son
 * necesarios. Nunca se envían valores genéricos ("00000", "Consumidor final",
 * "9999-9999", correos ficticios): los nodos sin dato real se omiten. Si el
 * cajero registró cédula/nombre reales porque el cliente los pidió, se envían
 * tal cual (la cédula va en `numeroRUC`) y el DV solo si existe.
 */
private fun buildConsumidorFinal(ctx: InvoiceFEContext): TheFactoryHkaCliente {
    val cliente = ctx.cliente
    val identificacion = cliente.identificacion.trim().takeUnless(::isGenericIdentification)
    val correo =
        cliente.correo
            ?.trim()
            ?.takeIf { it.matches(EMAIL_PATTERN) && ctx.factura.tipoFactura != "factura_pos" }
    return TheFactoryHkaCliente(
        tipoClienteFE = CONSUMIDOR_FINAL,
        tipoContribuyente = identificacion?.let { TIPO_CONTRIBUYENTE_NATURAL },
        numeroRUC = identificacion,
        digitoVerificadorRUC =
            identificacion?.let { cliente.dv?.trim()?.takeIf { dv -> dv.isNotEmpty() && dv != DEFAULT_DV } },
        razonSocial = cliente.nombre.trim().takeUnless(::isGenericName),
        direccion = direccionFor(CONSUMIDOR_FINAL, cliente.direccion),
        telefono1 = cliente.telefono?.trim()?.takeIf { it.matches(PHONE_PATTERN) },
        correoElectronico1 = correo,
        pais = cliente.paisIso?.takeIf { it.isNotBlank() } ?: DEFAULT_COUNTRY_ISO,
    )
}

private fun isGenericIdentification(value: String): Boolean =
    value.length < MIN_IDENTIFICATION_LENGTH || value.all { it == '0' || it == '-' }

private fun isGenericName(value: String): Boolean {
    val normalized = value.lowercase().filter { it.isLetter() }
    return normalized.isEmpty() || normalized in GENERIC_NAMES
}

private fun direccionFor(
    tipoClienteFE: String,
    rawDireccion: String?,
): String? {
    val trimmed = rawDireccion?.trim().orEmpty()
    return when {
        trimmed.isNotEmpty() -> {
            val truncated = trimmed.take(ADDRESS_MAX_LENGTH)
            if (truncated.length < ADDRESS_MIN_LENGTH) {
                truncated.padEnd(ADDRESS_MIN_LENGTH, '.')
            } else {
                truncated
            }
        }
        tipoClienteFE in setOf("01", "03") -> DEFAULT_ADDRESS_CONTRIBUYENTE
        else -> null
    }
}

// RUC: si es extranjero, vaciar. Si tiene menos de 5 chars, enviar "00000"
private fun rucFor(
    esExtranjero: Boolean,
    identificacion: String,
): String? =
    when {
        esExtranjero -> null
        identificacion.length < MIN_IDENTIFICATION_LENGTH -> DEFAULT_RUC
        else -> identificacion
    }

// Teléfono: validar formato "9999-9999"
private fun telefonoFor(telefono: String?): String =
    telefono?.let {
        if (it.matches(PHONE_PATTERN)) it else DEFAULT_PHONE
    } ?: DEFAULT_PHONE

private fun correoFor(
    tipoFactura: String?,
    correoBase: String,
): String? =
    if (tipoFactura == "factura_pos") {
        null
    } else {
        val validated = if (correoBase.matches(EMAIL_PATTERN)) correoBase else DEFAULT_EMAIL
        validated.padStart(EMAIL_MIN_LENGTH, '0')
    }
