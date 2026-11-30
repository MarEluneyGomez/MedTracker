-- Reversion de migration-medical-history-author.sql.
-- Aborta si hay alguna entrada con autor: borrar la columna lo perderia.
-- Antes hay que volver a la version anterior de la aplicacion.
-- Si aborta por entradas con autor hay dos caminos: respaldar id y author_id
-- fuera del repositorio, poner author_id en NULL y volver a correrla; o dejar
-- la columna, porque la version anterior de la aplicacion funciona con ella.
-- Borrar la columna con su FK puede bloquear tambien la tabla "user" mientras
-- dura: conviene correrla con poco trafico.
BEGIN;

-- Si la tabla esta ocupada, la reversion falla limpio a los 5 segundos en vez de
-- quedar esperando el bloqueo y trabando a los demas pedidos.
SET LOCAL lock_timeout = '5s';

DO $$
BEGIN
    -- El bloqueo evita que se cargue un autor entre el chequeo y el
    -- DROP COLUMN, que lo perderia.
    LOCK TABLE medical_history IN ACCESS EXCLUSIVE MODE;

    IF EXISTS (SELECT 1 FROM medical_history WHERE author_id IS NOT NULL) THEN
        RAISE EXCEPTION 'Hay entradas con autor: revertir lo perderia';
    END IF;

    -- la FK se borra junto con la columna
    ALTER TABLE medical_history DROP COLUMN author_id;

    IF EXISTS (SELECT 1 FROM pg_attribute
               WHERE attrelid = to_regclass('medical_history') AND NOT attisdropped
                 AND attname = 'author_id') THEN
        RAISE EXCEPTION 'La columna del autor sigue existiendo';
    END IF;
END $$;

COMMIT;
