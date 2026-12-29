package com.amaxoniaerp.features.companies.data

import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.Table
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.transactions.transaction
import java.math.BigDecimal
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class PriceDecimalsTest {
    private object PriceTable : Table("item_precio_prueba") {
        val precio = unitPrice("precio")
    }

    private lateinit var database: Database

    @BeforeTest
    fun setUp() {
        database =
            Database.connect(
                "jdbc:h2:mem:price_decimals_${System.nanoTime()};MODE=MySQL;DB_CLOSE_DELAY=-1",
                driver = "org.h2.Driver",
            )
    }

    @Test
    fun `una base sin la tabla o sin la columna usa 2`() {
        assertEquals(2, transaction(database) { PriceDecimals.current() })
        transaction(database) {
            exec("CREATE TABLE parametros_generales (cod_empresa INT PRIMARY KEY)")
            exec("INSERT INTO parametros_generales VALUES (1)")
        }
        assertEquals(2, transaction(database) { PriceDecimals.current() })
    }

    @Test
    fun `lee el valor de la empresa y lo acota a 2 y 5`() {
        transaction(database) {
            exec("CREATE TABLE parametros_generales (cod_empresa INT PRIMARY KEY, decimales_precio VARCHAR(5) NULL)")
            exec("INSERT INTO parametros_generales VALUES (1, '3')")
        }
        val expected = mapOf("'3'" to 3, "'5'" to 5, "'9'" to 5, "'0'" to 2, "NULL" to 2, "'x'" to 2)
        expected.forEach { (stored, decimals) ->
            transaction(database) { exec("UPDATE parametros_generales SET decimales_precio = $stored") }
            assertEquals(decimals, transaction(database) { PriceDecimals.current() }, "guardado: $stored")
        }
    }

    @Test
    fun `la columna de precio no se recorta al leer y respeta la escala de la base`() {
        transaction(database) {
            exec("CREATE TABLE item_precio_prueba (precio DECIMAL(11,3) NOT NULL)")
            exec("INSERT INTO item_precio_prueba VALUES (0.014)")
            val price = PriceTable.selectAll().single()[PriceTable.precio]
            assertEquals(0, BigDecimal("0.014").compareTo(price))
            assertEquals(0.014, price.toDouble())
        }
    }
}
