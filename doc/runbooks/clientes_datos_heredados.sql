-- Diagnóstico (SOLO LECTURA): clientes creados desde el POS que heredaron el
-- correo, teléfono o ubicación del cliente por defecto de la empresa.
--
-- Hasta la versión 1.2.10 del POS, la creación rápida desde el selector enviaba
-- la identificación "00000" y el backend copiaba al cliente nuevo la
-- identificación, el correo, el teléfono y la ubicación del cliente por defecto
-- (parametros_generales.default_cod_cliente_factura). Desde la 1.3.0 eso ya no
-- ocurre.
--
-- Ejecutar en la base de cada empresa (nomempresa.bd). No modifica nada.
-- Si se decide limpiar esos datos, la migración va en el repo del administrativo
-- con el formato execute_queries_pa.py.

SELECT c.cod_cliente,
       c.nombre,
       c.rif,
       c.email,
       c.telefonos,
       c.direccion_nivel3,
       c.fecha,
       CASE WHEN c.email <> '' AND c.email = d.email THEN 'SI' ELSE 'NO' END         AS correo_heredado,
       CASE WHEN c.telefonos <> '' AND c.telefonos = d.telefonos THEN 'SI' ELSE 'NO' END AS telefono_heredado
FROM clientes c
JOIN parametros_generales p ON 1 = 1
JOIN clientes d
  ON d.cod_cliente = p.default_cod_cliente_factura
  OR d.cod_cliente = TRIM(LEADING '0' FROM p.default_cod_cliente_factura)
WHERE c.cod_cliente <> d.cod_cliente
  AND c.rif = d.rif  -- la creación rápida también copiaba la identificación del cliente por defecto
  AND (
        (c.email <> '' AND c.email = d.email)
     OR (c.telefonos <> '' AND c.telefonos = d.telefonos)
  )
ORDER BY c.cod_cliente;
