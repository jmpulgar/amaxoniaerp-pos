package com.amaxoniaerp.features.posventa.application

import com.amaxoniaerp.features.posventa.domain.PostSaleAction
import com.amaxoniaerp.features.posventa.domain.PostSaleTicket
import org.jetbrains.exposed.sql.Database

/** Emite los boletos en la base de la empresa. */
interface PostSaleTickets {
    /** null si la empresa no tiene la migración o no está en Flow. */
    suspend fun issue(
        database: Database,
        companyDb: String,
        action: PostSaleAction,
        documentId: String,
    ): PostSaleTicket?
}
