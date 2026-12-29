package com.amaxonia.pos.domain.model.money

import com.amaxonia.pos.domain.model.caja.Caja
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class PriceScaleTest {
    @Test
    fun `normaliza a 2 y 5 y ausente es 2`() {
        assertEquals(listOf(2, 2, 3, 5), listOf(null, 0, 3, 9).map(PriceScale::normalize))
    }

    @Test
    fun `deduce los decimales de un precio guardado con minimo 2`() {
        assertEquals(listOf(2, 2, 3, 5), listOf(10.0, 0.5, 0.014, 0.01425).map(PriceScale::of))
    }

    @Test
    fun `con 2 decimales el formato es el de siempre`() {
        assertEquals(String.format(java.util.Locale.US, "%.2f", 1234.565), PriceScale.format(1234.565, 2))
        assertEquals("0.014", PriceScale.format(0.014, 3))
    }

    @Test
    fun `la caja guardada para offline conserva los decimales y una anterior vale 2`() {
        val previous = """{"idCaja":"1","codCaja":null,"descripcion":null,"estatus":1,"idSucursal":null,"serieCaja":"A"}"""
        val json = Json { ignoreUnknownKeys = true }
        val caja = json.decodeFromString(Caja.serializer(), previous)
        assertEquals(2, caja.priceDecimals)
        val stored = json.encodeToString(Caja.serializer(), caja.copy(decimalesPrecio = 3))
        assertEquals(3, json.decodeFromString(Caja.serializer(), stored).priceDecimals)
    }
}
