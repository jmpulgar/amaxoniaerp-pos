package com.amaxoniaerp.features.clients.data

import com.amaxoniaerp.features.caja.data.SucursalTable
import com.amaxoniaerp.features.caja.data.VendedorTable
import com.amaxoniaerp.features.clients.domain.CreateClientRequest
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.SchemaUtils
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.transactions.transaction
import org.jetbrains.exposed.sql.update
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ClientsRepositoryTest {
    private lateinit var database: Database
    private val repository = ClientsRepository()

    @BeforeTest
    fun setUp() {
        database =
            Database.connect(
                "jdbc:h2:mem:clients_${System.nanoTime()};MODE=MySQL;DB_CLOSE_DELAY=-1",
                "org.h2.Driver",
            )
        transaction(database) {
            SchemaUtils.create(ClientsTable, VendedorTable, SucursalTable)
            exec("CREATE TABLE IF NOT EXISTS parametros_generales (cod_empresa INT, default_cod_cliente_factura VARCHAR(80))")
            insertClient(id = "client-credit", code = "000000001", permiteCredito = true, dias = 30)
            insertClient(id = "client-cash", code = "000000002", permiteCredito = false, dias = 0)
            insertClient(id = "client-generic", code = "999999999", permiteCredito = false, dias = 0)
        }
    }

    @AfterTest
    fun tearDown() {
        transaction(database) {
            exec("DROP TABLE IF EXISTS parametros_generales")
            listOf("factura", "caja_nueva", "caja_nueva_detalle", "caja_forma_pago").forEach {
                exec("DROP TABLE IF EXISTS $it")
            }
            SchemaUtils.drop(SucursalTable, VendedorTable, ClientsTable)
        }
    }

    @Test
    fun `client mapping preserves credit permission and days`() =
        runBlocking {
            val clients = repository.listClients(database, limit = 10, offset = 0, search = null, includeTotal = true)

            val byId = clients.first.associateBy { it.id }
            assertEquals(true, byId.getValue("client-credit").permiteCredito)
            assertEquals(30, byId.getValue("client-credit").diasCredito)
            assertEquals(false, byId.getValue("client-cash").permiteCredito)
            assertEquals(0, byId.getValue("client-cash").diasCredito)
        }

    @Test
    fun `createClient generates sequential code ignoring 999999999`() =
        runBlocking {
            val req =
                CreateClientRequest(
                    identification = "8-123-456",
                    name = "NUEVO CLIENTE",
                    lastName = "PANAMA",
                    phone = "6666-7777",
                )
            val created = repository.createClient(database, "PA", req)
            assertEquals("000000003", created.code)
            assertEquals("NUEVO CLIENTE", created.name)
            assertEquals("8-123-456", created.identification)
        }

    @Test
    fun `updateClient updates existing client by id or code`() =
        runBlocking {
            val req =
                CreateClientRequest(
                    identification = "8-888-888-MOD",
                    name = "EMPRESA MODIFICADA",
                    lastName = "ALFA",
                    permiteCredito = true,
                    diasCredito = 45,
                )
            val updatedById = repository.updateClient(database, "client-credit", req)
            assertNotNull(updatedById)
            assertEquals("EMPRESA MODIFICADA", updatedById.name)
            assertEquals(45, updatedById.diasCredito)

            val updatedByCode =
                repository.updateClient(
                    database,
                    "000000002",
                    req.copy(name = "CLIENTE CASH MODIFICADO"),
                )
            assertNotNull(updatedByCode)
            assertEquals("CLIENTE CASH MODIFICADO", updatedByCode.name)
        }

    @Test
    fun `listClients no restringe por id_clientes del vendedor y devuelve clientes`() =
        runBlocking {
            transaction(database) {
                VendedorTable.insert {
                    it[idVendedor] = 10
                    it[codVendedor] = 10
                    it[nombre] = "Vendedor Con Clientes"
                    it[codUsuarios] = "1"
                    it[idTiendas] = "1"
                    it[idCajas] = "1"
                    it[activo] = 1
                    it[idClientes] = "client-credit"
                    it[crearClientes] = 1
                }
            }

            val all =
                repository.listClients(
                    database,
                    limit = 10,
                    offset = 0,
                    search = null,
                    includeTotal = true,
                )
            assertEquals(3, all.first.size)
        }

    @Test
    fun `listClients mapea idSucursal correctamente y filtra por branchIds`() =
        runBlocking {
            transaction(database) {
                ClientsTable.update({ ClientsTable.idCliente eq "client-credit" }) {
                    it[idSucursal] = 10
                }
            }

            val filtered =
                repository.listClients(
                    database,
                    limit = 10,
                    offset = 0,
                    search = null,
                    includeTotal = true,
                    branchIds = listOf(10),
                )
            assertEquals(1, filtered.first.size)
            assertEquals("client-credit", filtered.first.first().id)
            assertEquals(10, filtered.first.first().idSucursal)
        }

    @Test
    fun `listClients calcula el saldo igual que la consulta legacy con COALESCE`() =
        runBlocking {
            transaction(database) {
                exec("CREATE TABLE factura (id_factura VARCHAR(36) PRIMARY KEY, id_cliente VARCHAR(36))")
                exec(
                    "CREATE TABLE caja_nueva (caja_id VARCHAR(36) PRIMARY KEY, id_factura VARCHAR(36), " +
                        "id_cliente VARCHAR(36), monto DECIMAL(10,2), status VARCHAR(20), comprobante VARCHAR(20))",
                )
                exec(
                    "CREATE TABLE caja_nueva_detalle (caja_detalle_id INT PRIMARY KEY, caja_id VARCHAR(36), " +
                        "id_forma_pago INT, monto DECIMAL(10,2))",
                )
                exec("CREATE TABLE caja_forma_pago (id_forma_pago INT PRIMARY KEY, siglas VARCHAR(20))")
                exec("INSERT INTO caja_forma_pago VALUES (1, 'EF'), (2, 'CREDITO'), (3, NULL)")
                exec(
                    "INSERT INTO factura VALUES ('f1', 'client-credit'), ('f2', NULL), ('f3', 'client-cash'), " +
                        "('f4', 'client-credit'), ('f5', 'otro')",
                )
                exec(
                    "INSERT INTO caja_nueva VALUES " +
                        // Factura del cliente con abono en efectivo, abono a crédito (no resta) y forma sin siglas.
                        "('c1', 'f1', 'otro', 100.00, 'Pendiente', 'FACT'), " +
                        // Factura sin cliente: cae a caja_nueva.id_cliente.
                        "('c2', 'f2', 'client-credit', 40.00, 'Pendiente', 'FACT'), " +
                        // Sin factura: cliente de caja_nueva.
                        "('c3', NULL, 'client-cash', 25.50, 'Pendiente', 'FACT'), " +
                        // Factura de otro cliente aunque caja_nueva diga client-cash: no cuenta para client-cash.
                        "('c4', 'f5', 'client-cash', 70.00, 'Pendiente', 'FACT'), " +
                        // Pagada / otro comprobante / monto nulo: no suman.
                        "('c5', 'f4', 'client-credit', 10.00, 'Pagada', 'FACT'), " +
                        "('c6', 'f4', 'client-credit', 10.00, 'Pendiente', 'ICC'), " +
                        "('c7', 'f3', 'client-cash', NULL, 'Pendiente', 'FACT'), " +
                        // Factura sin fila en factura: cliente de caja_nueva.
                        "('c8', 'f-inexistente', 'client-generic', 12.00, 'Pendiente', 'FACT')",
                )
                exec(
                    "INSERT INTO caja_nueva_detalle VALUES (1, 'c1', 1, 30.00), (2, 'c1', 2, 50.00), " +
                        "(3, 'c1', 3, 5.00), (4, 'c2', 1, 40.00), (5, 'c3', 99, 0.50)",
                )
            }

            val ids = listOf("client-credit", "client-cash", "client-generic")
            val legacy =
                transaction(database) {
                    val inClause = ids.joinToString(",") { "'$it'" }
                    exec(
                        """
                        SELECT COALESCE(f.id_cliente, c.id_cliente) AS client_id,
                               SUM(c.monto - COALESCE(payments.total_paid, 0)) AS saldo
                        FROM caja_nueva c
                        LEFT JOIN (
                            SELECT cd.caja_id, SUM(cd.monto) AS total_paid
                            FROM caja_nueva_detalle cd
                            LEFT JOIN caja_forma_pago fp ON cd.id_forma_pago = fp.id_forma_pago
                            WHERE fp.siglas NOT IN ('CREDITO','CRED','CXC') OR fp.siglas IS NULL
                            GROUP BY cd.caja_id
                        ) payments ON payments.caja_id = c.caja_id
                        LEFT JOIN factura f ON f.id_factura = c.id_factura
                        WHERE c.status = 'Pendiente' AND c.comprobante LIKE 'FACT'
                          AND COALESCE(f.id_cliente, c.id_cliente) IN ($inClause)
                        GROUP BY COALESCE(f.id_cliente, c.id_cliente)
                        """.trimIndent(),
                    ) { rs ->
                        buildMap { while (rs.next()) put(rs.getString("client_id"), rs.getDouble("saldo")) }
                    }.orEmpty()
                }

            val listed =
                repository
                    .listClients(database, limit = 10, offset = 0, search = null, includeTotal = false)
                    .first
                    .associate { it.id to it.saldo }

            // c1: 100 - (30 + 5) = 65 ; c2: 40 - 40 = 0  →  client-credit 65
            // c3: 25.50 - 0.50 = 25 (forma sin fila cuenta como abono) ; c7 nulo  →  client-cash 25
            // c8: 12 sin factura real  →  client-generic 12
            assertEquals(mapOf("client-credit" to 65.0, "client-cash" to 25.0, "client-generic" to 12.0), legacy)
            ids.forEach { id -> assertEquals(legacy[id] ?: 0.0, listed.getValue(id)) }
        }

    @Test
    fun `canSellerCreateClients respeta permiso crear_clientes`() =
        runBlocking {
            transaction(database) {
                VendedorTable.insert {
                    it[idVendedor] = 40
                    it[codVendedor] = 40
                    it[nombre] = "Vendedor Bloqueado"
                    it[codUsuarios] = "1"
                    it[idTiendas] = "1"
                    it[idCajas] = "1"
                    it[activo] = 1
                    it[idClientes] = ""
                    it[crearClientes] = 0
                }
            }

            val canCreate = repository.canSellerCreateClients(database, 40)
            assertEquals(false, canCreate)
        }

    @Test
    fun `getDefaultClient retorna cliente de sucursal cuando la sucursal tiene id_cliente_default`() =
        runBlocking {
            transaction(database) {
                SucursalTable.insert {
                    it[idSucursal] = 1
                    it[sucursal] = "Sucursal con cliente default"
                    it[idClienteDefault] = "client-credit"
                }
                exec("INSERT INTO parametros_generales (cod_empresa, default_cod_cliente_factura) VALUES (1, '000000002')")
            }

            val defaultClient = repository.getDefaultClient(database, "PA", sucursalId = 1)
            assertNotNull(defaultClient)
            assertEquals("client-credit", defaultClient.id)
        }

    @Test
    fun `getDefaultClient cae a parametros_generales cuando sucursal no tiene id_cliente_default`() =
        runBlocking {
            transaction(database) {
                SucursalTable.insert {
                    it[idSucursal] = 2
                    it[sucursal] = "Sucursal sin cliente default"
                    it[idClienteDefault] = null
                }
                exec("INSERT INTO parametros_generales (cod_empresa, default_cod_cliente_factura) VALUES (1, '000000002')")
            }

            val defaultClient = repository.getDefaultClient(database, "PA", sucursalId = 2)
            assertNotNull(defaultClient)
            assertEquals("client-cash", defaultClient.id)
        }

    @Test
    fun `getDefaultClient cae a parametros_generales cuando sucursalId es null`() =
        runBlocking {
            transaction(database) {
                exec("INSERT INTO parametros_generales (cod_empresa, default_cod_cliente_factura) VALUES (1, '000000001')")
            }

            val defaultClient = repository.getDefaultClient(database, "PA", sucursalId = null)
            assertNotNull(defaultClient)
            assertEquals("client-credit", defaultClient.id)
        }

    @Test
    fun `getDefaultClient retorna null cuando ni sucursal ni parametros_generales tienen default`() =
        runBlocking {
            transaction(database) {
                SucursalTable.insert {
                    it[idSucursal] = 3
                    it[sucursal] = "Sucursal vacia"
                    it[idClienteDefault] = null
                }
            }

            val defaultClient = repository.getDefaultClient(database, "PA", sucursalId = 3)
            assertNull(defaultClient)

            val defaultClientSinSucursal = repository.getDefaultClient(database, "PA", sucursalId = null)
            assertNull(defaultClientSinSucursal)
        }

    @Test
    fun `getDefaultClient cae a parametros_generales si cliente de sucursal no existe en clientes`() =
        runBlocking {
            transaction(database) {
                SucursalTable.insert {
                    it[idSucursal] = 4
                    it[sucursal] = "Sucursal con cliente inexistente"
                    it[idClienteDefault] = "cliente-inexistente"
                }
                exec("INSERT INTO parametros_generales (cod_empresa, default_cod_cliente_factura) VALUES (1, '000000002')")
            }

            val defaultClient = repository.getDefaultClient(database, "PA", sucursalId = 4)
            assertNotNull(defaultClient)
            assertEquals("client-cash", defaultClient.id)
        }

    @Test
    fun `createClient no copia contacto ni ubicacion del cliente por defecto`() =
        runBlocking {
            transaction(database) {
                exec("INSERT INTO parametros_generales (cod_empresa, default_cod_cliente_factura) VALUES (1, '999999999')")
                ClientsTable.update({ ClientsTable.codCliente eq "999999999" }) {
                    it[direccionNivel1] = "8"
                    it[direccionNivel2] = "8-8"
                    it[direccionNivel3] = "8-8-9"
                    it[codTipoPrecio] = 3
                }
            }

            val created = repository.createClient(database, "PA", CreateClientRequest(name = "juan perez"))

            assertEquals("JUAN PEREZ", created.name)
            // Consumidor final sin cédula: no se inventa la identificación genérica.
            assertEquals("", created.identification)
            assertEquals("", created.email)
            assertEquals("", created.phone)
            assertEquals("", created.address)
            assertEquals("", created.addressLevel1)
            assertEquals(3, created.codTipoPrecio)
            assertEquals(170, created.countryId)
        }

    @Test
    fun `createClient guarda pais extranjero y normaliza telefono`() =
        runBlocking {
            val created =
                repository.createClient(
                    database,
                    "PA",
                    CreateClientRequest(
                        identification = "X1234567",
                        name = "JOHN DOE",
                        clientTypeId = 4,
                        foreignAuthTypeId = "02",
                        foreignCountryId = 233,
                        phone = "66667777",
                        email = " john@doe.com ",
                    ),
                )

            assertEquals(233, created.foreignCountryId)
            assertEquals("02", created.foreignAuthTypeId)
            assertEquals("6666-7777", created.phone)
            assertEquals("john@doe.com", created.email)
        }

    @Test
    fun `findByIdentification ignora genericos y en Venezuela compara sin separadores`() =
        runBlocking {
            transaction(database) {
                ClientsTable.update({ ClientsTable.idCliente eq "client-cash" }) { it[rif] = "J-12345678-9" }
                ClientsTable.update({ ClientsTable.idCliente eq "client-credit" }) { it[rif] = "00000" }
            }

            assertEquals("client-cash", repository.findByIdentification(database, "VE", "j123456789")?.id)
            assertEquals("client-cash", repository.findByIdentification(database, "VE", "J-123456789")?.id)
            assertNull(repository.findByIdentification(database, "PA", "00000"))
            assertNull(repository.findByIdentification(database, "PA", "J123456789"))
            assertEquals("client-generic", repository.findByIdentification(database, "PA", "ID-client-generic")?.id)
        }

    @Test
    fun `en Venezuela una cedula guardada sin letra es la misma persona`() =
        runBlocking {
            transaction(database) {
                ClientsTable.update({ ClientsTable.idCliente eq "client-cash" }) { it[rif] = "21354479" }
            }

            assertEquals("client-cash", repository.findByIdentification(database, "VE", "V21354479")?.id)
            assertEquals("client-cash", repository.findByIdentification(database, "VE", "V-21354479")?.id)
            assertNull(repository.findByIdentification(database, "VE", "E21354479"), "un extranjero con ese número es otra persona")
        }

    @Test
    fun `createClient en Venezuela deduce el tipo de contribuyente del RIF`() =
        runBlocking {
            val created =
                repository.createClient(
                    database,
                    "VE",
                    CreateClientRequest(identification = "j-12345678-9", name = "COMERCIAL XYZ", address = "CARACAS"),
                )
            assertEquals("J-12345678-9", created.identification)
            assertEquals(2, created.taxpayerTypeId)
        }

    private fun insertClient(
        id: String,
        code: String = id,
        permiteCredito: Boolean,
        dias: Int,
    ) {
        ClientsTable.insert {
            it[idCliente] = id
            it[codCliente] = code
            it[rif] = "ID-$id"
            it[dv] = ""
            it[nombre] = "CLIENTE"
            it[apellido] = "PRUEBA"
            it[direccion] = "DIRECCION"
            it[telefonos] = "0000"
            it[email] = "$id@example.invalid"
            it[estado] = "A"
            it[pais] = 170
            it[codTipoCliente] = 1
            it[tipoContribuyente] = 1
            it[ClientsTable.permiteCredito] = permiteCredito
            it[limite] = 0.0
            it[ClientsTable.dias] = dias
        }
    }
}
