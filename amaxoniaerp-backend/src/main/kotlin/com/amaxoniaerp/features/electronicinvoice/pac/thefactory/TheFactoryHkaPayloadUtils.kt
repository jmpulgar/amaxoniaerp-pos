package com.amaxoniaerp.features.electronicinvoice.pac.thefactory

import com.amaxoniaerp.features.companies.data.PriceDecimals
import com.amaxoniaerp.features.electronicinvoice.domain.FEFormaPagoData
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Clock
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

private const val ITBMS_RATE_7 = 7.0
private const val ITBMS_RATE_10 = 10.0
private const val ITBMS_RATE_15 = 15.0
private const val ISO_DATE_LENGTH = 10
private const val BRANCH_CODE_LENGTH = 4
private const val BILLING_POINT_LENGTH = 3

/**
 * Mapea el porcentaje de IVA/ITBMS al código del catálogo The Factory.
 * 7% → "01", 10% → "02", 15% → "03", otro → "00" (exento).
 */
internal fun mapTasaITBMS(piva: Double): String =
    when {
        piva == ITBMS_RATE_7 || isApprox(piva, ITBMS_RATE_7) -> "01"
        piva == ITBMS_RATE_10 || isApprox(piva, ITBMS_RATE_10) -> "02"
        piva == ITBMS_RATE_15 || isApprox(piva, ITBMS_RATE_15) -> "03"
        else -> "00"
    }

/** Catálogo DGI de tasas ITBMS (código → porcentaje), en orden de preferencia. */
private val TASAS_ITBMS_DGI: List<Pair<String, BigDecimal>> =
    listOf(
        "00" to BigDecimal.ZERO,
        "01" to BigDecimal.valueOf(ITBMS_RATE_7),
        "02" to BigDecimal.valueOf(ITBMS_RATE_10),
        "03" to BigDecimal.valueOf(ITBMS_RATE_15),
    )

/** Tolerancia DGI entre el ITBMS informado y round(precioItem × tasa, 2). */
private val ITBMS_TOLERANCIA: BigDecimal = BigDecimal("0.01")
private val CIEN: BigDecimal = BigDecimal.valueOf(100)

/**
 * Código de tasa ITBMS que la DGI aceptará para el ítem (regla 2152:
 * `valorITBMS == round(precioItem × tasa, 2)` con tolerancia de 0.01).
 *
 * Se prueba primero la tasa registrada en la línea ([piva] → [mapTasaITBMS]) y
 * luego el resto del catálogo. Así una tasa no estándar guardada en el detalle
 * (p. ej. 6.99 % u 8 % derivada de precios con ITBMS redondeados en el POS,
 * que antes caía en "00" exento con ITBMS > 0) se corrige a la tasa real
 * cuando los montos cuadran con ella.
 *
 * @return el código, o `null` si el ITBMS de la línea no corresponde a
 *   ninguna tasa del catálogo (los montos de la venta son inválidos).
 */
internal fun resolveTasaITBMS(
    piva: Double,
    precioItem: BigDecimal,
    valorITBMS: BigDecimal,
): String? {
    val registrada = mapTasaITBMS(piva)
    val candidatas = TASAS_ITBMS_DGI.sortedByDescending { (codigo, _) -> codigo == registrada }
    return candidatas
        .firstOrNull { (_, tasa) -> itbmsCuadraConTasa(precioItem, valorITBMS, tasa) }
        ?.first
}

private fun itbmsCuadraConTasa(
    precioItem: BigDecimal,
    valorITBMS: BigDecimal,
    tasa: BigDecimal,
): Boolean {
    // Exento: el ITBMS debe ser exactamente cero (no se aplica tolerancia).
    if (tasa.signum() == 0) return valorITBMS.signum() == 0
    val esperado = precioItem.multiply(tasa).divide(CIEN, 2, RoundingMode.HALF_UP)
    return esperado.subtract(valorITBMS).abs() <= ITBMS_TOLERANCIA
}

private fun isApprox(
    a: Double,
    b: Double,
    epsilon: Double = 0.01,
): Boolean = kotlin.math.abs(a - b) < epsilon

internal fun normalizeTipoClienteFE(value: String): String {
    val trimmed = value.trim()
    return if (trimmed.isBlank() || trimmed == "0") "02" else trimmed
}

/**
 * Normaliza un código a 2 dígitos con cero al frente (ej. "1" → "01").
 */
