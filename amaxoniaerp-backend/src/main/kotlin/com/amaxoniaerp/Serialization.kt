package com.amaxoniaerp

import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import kotlinx.serialization.json.Json

fun Application.configureSerialization() {
    install(ContentNegotiation) {
        json(
            Json {
                ignoreUnknownKeys = true
                // Un `null` en un campo no nulo con valor por defecto (p. ej. `dv` vacío
                // desde el POS) toma el valor por defecto en lugar de romper con 500.
                coerceInputValues = true
                encodeDefaults = false
                explicitNulls = false
            },
        )
    }
}
