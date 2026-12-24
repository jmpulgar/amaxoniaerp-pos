package com.amaxoniaerp.features.kiosk.data.fiscal

import com.amaxoniaerp.core.database.dbQuery
import com.amaxoniaerp.features.kiosk.data.KioskChargeStore
import com.amaxoniaerp.features.kiosk.data.KioskOrderTable
import com.amaxoniaerp.features.kiosk.data.KioskSchemaInspector
import com.amaxoniaerp.features.kiosk.data.storedToInstantString
import com.amaxoniaerp.features.kiosk.domain.KioskOrderEstado
import com.amaxoniaerp.features.kiosk.domain.fiscal.KioskFiscalPendingDto
import com.amaxoniaerp.features.sales.data.SalesFacturaTableFactory
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.JoinType
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.Table
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.update
import java.math.RoundingMode
import java.time.LocalDate
import com.amaxoniaerp.core.database.SchemaDimensions as S

/** Proyección de `caja.impresora_fiscal` (JSON de Flow › Caja › Impresora fiscal). */
object KioskFiscalPrinterTable : Table("caja") {
    val idCaja = varchar("id", S.VARCHAR_LENGTH_36)
    val impresoraFiscal = text("impresora_fiscal").nullable()
}

/** Boleto fiscal de `kiosco_pedido` (migración 2026-12-24-KIOSCO-PEDIDO-FISCAL). */
object KioskFiscalTicketTable : Table("kiosco_pedido") {
    val id = char("id", S.VARCHAR_LENGTH_36)
    val fiscalTicket = char("fiscal_ticket", TICKET_HASH_LENGTH).nullable()
    val fiscalTicketVence = long("fiscal_ticket_vence").nullable()
}

private const val TICKET_HASH_LENGTH = 64

/** Qué cajas imprimen fiscal y qué ventas del kiosco siguen sin número. El número sólo lo escribe Flow. */
class KioskFiscalRepository(
    private val schemaInspector: KioskSchemaInspector = KioskSchemaInspector(),
    private val chargeStore: KioskChargeStore = KioskChargeStore(schemaInspector),
) {
    /** false si el país no usa máquinas fiscales, la caja no tiene una o falta alguna migración. */
    suspend fun hasPrinter(
        database: Database,
        countryCode: String,
        idCaja: String,
    ): Boolean {
        if (countryCode.uppercase() !in COUNTRIES) return false
        if (PRINTER_COLUMN !in schemaInspector.columns(database, KioskFiscalPrinterTable.tableName)) return false
        if (TICKET_COLUMN !in schemaInspector.columns(database, KioskFiscalTicketTable.tableName)) return false
        return dbQuery(database) {
            KioskFiscalPrinterTable
                .select(KioskFiscalPrinterTable.impresoraFiscal)
                .where { KioskFiscalPrinterTable.idCaja eq idCaja }
                .singleOrNull()
                ?.get(KioskFiscalPrinterTable.impresoraFiscal)
                .orEmpty()
                .isNotBlank()
        }
    }

    /** Escribe (o reemplaza) el boleto del pedido. */
    suspend fun saveTicket(
        database: Database,
        orderId: String,
        hash: String,
        expiresAtEpochSeconds: Long,
    ) {
        dbQuery(database) {
            KioskFiscalTicketTable.update({ KioskFiscalTicketTable.id eq orderId }) {
                it[fiscalTicket] = hash
                it[fiscalTicketVence] = expiresAtEpochSeconds
            }
        }
    }

    /** Ventas facturadas de esta caja sin número fiscal, de la más vieja a la más nueva. */
    suspend fun pending(
        database: Database,
        countryCode: String,
        deviceId: String,
        since: LocalDate,
    ): List<KioskFiscalPendingDto> {
        val hasCharge = chargeStore.isAvailable(database)
        return dbQuery(database) {
            val factura = SalesFacturaTableFactory.forCountry(countryCode)
            KioskOrderTable
                .join(factura, JoinType.INNER, KioskOrderTable.idFactura, factura.idFactura)
                .select(KioskOrderTable.id, KioskOrderTable.codigoPedido, KioskOrderTable.total, KioskOrderTable.creadoEn)
                .where {
                    (KioskOrderTable.idDispositivo eq deviceId) and
                        (KioskOrderTable.fecha greaterEq since) and
                        (KioskOrderTable.estado eq KioskOrderEstado.FACTURADO) and
                        (factura.codEstatus eq INVOICED) and
                        (factura.codFacturaFiscal inList WITHOUT_NUMBER)
                }.orderBy(KioskOrderTable.creadoEn to SortOrder.ASC)
                .limit(PENDING_LIMIT)
                .map { row ->
                    val orderId = row[KioskOrderTable.id].trim()
                    KioskFiscalPendingDto(
                        orderId = orderId,
                        orderNumber = row[KioskOrderTable.codigoPedido],
                        total = row[KioskOrderTable.total].setScale(2, RoundingMode.HALF_UP).toPlainString(),
                        charge = if (hasCharge) chargeStore.find(orderId)?.toDto() else null,
                        createdAt = row[KioskOrderTable.creadoEn].storedToInstantString(countryCode),
                    )
                }
        }
    }

    private companion object {
        /** Países con máquinas fiscales (en Flow, `Capacidad::IMPRESORA_FISCAL`). */
        val COUNTRIES = setOf("VE")
        const val PRINTER_COLUMN = "impresora_fiscal"
        const val TICKET_COLUMN = "fiscal_ticket"

        /** `factura.cod_estatus` de una venta facturada (3 = anulada). */
        const val INVOICED = 2

        /** Vacío o en ceros = sin número, igual que `Flow\Fiscal\Infraestructura\Sql::numeroFiscal`. */
        val WITHOUT_NUMBER = listOf("", "0", "00000000", "0000000000")
        const val PENDING_LIMIT = 50
    }
}
