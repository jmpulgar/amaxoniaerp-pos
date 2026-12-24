package com.amaxoniaerp.features.kiosk.route

import com.amaxoniaerp.features.kiosk.application.KioskFiscalService
import com.amaxoniaerp.features.kiosk.application.KioskService
import com.amaxoniaerp.features.kiosk.domain.fiscal.KioskFiscalConfirmRequest
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post

/**
 * Factura fiscal de los pedidos del kiosco. Debe registrarse dentro de `authenticate`.
 *
 * - POST /orders/{id}/fiscal/job      qué hay que mandarle a la máquina fiscal.
 * - POST /orders/{id}/fiscal/confirm  entrega lo que contestó y guarda el número en la factura.
 * - GET  /fiscal/pending              ventas de la caja que siguen sin número fiscal.
 */
internal fun Route.kioskFiscalRoutes(
    kioskService: KioskService,
    fiscalService: KioskFiscalService,
) {
    post("/orders/{id}/fiscal/job") {
        val kioskContext = call.resolveKioskRequestContext(kioskService) ?: return@post
        val orderId = call.requiredPathParameter("id", "id de pedido requerido") ?: return@post
        fiscalService
            .job(kioskContext, orderId)
            .onSuccess { call.respond(HttpStatusCode.OK, it) }
            .onFailure { call.respondOrderError(it) }
    }

    post("/orders/{id}/fiscal/confirm") {
        val kioskContext = call.resolveKioskRequestContext(kioskService) ?: return@post
        val orderId = call.requiredPathParameter("id", "id de pedido requerido") ?: return@post
        val request = call.receiveOrBadRequest<KioskFiscalConfirmRequest>() ?: return@post
        fiscalService
            .confirm(kioskContext, orderId, request)
            .onSuccess { call.respond(HttpStatusCode.OK, it) }
            .onFailure { call.respondOrderError(it) }
    }

    get("/fiscal/pending") {
        val kioskContext = call.resolveKioskRequestContext(kioskService) ?: return@get
        fiscalService
            .pending(kioskContext)
            .onSuccess { call.respond(HttpStatusCode.OK, it) }
            .onFailure { call.respondOrderError(it) }
    }
}
