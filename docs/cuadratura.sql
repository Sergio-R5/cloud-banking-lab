-- Cuadratura de un conjunto aislado de cuentas: sustituir IDs y suma inicial.
-- Comparar solo tras finalizar todas sus sagas y sin operaciones externas.
WITH parametros AS (SELECT ARRAY[1, 2]::bigint[] AS ids, 1000.00::numeric AS inicial),
actual AS (
    SELECT count(*) AS cuentas_encontradas, COALESCE(sum(c.saldo), 0) AS total,
           count(*) FILTER (WHERE c.saldo < 0) AS saldos_negativos
    FROM cuentas.cuentas c CROSS JOIN parametros p WHERE c.id = ANY(p.ids)
)
SELECT actual.*, p.inicial, actual.total - p.inicial AS diferencia,
       actual.cuentas_encontradas = cardinality(p.ids)
       AND actual.total = p.inicial AND actual.saldos_negativos = 0 AS cuadra
FROM actual CROSS JOIN parametros p;
