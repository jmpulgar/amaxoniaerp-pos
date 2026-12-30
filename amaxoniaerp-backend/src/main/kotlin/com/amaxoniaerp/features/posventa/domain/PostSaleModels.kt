package com.amaxoniaerp.features.posventa.domain

/** Lo que Flow puede hacer después de una venta; [code] es `api_boleto.accion`. */
enum class PostSaleAction(
    val code: String,
) {
    /** Comandas del pedido del kiosco; el documento es `kiosco_pedido.id`. */
    KITCHEN("comanda"),

    /** Factura por correo, con copia a los de Parámetros generales; el documento es `factura.id_factura`. */
    MAIL("correo"),
}

/** Boleto de un solo uso; [secret] sólo viaja a Flow, en la base queda su resumen. */
data class PostSaleTicket(
    val companyDb: String,
    val documentId: String,
    val secret: String,
)

/** Caja donde se cobró el pedido: Flow la anota en la comanda. */
data class KitchenSale(
    val idSucursal: Int,
    val codVendedor: Int,
    val idAlmacen: Int,
    val idCajaSecuencia: String,
)

/** Líneas del pedido que se imprimen en [printerIp]; [station] vacío si no es de una estación. */
data class KitchenPrintGroup(
    val station: String,
    val printerIp: String,
    val lines: List<Int>,
)

/** Puerto hacia Flow. Lanza [PostSaleException] si no se pudo completar. */
interface PostSaleGateway {
    /** Crea las comandas de la pantalla (una sola vez) y dice qué imprime el kiosco. */
    suspend fun sendToKitchen(
        ticket: PostSaleTicket,
        sale: KitchenSale,
    ): List<KitchenPrintGroup>

    suspend fun mailInvoice(ticket: PostSaleTicket)
}

class PostSaleException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)