internal fun normalizeToTwoDigits(value: String): String {
    val trimmed = value.trim()
    return if (trimmed.length == 1) "0$trimmed" else trimmed
}

/**
 * Normaliza el código de sucursal emisor a 4 dígitos con ceros al frente (ej. "1" → "0001").
 */
internal fun normalizeCodigoSucursal(value: String?): String {
    val trimmed = value?.trim().orEmpty()
    return if (trimmed.isNotBlank() && trimmed.all(Char::isDigit) && trimmed.length <= BRANCH_CODE_LENGTH) {
        trimmed.padStart(BRANCH_CODE_LENGTH, '0')
    } else {
        trimmed
    }
}

/**
 * Normaliza el punto de facturación fiscal a 3 dígitos con ceros al frente (ej. "1" → "001").
 */
internal fun normalizePuntoFacturacion(value: String?): String {
    val trimmed = value?.trim().orEmpty()
    return if (trimmed.isNotBlank() && trimmed.all(Char::isDigit) && trimmed.length <= BILLING_POINT_LENGTH) {
        trimmed.padStart(BILLING_POINT_LENGTH, '0')
    } else {
        trimmed
    }
}

/**
 * Formatea la fecha de la factura al formato ISO 8601 (yyyy-MM-dd'T'HH:mm:ss).
 * La fecha viene en formato "yyyy-MM-dd" desde la DB.
 */
internal fun formatFechaEmisionForPayload(fecha: String?): String {
    if (fecha.isNullOrBlank()) {
        return LocalDate.now().format(DateTimeFormatter.ISO_DATE) + "T00:00:00-05:00"
    }
    return try {
        val localDate = LocalDate.parse(fecha.trim().take(ISO_DATE_LENGTH))
        localDate.format(DateTimeFormatter.ISO_DATE) + "T00:00:00-05:00"
    } catch (_: Exception) {
        LocalDate.now().format(DateTimeFormatter.ISO_DATE) + "T00:00:00-05:00"
    }
}

/**
 * Q7: fecha de inicio de contingencia = hora ACTUAL del envío en ISO 8601 con
 * offset. Derivarla de la fecha histórica de la factura hace que la DGI
 * rechace con 1508 ("tiempo excesivo en operación en contingencia") cuando
 * supera las 72 horas.
 */
internal fun formatFechaContingenciaForPayload(clock: Clock): String =
    OffsetDateTime.now(clock).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)

/**
 * Formatea la fecha de vencimiento al formato ISO 8601 (yyyy-MM-dd'T'HH:mm:ss) para cuotas a crédito.
 */
internal fun formatFechaVencimientoForPayload(fecha: String?): String =
    try {
        val baseDate =
            if (!fecha.isNullOrBlank()) {
                LocalDate.parse(fecha.trim().take(ISO_DATE_LENGTH))
            } else {
                LocalDate.now()
            }
        baseDate.plusDays(30).format(DateTimeFormatter.ISO_DATE) + "T00:00:00-05:00"
    } catch (_: Exception) {
        LocalDate.now().plusDays(30).format(DateTimeFormatter.ISO_DATE) + "T00:00:00-05:00"
    }

/**
 * Extensión para formatear Double a String con N decimales exactos.
 */
internal fun Double.formatDecimals(scale: Int): String =
    BigDecimal
        .valueOf(this)
        .setScale(scale, RoundingMode.HALF_UP)
        .toPlainString()

internal fun FEFormaPagoData.isCashPayment(): Boolean {
    val siglas = siglas?.uppercase()?.trim()
    return esCash || siglas in setOf("EF", "CASH", "EFECTIVO") || formaPagoFact == "02"
}

/**
 * Unitario para la DGI: 2 decimales siempre que cantidad × precio llegue al mismo importe; si no,
 * hasta [PriceDecimals.MAX] (misma regla que `FlowDecimalesPrecio::paraLinea` del administrativo).
 */
internal fun formatPrecioUnitario(
    cantidad: BigDecimal,
    precio: BigDecimal,
): String {
    val withCents = precio.setScale(2, RoundingMode.HALF_UP)
    val amountWithCents = (cantidad * withCents).setScale(2, RoundingMode.HALF_UP)
    val amount = (cantidad * precio).setScale(2, RoundingMode.HALF_UP)
    val price = if (amountWithCents == amount) withCents else precio.setScale(PriceDecimals.MAX, RoundingMode.HALF_UP)
    return price.toPlainString()
}
