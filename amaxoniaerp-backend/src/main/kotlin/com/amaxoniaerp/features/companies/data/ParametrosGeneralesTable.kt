package com.amaxoniaerp.features.companies.data

import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.Table
import com.amaxoniaerp.core.database.SchemaDimensions as S

/**
 * Columnas comunes a VE y PA en parametros_generales.
 */
abstract class BaseParametrosGeneralesTable(
    name: String = "parametros_generales",
) : Table(name) {
    val codEmpresa = integer("cod_empresa")
    val defaultCodClienteFactura = varchar("default_cod_cliente_factura", S.VARCHAR_LENGTH_80)
    val defaultIdFormaPagoFactura = integer("default_id_formapago_factura")
    val porcentajeImpuestoPrincipal = decimal("porcentaje_impuesto_principal", S.DECIMAL_PRECISION_10, 2)
    val validarStock = varchar("validar_stock", 2)
    val diasVencimiento = integer("dias_vencimiento")
    val codAlmacen = integer("cod_almacen")
    val rif = varchar("rif", S.VARCHAR_LENGTH_50).nullable()

    // moneda base existe en ambos pero con nombre de columna distinto en cada esquema
    val abrMonedaBase = varchar("moneda", S.VARCHAR_LENGTH_50)
    val monedaBase = integer("moneda_base").nullable()

    /**
     * Precios en una moneda (`moneda_secundaria`) y cobro en otra (`moneda_base`). Lo decide el país,
     * igual que en Flow (`Capacidad::MULTIMONEDA`); el parámetro `multi_moneda` no se consulta porque
     * hay empresas que facturan con tasa y lo tienen en "No".
     */
    open fun usaMultimoneda(row: ResultRow): Boolean = false
}

/** Venezuela: multimoneda + impresora fiscal + IGTF. */
object ParametrosGeneralesTableVE : BaseParametrosGeneralesTable() {
    val monedaSecundaria = integer("moneda_secundaria")
    val abrMonedaSecundaria = varchar("moneda_secundaria_abr", S.VARCHAR_LENGTH_50)
    val igtf = decimal("igtf", S.DECIMAL_PRECISION_10, S.DECIMAL_SCALE_6).nullable()
    val impresionDirecta = varchar("impresion_directa", 2) // "Si" / "No"

    override fun usaMultimoneda(row: ResultRow): Boolean = row[monedaSecundaria] != row[monedaBase]
}

/** Panamá: sin multimoneda, sin IGTF, impresion_directa es tinyint. */
object ParametrosGeneralesTablePA : BaseParametrosGeneralesTable() {
    val bloquearItbms = varchar("bloquear_itbms", 2).default("NO")
    val facturarCero = bool("facturar_cero").default(false)
    val impresionDirecta = bool("impresion_directa").default(false)
    val tipoFacturacion = integer("tipo_facturacion").default(0)
    val tokenEmpresa = varchar("token_empresa", S.VARCHAR_LENGTH_500).nullable()
    val tokenPassword = varchar("token_password", S.VARCHAR_LENGTH_500).nullable()
    val direccionEnvio = varchar("direccion_envio", S.VARCHAR_LENGTH_500).nullable()
    val apiTheFactoryHka = varchar("api_thefactoryhka", S.VARCHAR_LENGTH_500).nullable()
    val tipoEmision = varchar("tipoEmision", S.VARCHAR_LENGTH_5).nullable()
    val destinoOperacion = varchar("destinoOperacion", S.VARCHAR_LENGTH_5).nullable()
    val procesoGeneracion = varchar("procesoGeneracion", S.VARCHAR_LENGTH_5).nullable()
    val codigoSucursalEmisor = varchar("codigoSucursalEmisor", S.VARCHAR_LENGTH_20).nullable()
    val puntoFacturacionFiscal = varchar("puntoFacturacionFiscal", S.VARCHAR_LENGTH_10).nullable()
    val fechaInicioContingencia = varchar("fechaInicioContingencia", S.VARCHAR_LENGTH_30).nullable()
    val motivoContingencia = varchar("motivoContingencia", S.VARCHAR_LENGTH_300).nullable()
}

/** Devuelve la tabla correcta según el país. */
object ParametrosGeneralesTableFactory {
    fun forCountry(countryCode: String): BaseParametrosGeneralesTable =
        when (countryCode.uppercase()) {
            "VE" -> ParametrosGeneralesTableVE
            "PA" -> ParametrosGeneralesTablePA
            else -> throw IllegalArgumentException("País no soportado en ParametrosGenerales: $countryCode")
        }
}

// ─── TasasCambio ─────────────────────────────────────────────────────────────

/**
 * Columnas comunes de tasas_cambio.
 * VE: tiene facturado, divisa, tasa_inversa, monedabase.
 * PA: solo id y tasa_inversa (sin `facturado`, sin multimoneda real).
 */
abstract class BaseTasasCambioTable(
    name: String = "tasas_cambio",
) : Table(name) {
    val id = long("id")
    val tasaInversa = decimal("tasa_inversa", S.DECIMAL_PRECISION_20, S.DECIMAL_SCALE_8)
    override val primaryKey = PrimaryKey(id)
}

/** Venezuela: campos de multimoneda activos. */
object TasasCambioTableVE : BaseTasasCambioTable() {
    val divisa = integer("divisa").nullable()
    val monedabase = integer("monedabase").nullable()
    val facturado = varchar("facturado", 1)
}

/** Panamá: solo el campo de tasa (sin facturado, sin divisa/monedabase). */
object TasasCambioTablePA : BaseTasasCambioTable()

/** Devuelve la tabla correcta según el país. */
object TasasCambioTableFactory {
    fun forCountry(countryCode: String): BaseTasasCambioTable =
        when (countryCode.uppercase()) {
            "VE" -> TasasCambioTableVE
            "PA" -> TasasCambioTablePA
            else -> TasasCambioTablePA
        }
}
