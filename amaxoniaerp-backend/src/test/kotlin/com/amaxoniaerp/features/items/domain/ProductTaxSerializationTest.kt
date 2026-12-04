package com.amaxoniaerp.features.items.domain

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Regresión DGI 2152: con la configuración JSON de la API (`encodeDefaults = false`), un producto
 * al 7 % salía sin `taxRate` y el POS derivaba 7.06 % de los precios redondeados (0.91 / 0.85).
 */
class ProductTaxSerializationTest {
    private val apiJson =
        Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            encodeDefaults = false
            explicitNulls = false
        }

    @Test
    fun `tax rate equal to the default is still sent to the POS`() {
        val json = apiJson.encodeToJsonElement(Product.serializer(), Product(id = "23", taxRate = 7.0)).jsonObject

        assertEquals("7.0", json["taxRate"]?.jsonPrimitive?.content)
        assertEquals("false", json["isExempt"]?.jsonPrimitive?.content)
    }
}
