package com.amaxoniaerp.features.companies.data

import org.jetbrains.exposed.sql.Column
import org.jetbrains.exposed.sql.Key
import org.jetbrains.exposed.sql.Table
import org.jetbrains.exposed.sql.transactions.TransactionManager
import org.slf4j.LoggerFactory
import java.math.BigDecimal
import java.sql.ResultSet
import java.sql.SQLException

/**
 * Decimales del precio unitario y del costo de cada empresa (`parametros_generales.decimales_precio`).
 * Solo afectan al unitario: importes de línea, impuesto, descuentos, totales y pagos van siempre a 2.
 */
object PriceDecimals {
    const val DEFAULT = 2
    const val MAX = 5
    private const val COLUMN = "decimales_precio"
    private val logger = LoggerFactory.getLogger(PriceDecimals::class.java)
    private val memoKey = Key<Int>()

    /** Ausente o inválido = [DEFAULT]; el resto se acota a 2..5. */
    fun normalize(value: Int?): Int = value?.coerceIn(DEFAULT, MAX) ?: DEFAULT

    /**
     * Valor de la empresa de la transacción actual, leído una sola vez por transacción. La columna
     * depende de una migración del administrativo, así que se busca en los metadatos y no en la
     * declaración de Exposed (un `selectAll` fallaría en las bases que aún no la tienen).
     */
    fun current(): Int = TransactionManager.current().getOrCreate(memoKey) { read() }

    private fun read(): Int =
        try {
            TransactionManager.current().exec("SELECT * FROM parametros_generales ORDER BY cod_empresa LIMIT 1", transform = ::fromRow)
                ?: DEFAULT
        } catch (e: SQLException) {
            logger.info("decimales_precio no disponible en el tenant: {}", e.javaClass.simpleName)
            DEFAULT
        }

    private fun fromRow(rs: ResultSet): Int {
        val meta = rs.metaData
        val index = (1..meta.columnCount).firstOrNull { meta.getColumnLabel(it).equals(COLUMN, ignoreCase = true) }
        return if (index != null && rs.next()) normalize(rs.getString(index)?.trim()?.toIntOrNull()) else DEFAULT
    }
}

/**
 * Declara una columna de precio o costo unitario. Exposed recorta al LEER a la escala declarada
 * (HALF_EVEN), por eso se declara con la máxima; la escala real la fija la base (2 salvo que la
 * empresa la amplíe).
 */
internal fun Table.unitPrice(name: String): Column<BigDecimal> = decimal(name, DECLARED_PRECISION, PriceDecimals.MAX)

private const val DECLARED_PRECISION = 20
