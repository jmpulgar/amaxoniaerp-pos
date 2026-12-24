package com.amaxoniaerp.features.kiosk.data

import com.amaxoniaerp.features.kiosk.domain.KioskCharge
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.Table
import org.jetbrains.exposed.sql.update
import com.amaxoniaerp.core.database.SchemaDimensions as S

/**
 * Columnas de cobro de `kiosco_pedido` (migración 2026-12-23-KIOSCO-PEDIDO-COBRO). Van en una
 * proyección aparte porque [KioskOrderTable] se lee con `selectAll()` y fallaría en una empresa que
 * aún no las tenga.
 */
object KioskOrderChargeTable : Table("kiosco_pedido") {
    val id = char("id", S.VARCHAR_LENGTH_36)
    val tasa = decimal("tasa", S.DECIMAL_PRECISION_20, S.DECIMAL_SCALE_8).nullable()
    val idTasa = long("id_tasa").nullable()
    val totalCobro = decimal("total_cobro", S.DECIMAL_PRECISION_18, 2).nullable()
    val monedaCobro = varchar("moneda_cobro", S.VARCHAR_LENGTH_10).nullable()
}

/** Monto a cobrar congelado de cada pedido. [save] y [find] se llaman dentro de una transacción. */
class KioskChargeStore(
    private val schemaInspector: KioskSchemaInspector = KioskSchemaInspector(),
) {
    /** true si la empresa tiene la migración (columnas de cobro y estado POR_VERIFICAR). */
    suspend fun isAvailable(database: Database): Boolean = COLUMN in schemaInspector.columns(database, KioskOrderChargeTable.tableName)

    fun save(
        orderId: String,
        charge: KioskCharge,
    ) {
        KioskOrderChargeTable.update({ KioskOrderChargeTable.id eq orderId }) {
            it[tasa] = charge.rate
            it[idTasa] = charge.idTasa.toLong()
            it[totalCobro] = charge.amount
            it[monedaCobro] = charge.currency
        }
    }

    fun find(orderId: String): KioskCharge? =
        KioskOrderChargeTable
            .select(
                KioskOrderChargeTable.tasa,
                KioskOrderChargeTable.idTasa,
                KioskOrderChargeTable.totalCobro,
                KioskOrderChargeTable.monedaCobro,
            ).where { KioskOrderChargeTable.id eq orderId }
            .singleOrNull()
            ?.let { row ->
                KioskCharge(
                    amount = row[KioskOrderChargeTable.totalCobro] ?: return null,
                    currency = row[KioskOrderChargeTable.monedaCobro].orEmpty(),
                    rate = row[KioskOrderChargeTable.tasa] ?: return null,
                    idTasa = row[KioskOrderChargeTable.idTasa]?.toInt() ?: 0,
                )
            }

    private companion object {
        const val COLUMN = "total_cobro"
    }
}
