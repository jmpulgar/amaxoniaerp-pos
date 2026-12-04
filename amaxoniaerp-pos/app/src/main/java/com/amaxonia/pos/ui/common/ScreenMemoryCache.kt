package com.amaxonia.pos.ui.common

import com.amaxonia.pos.domain.model.Transaction
import com.amaxonia.pos.domain.model.cobranza.CobranzaPendingInvoiceDto
import com.amaxonia.pos.domain.model.pedidos.PedidoSummaryDto
import com.amaxonia.pos.domain.repository.InvoiceHistoryFilter
import com.amaxonia.pos.domain.repository.InvoiceHistorySummary
import java.util.concurrent.ConcurrentHashMap

/** Un espacio tipado del caché: clave → último valor cargado. */
class MemorySlot<K : Any, V : Any> {
    private val entries = ConcurrentHashMap<K, V>()

    operator fun get(key: K): V? = entries[key]

    operator fun set(
        key: K,
        value: V,
    ) {
        entries[key] = value
    }

    fun clear() = entries.clear()
}

/** Facturas pendientes de un cliente, tal como las devolvió el backend. */
data class CobranzaSnapshot(
    val invoices: List<CobranzaPendingInvoiceDto>,
    val totalPendiente: Double,
)

/** Página del historial con su resumen. */
data class HistorySnapshot(
    val transactions: List<Transaction>,
    val total: Long,
    val summary: InvoiceHistorySummary,
)

/**
 * Último resultado de las listas que vienen de la red (pedidos, cobranza,
 * historial), en memoria del proceso. Al volver a abrir una pantalla se muestra
 * al instante y se refresca por detrás, en vez de un loading de pantalla completa.
 *
 * Se vacía al seleccionar empresa para no mezclar datos de otra empresa.
 */
object ScreenMemoryCache {
    /** Clave: texto de búsqueda ("" = sin búsqueda). */
    val pedidos = MemorySlot<String, List<PedidoSummaryDto>>()

    /** Clave: id del cliente. */
    val cobranza = MemorySlot<String, CobranzaSnapshot>()

    val history = MemorySlot<InvoiceHistoryFilter, HistorySnapshot>()

    fun clear() {
        pedidos.clear()
        cobranza.clear()
        history.clear()
    }
}
