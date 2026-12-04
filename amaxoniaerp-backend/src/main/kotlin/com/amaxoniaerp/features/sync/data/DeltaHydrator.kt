package com.amaxoniaerp.features.sync.data

import com.amaxoniaerp.features.clients.data.ClientSucursalTable
import com.amaxoniaerp.features.clients.data.ClientsTable
import com.amaxoniaerp.features.items.data.ItemsTableFactory
import com.amaxoniaerp.features.items.data.mapRowToProductSync
import com.amaxoniaerp.features.pos.data.CajaFormaPagoTable
import com.amaxoniaerp.features.pos.data.CajaFormaTable
import com.amaxoniaerp.features.sync.domain.ClientTypeSyncDto
import com.amaxoniaerp.features.sync.domain.PromotionDetailSyncDto
import com.amaxoniaerp.features.sync.domain.PromotionSyncDto
import com.amaxoniaerp.features.sync.domain.SyncEntityType
import com.amaxoniaerp.features.sync.domain.SyncScope
import org.jetbrains.exposed.sql.Query
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.andWhere
import org.jetbrains.exposed.sql.selectAll

/**
 * Hidratación del delta: dado (entity_type, entity_id) resuelve el efecto
 * real para el dispositivo — UPSERT con la fila vigente si existe y está en
 * alcance, DELETE si no existe o quedó fuera de alcance (scope-exit, §18.3).
 */
