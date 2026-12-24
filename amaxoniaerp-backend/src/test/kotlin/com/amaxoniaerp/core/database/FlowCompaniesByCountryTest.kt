package com.amaxoniaerp.core.database

import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.transactions.transaction
import kotlin.test.Test
import kotlin.test.assertEquals

class FlowCompaniesByCountryTest {
    private var time = 0L
    private var reads = 0
    private var failure: Exception? = null
    private var stored = setOf("empresa_ve")

    private val companies =
        FlowCompaniesByCountry(FlowCompaniesByCountry.PAIS_ID_VENEZUELA, ttlMs = 1_000, now = { time }) {
            reads++
            failure?.let { error -> throw error }
            stored
        }

    @Test
    fun `recuerda las empresas y ve una nueva al vencer el tiempo`() {
        assertEquals(setOf("empresa_ve"), companies.get())
        stored = setOf("empresa_ve", "nueva_ve")
        assertEquals(setOf("empresa_ve"), companies.get())
        assertEquals(1, reads)

        time = 1_000
        assertEquals(setOf("empresa_ve", "nueva_ve"), companies.get())
    }

    @Test
    fun `si Flow no responde usa lo ultimo leido`() {
        companies.get()
        failure = IllegalStateException("sin conexión")
        time = 1_000
        assertEquals(setOf("empresa_ve"), companies.get())
    }

    @Test
    fun `encuentra en el directorio las empresas del pais y omite las bases viejas o inexistentes`() {
        val flow = Database.connect("jdbc:h2:mem:flow_dir;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1", "org.h2.Driver")
        transaction(flow) {
            exec("CREATE TABLE nomempresa (codigo INT, bd VARCHAR(100))")
            listOf("crunch_db" to 232, "demo_ve" to 232, "panama_db" to 169).forEach { (db, pais) ->
                exec("CREATE SCHEMA $db")
                exec("CREATE TABLE $db.parametros_generales (pais_id INT)")
                exec("INSERT INTO $db.parametros_generales VALUES ($pais)")
            }
            exec("CREATE SCHEMA sin_pais")
            exec("CREATE TABLE sin_pais.parametros_generales (moneda INT)")
            exec("INSERT INTO nomempresa VALUES (1,'crunch_db'),(2,'demo_ve'),(3,'panama_db'),(4,'sin_pais'),(5,'borrada'),(6,NULL)")
        }

        assertEquals(setOf("crunch_db", "demo_ve"), FlowCompaniesByCountry.query(flow, FlowCompaniesByCountry.PAIS_ID_VENEZUELA))
    }

    @Test
    fun `si nunca respondio no reclama ninguna empresa y reintenta despues`() {
        failure = IllegalStateException("sin conexión")
        assertEquals(emptySet(), companies.get())
        failure = null
        time = 30_000
        assertEquals(setOf("empresa_ve"), companies.get())
    }
}
