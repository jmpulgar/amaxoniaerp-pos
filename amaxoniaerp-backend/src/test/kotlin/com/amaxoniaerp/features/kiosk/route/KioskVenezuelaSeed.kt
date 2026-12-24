package com.amaxoniaerp.features.kiosk.route

import com.amaxoniaerp.features.caja.data.CajaTableVE
import com.amaxoniaerp.features.caja.data.SucursalAlmacenTable
import com.amaxoniaerp.features.caja.data.SucursalTable
import com.amaxoniaerp.features.caja.data.VendedorTable
import com.amaxoniaerp.features.clients.data.ClientsTable
import com.amaxoniaerp.features.items.data.DepartamentoTable
import com.amaxoniaerp.features.items.data.ItemsTableVE
import com.amaxoniaerp.features.pos.data.CajaFormaPagoTable
import com.amaxoniaerp.features.sales.data.SalesFacturaTableVE
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.transactions.transaction
import java.math.BigDecimal

/** Empresa de Venezuela con multimoneda en H2: precios en euros, cobro en bolívares, caja del kiosco y dos productos. */
internal object KioskVenezuelaSeed {
    fun insertRate(
        database: Database,
        rate: String,
    ) {
        transaction(database) { exec("INSERT INTO tasas_cambio (divisa, monedabase, tasa_inversa) VALUES (16, 14, $rate)") }
    }

    fun create(database: Database) {
        transaction(database) {
            exec(
                """
                CREATE TABLE parametros_generales (
                    cod_empresa INT PRIMARY KEY,
                    default_cod_cliente_factura VARCHAR(80) NOT NULL DEFAULT 'CF',
                    default_id_formapago_factura INT NOT NULL DEFAULT 15,
                    porcentaje_impuesto_principal DECIMAL(10,2) NOT NULL DEFAULT 16.00,
                    validar_stock VARCHAR(2) NOT NULL DEFAULT 'NO',
                    dias_vencimiento INT NOT NULL DEFAULT 30,
                    cod_almacen INT NOT NULL DEFAULT 1,
                    rif VARCHAR(50) NULL,
                    pais_id INT NULL DEFAULT 232,
                    moneda VARCHAR(50) NOT NULL DEFAULT 'Bs.',
                    moneda_base INT NOT NULL DEFAULT 14,
                    multi_moneda VARCHAR(2) NOT NULL DEFAULT 'No', -- no decide: en Venezuela siempre se cobra con tasa
                    moneda_secundaria INT NOT NULL DEFAULT 16,
                    moneda_secundaria_abr VARCHAR(50) NOT NULL DEFAULT '€',
                    igtf DECIMAL(10,6) NULL,
                    impresion_directa VARCHAR(2) NOT NULL DEFAULT 'No'
                )
                """.trimIndent(),
            )
            exec("INSERT INTO parametros_generales (cod_empresa) VALUES (1)")
            exec(
                """
                CREATE TABLE tasas_cambio (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    divisa INT NOT NULL,
                    monedabase INT NOT NULL,
                    tasa_inversa DECIMAL(20,8) NOT NULL,
                    facturado VARCHAR(1) NOT NULL DEFAULT 'N'
                )
                """.trimIndent(),
            )
            SchemaUtils.create(
                SucursalTable,
                SucursalAlmacenTable,
                VendedorTable,
                CajaTableVE,
                ClientsTable,
                CajaFormaPagoTable,
                DepartamentoTable,
                ItemsTableVE,
                SalesFacturaTableVE,
            )
            exec("ALTER TABLE caja ADD COLUMN punto_pago TEXT NULL")
            listOf("yappy_device_id", "yappy_group_id", "id_almacenes").forEach { column ->
                exec("ALTER TABLE caja ADD COLUMN $column VARCHAR(100) NULL")
            }
            exec("ALTER TABLE item ADD COLUMN visible_pos CHAR(1) NOT NULL DEFAULT 'T'")
        }
        insertRate(database, "1015.76414489")
        KioskTestSupport.createKioskOrderTables(database)
        transaction(database) {
            exec("ALTER TABLE kiosco_pedido ADD COLUMN tasa DECIMAL(20,8) NULL")
            exec("ALTER TABLE kiosco_pedido ADD COLUMN id_tasa BIGINT NULL")
            exec("ALTER TABLE kiosco_pedido ADD COLUMN total_cobro DECIMAL(18,2) NULL")
            exec("ALTER TABLE kiosco_pedido ADD COLUMN moneda_cobro VARCHAR(10) NULL")
            SucursalTable.insert {
                it[idSucursal] = 1
                it[serie] = "01"
                it[sucursal] = "Caracas"
            }
            CajaTableVE.insert {
                it[idCaja] = KioskTestSupport.CAJA_ID
                it[codCaja] = "C01"
                it[serieCaja] = "01"
                it[descripcion] = "Kiosco Caracas"
                it[idSucursal] = 1
                it[codEstatus] = 1
                it[codAlmacen] = 1
            }
            CajaFormaPagoTable.insert {
                it[idFormaPago] = 45
                it[siglas] = "TDC"
                it[codigo] = 3
                it[descripcion] = "CREDITO"
                it[pos] = 1
                it[activo] = 1
            }
            DepartamentoTable.insert {
                it[id] = 33
                it[codigo] = "33"
                it[descripcion] = "COMIDA"
                it[visible] = true
                it[visiblePos] = 1
            }
            listOf(1 to "CLASSIC", 2 to "OCULTO").forEach { (itemId, name) ->
                ItemsTableVE.insert {
                    it[idItem] = itemId
                    it[codItem] = "P$itemId"
                    it[descripcion1] = name
                    it[codDepartamento] = 33
                    it[departamentoId] = 33
                    it[precio1] = BigDecimal("10.00")
                    it[iva] = BigDecimal("16.00")
                    it[montoExento] = false
                    it[estatus] = "A"
                    it[visiblePos] = ""
                }
            }
            exec("UPDATE item SET visible_pos = 'F' WHERE id_item = 2")
        }
    }
}