class DeltaHydrator(
    private val reader: SyncCatalogReader,
) {
    fun hydrate(
        type: SyncEntityType,
        entityId: String,
        countryCode: String,
        scope: SyncScope,
    ): Hydrated = hydrateOne(type, entityId, countryCode, scope, smallLists = mutableMapOf())

    /**
     * Hidrata una página del feed en lote: los productos y clientes (el grueso del feed) se leen
     * con un `IN` por tipo en lugar de un SELECT por cambio, y los catálogos pequeños se cargan
     * una sola vez por página. El resultado es el mismo, en el mismo orden, que llamar
     * [hydrate] por cada cambio.
     */
    fun hydrateAll(
        changes: List<Pair<SyncEntityType, String>>,
        countryCode: String,
        scope: SyncScope,
    ): List<Hydrated> {
        val productRows = loadProductRows(changes, countryCode)
        val clientRows = loadClientRows(changes)
        val smallLists = mutableMapOf<SyncEntityType, List<Any>>()
        return changes.map { (type, entityId) ->
            when (type) {
                SyncEntityType.PRODUCT ->
                    productFromRow(productRows[productKey(entityId)], countryCode, scope)
                SyncEntityType.CLIENT ->
                    // Sin coincidencia exacta se repite la búsqueda individual: la igualdad de MySQL
                    // ignora mayúsculas/espacios finales y el lote se indexa por el valor exacto.
                    clientRows[entityId]?.let { clientFromRow(it, scope) } ?: hydrateClient(entityId, scope)
                else -> hydrateOne(type, entityId, countryCode, scope, smallLists)
            }
        }
    }

    private fun hydrateOne(
        type: SyncEntityType,
        entityId: String,
        countryCode: String,
        scope: SyncScope,
        smallLists: MutableMap<SyncEntityType, List<Any>>,
    ): Hydrated =
        when (type) {
            SyncEntityType.PRODUCT -> hydrateProduct(entityId, countryCode, scope)
            SyncEntityType.CLIENT -> hydrateClient(entityId, scope)
            SyncEntityType.CLIENT_BRANCH ->
                hydrateByIntId(ClientSucursalTable.selectAll(), ClientSucursalTable.sucursalId, entityId) {
                    mapClientBranchSync(it)
                }
            SyncEntityType.CLIENT_TYPE ->
                hydrateFromList(entityId) { smallLists.getOrPut(type) { reader.loadClientTypes() } }
            SyncEntityType.PROMOTION ->
                hydrateFromList(entityId) { smallLists.getOrPut(type) { reader.promotionPage().items } }
            SyncEntityType.PROMOTION_DETAIL ->
                hydrateFromList(entityId) { smallLists.getOrPut(type) { reader.promotionDetailPage().items } }
            SyncEntityType.PAYMENT_METHOD ->
                hydrateByIntId(CajaFormaPagoTable.selectAll(), CajaFormaPagoTable.idFormaPago, entityId) {
                    mapPaymentMethodSync(it)
                }
            SyncEntityType.CAJA_PAYMENT_METHOD -> hydrateComposite(entityId)
        }

    private fun productKey(entityId: String): Int = entityId.toIntOrNull() ?: -1

    private fun loadProductRows(
        changes: List<Pair<SyncEntityType, String>>,
        countryCode: String,
    ): Map<Int, ResultRow> {
        val ids = changes.filter { it.first == SyncEntityType.PRODUCT }.map { productKey(it.second) }.distinct()
        if (ids.isEmpty()) return emptyMap()
        val table = ItemsTableFactory.getTableForCountry(countryCode)
        return ids
            .chunked(BATCH_SIZE)
            .flatMap { chunk -> table.selectAll().where { table.idItem inList chunk }.toList() }
            .associateBy { it[table.idItem] }
    }

    private fun loadClientRows(changes: List<Pair<SyncEntityType, String>>): Map<String, ResultRow> {
        val ids = changes.filter { it.first == SyncEntityType.CLIENT }.map { it.second }.distinct()
        if (ids.isEmpty()) return emptyMap()
        return ids
            .chunked(BATCH_SIZE)
            .flatMap { chunk -> ClientsTable.selectAll().where { ClientsTable.idCliente inList chunk }.toList() }
            .associateBy { it[ClientsTable.idCliente] }
    }

    private fun hydrateProduct(
        entityId: String,
        countryCode: String,
        scope: SyncScope,
    ): Hydrated {
        val table = ItemsTableFactory.getTableForCountry(countryCode)
        val rows =
            table
                .selectAll()
                .andWhere { table.idItem eq productKey(entityId) }
                .limit(1)
                .toList()
        return productFromRow(rows.firstOrNull(), countryCode, scope)
    }

    private fun productFromRow(
        row: ResultRow?,
        countryCode: String,
        scope: SyncScope,
    ): Hydrated {
        if (row == null) return Hydrated.Delete
        val dto = mapRowToProductSync(row, countryCode)
        if (!scope.allProducts && dto.department !in scope.departmentIds) return Hydrated.Delete
        return Hydrated.Upsert(dto)
    }

    private fun hydrateClient(
        entityId: String,
        scope: SyncScope,
    ): Hydrated {
        val rows =
            ClientsTable
                .selectAll()
                .andWhere { ClientsTable.idCliente eq entityId }
                .limit(1)
                .toList()
        val row = rows.firstOrNull() ?: return Hydrated.Delete
        return clientFromRow(row, scope)
    }

    private fun clientFromRow(
        row: ResultRow,
        scope: SyncScope,
    ): Hydrated {
        val dto = mapClientSync(row)
        if (scope.branchIds.isNotEmpty() && dto.idSucursal !in scope.branchIds) return Hydrated.Delete
        if (scope.zoneCodes.isNotEmpty() && (dto.codZona == null || dto.codZona !in scope.zoneCodes)) return Hydrated.Delete
        return Hydrated.Upsert(dto)
    }

    private fun hydrateByIntId(
        base: Query,
        keyColumn: org.jetbrains.exposed.sql.Column<Int>,
        entityId: String,
        map: (org.jetbrains.exposed.sql.ResultRow) -> Any,
    ): Hydrated {
        val rows =
            base
                .andWhere { keyColumn eq (entityId.toIntOrNull() ?: -1) }
                .limit(1)
                .toList()
        val row = rows.firstOrNull() ?: return Hydrated.Delete
        return Hydrated.Upsert(map(row))
    }

    private fun hydrateFromList(
        entityId: String,
        load: () -> List<Any>,
    ): Hydrated {
        val dto =
            load().firstOrNull { dto ->
                when (dto) {
                    is ClientTypeSyncDto -> dto.id.toString() == entityId
                    is PromotionSyncDto -> dto.id == entityId
                    is PromotionDetailSyncDto -> dto.id == entityId
                    else -> false
                }
            } ?: return Hydrated.Delete
        return Hydrated.Upsert(dto)
    }

    private fun hydrateComposite(entityId: String): Hydrated {
        val parts = entityId.split(':')
        if (parts.size != 2) return Hydrated.Delete
        val rows =
            CajaFormaTable
                .selectAll()
                .andWhere {
                    (CajaFormaTable.idCaja eq parts[0]) and (CajaFormaTable.idFormaPago eq (parts[1].toIntOrNull() ?: -1))
                }.limit(1)
                .toList()
        val row = rows.firstOrNull() ?: return Hydrated.Delete
        return Hydrated.Upsert(mapCajaPaymentMethodSync(row))
    }

    sealed interface Hydrated {
        data class Upsert(
            val payload: Any,
        ) : Hydrated

        data object Delete : Hydrated
    }

    private companion object {
        /** Ids por `IN` en la hidratación por lote (acota el tamaño de la sentencia). */
        const val BATCH_SIZE = 500
    }
}
