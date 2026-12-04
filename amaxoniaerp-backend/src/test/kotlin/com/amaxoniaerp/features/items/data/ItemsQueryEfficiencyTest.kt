package com.amaxoniaerp.features.items.data

import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.transactions.transaction
import java.math.BigDecimal
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Resultados de las lecturas de productos que se optimizaron: marca resuelta por línea
 * (memo por transacción) y stock de opciones de combo (sólo artículos del combo).
 */
class ItemsQueryEfficiencyTest {
    private val repository = ItemsRepository()
    private lateinit var database: Database

    @BeforeTest
    fun setUp() {
        database =
            Database.connect(
                "jdbc:h2:mem:items_query_efficiency_${System.nanoTime()};MODE=MySQL;DB_CLOSE_DELAY=-1",
                "org.h2.Driver",
            )
        transaction(database) {
            SchemaUtils.create(ItemsTablePA, ItemExistenciaAlmacenTable)
            exec("CREATE TABLE linea (cod_linea INT PRIMARY KEY, marca INT)")
            exec("INSERT INTO linea VALUES (5, 42)")
            insertItem(id = 1, code = "A", lineaId = 5)
            insertItem(id = 2, code = "B", lineaId = 5)
            insertItem(id = 3, code = "C", lineaId = 6)
            insertItem(id = 4, code = "D", lineaId = 5, marcaId = 9)
        }
    }

    @AfterTest
    fun tearDown() {
        transaction(database) {
            listOf("linea", "item_combos", "grupos", "grupo_items").forEach { exec("DROP TABLE IF EXISTS $it") }
            SchemaUtils.drop(ItemExistenciaAlmacenTable, ItemsTablePA)
        }
    }

    private fun insertItem(
        id: Int,
        code: String,
        lineaId: Int,
        marcaId: Int = 0,
    ) {
        ItemsTablePA.insert {
            it[idItem] = id
            it[codItem] = code
            it[descripcion1] = "ITEM $code"
            it[this.lineaId] = lineaId
            it[this.marcaId] = marcaId
            it[estatus] = "A"
        }
    }

    private fun brands(): Map<String, String> =
        runBlocking {
            repository
                .listItems(database, "PA", ItemsListQuery(limit = 10, offset = 0, search = null, includeTotal = false))
                .first
                .associate { it.id to it.brand }
        }

    @Test
    fun `marca por linea se resuelve igual para cada producto y no se arrastra entre transacciones`() {
        assertEquals(mapOf("1" to "42", "2" to "42", "3" to "0", "4" to "9"), brands())

        transaction(database) { exec("UPDATE linea SET marca = 43 WHERE cod_linea = 5") }

        assertEquals(mapOf("1" to "43", "2" to "43", "3" to "0", "4" to "9"), brands())
    }

    @Test
    fun `opciones de combo marcan agotado con el stock del almacen de cada opcion`() {
        transaction(database) {
            exec("CREATE TABLE item_combos (id_item_combo INT PRIMARY KEY, id_item INT, id_combo INT)")
            exec("CREATE TABLE grupos (id_grupo INT PRIMARY KEY, id_combo INT, nombre_grupo VARCHAR(50))")
            exec(
                "CREATE TABLE grupo_items (id_grupo_item INT PRIMARY KEY, id_grupo INT, id_item INT, " +
                    "precio DECIMAL(10,2))",
            )
            exec("INSERT INTO item_combos VALUES (1, 1, 100)")
            exec("INSERT INTO grupos VALUES (10, 100, 'BEBIDA'), (20, 200, 'OTRO COMBO')")
            exec("INSERT INTO grupo_items VALUES (1, 10, 2, 0), (2, 10, 3, 0), (3, 20, 4, 0)")
            listOf(2 to "3.0", 3 to "0", 4 to "8.0").forEach { (item, qty) ->
                ItemExistenciaAlmacenTable.insert {
                    it[idItem] = item
                    it[codAlmacen] = 1
                    it[cantidad] = BigDecimal(qty)
                }
            }
            // Otro almacén: no cuenta para el almacén 1.
            ItemExistenciaAlmacenTable.insert {
                it[idItem] = 3
                it[codAlmacen] = 2
                it[cantidad] = BigDecimal("50")
            }
        }

        val options = runBlocking { repository.getItemOptions(database, itemId = 1, almacenId = 1) }

        assertEquals("100", options.idCombo)
        val agotadoByItem =
            options.grupos
                .single()
                .opciones
                .associate { it.idItem to it.agotado }
        assertEquals(mapOf<String?, Int>("2" to 0, "3" to 1), agotadoByItem)
    }
}
