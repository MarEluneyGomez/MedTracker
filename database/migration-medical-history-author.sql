-- Autor de cada entrada del historial medico, sobre medical_history.
-- Cambio aditivo: la columna admite NULL, asi que las entradas existentes quedan
-- sin autor y no se rellenan. No es idempotente: si la columna ya existe, aborta.
-- Ejecutar ANTES de desplegar la aplicacion que la usa.
-- Agregar la FK puede bloquear las escrituras en "user" mientras dura.
-- lock_timeout rige por cada espera, asi que el total puede rondar los 10 s:
-- conviene correrla con poco trafico.
BEGIN;

-- Si la tabla esta ocupada, la migracion falla limpio a los 5 segundos en vez de
-- quedar esperando el bloqueo y trabando a los demas pedidos que llegan despues.
SET LOCAL lock_timeout = '5s';

-- Agrega la columna con su FK y las verifica en un solo bloque: cualquier
-- diferencia con lo esperado deshace todo.
DO $$
DECLARE
    entradas_antes bigint;
    columna text;
BEGIN
    -- el bloqueo evita que se cargue una entrada entre los dos conteos
    LOCK TABLE medical_history IN ACCESS EXCLUSIVE MODE;
    SELECT count(*) INTO entradas_antes FROM medical_history;

    ALTER TABLE medical_history ADD COLUMN author_id UUID REFERENCES "user"(id);

    -- tipo, nulabilidad y default de la columna nueva
    SELECT format_type(a.atttypid, a.atttypmod)
               || CASE WHEN a.attnotnull THEN ' not null' ELSE '' END
               || COALESCE(' default ' || pg_get_expr(d.adbin, d.adrelid), '')
      INTO columna
      FROM pg_attribute a
      LEFT JOIN pg_attrdef d ON d.adrelid = a.attrelid AND d.adnum = a.attnum
     WHERE a.attrelid = to_regclass('medical_history') AND a.attnum > 0 AND NOT a.attisdropped
       AND a.attname = 'author_id';
    IF columna IS DISTINCT FROM 'uuid' THEN
        RAISE EXCEPTION 'La columna del autor no es la esperada: %', columna;
    END IF;

    -- FK validada de author_id a "user"(id), sin accion al borrar
    IF NOT EXISTS (
            SELECT 1
              FROM pg_constraint c
              JOIN pg_attribute a ON a.attrelid = c.conrelid AND c.conkey = ARRAY[a.attnum]
              JOIN pg_attribute r ON r.attrelid = c.confrelid AND c.confkey = ARRAY[r.attnum]
             WHERE c.conrelid = to_regclass('medical_history') AND c.contype = 'f'
               AND c.convalidated AND c.confdeltype = 'a'
               AND c.confrelid = to_regclass('"user"')
               AND a.attname = 'author_id' AND r.attname = 'id') THEN
        RAISE EXCEPTION 'La FK del autor no existe o no es la esperada';
    END IF;

    IF EXISTS (SELECT 1 FROM medical_history WHERE author_id IS NOT NULL) THEN
        RAISE EXCEPTION 'Hay entradas con autor cargado despues de crear la columna';
    END IF;

    IF (SELECT count(*) FROM medical_history) <> entradas_antes THEN
        RAISE EXCEPTION 'La cantidad de entradas cambio durante la migracion';
    END IF;
END $$;

COMMIT;
