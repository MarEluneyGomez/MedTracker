-- Reversion de migration-treatment-start-end-time.sql: quita start_time y
-- end_time de treatment.
-- Aborta si algun tratamiento (tambien los dados de baja) tiene alguna de las
-- dos cargada: borrar las columnas la perderia.
-- Antes hay que volver a la version anterior de la aplicacion (la actual
-- necesita las dos columnas).
-- Si aborta hay dos caminos: respaldar id, start_time y end_time fuera del
-- repositorio, poner las dos columnas en NULL y volver a correrla; o dejarlas,
-- porque la version anterior de la aplicacion funciona con ellas, aunque ignora
-- esas horas (no las aplica al generar tomas).
BEGIN;

-- Si la tabla esta ocupada, la reversion falla limpio a los 5 segundos en vez de
-- quedar esperando el bloqueo y trabando a los demas pedidos.
SET LOCAL lock_timeout = '5s';

DO $$
BEGIN
    -- El bloqueo evita que se cargue una hora entre el chequeo y el
    -- DROP COLUMN, que la perderia.
    LOCK TABLE treatment IN ACCESS EXCLUSIVE MODE;

    IF EXISTS (SELECT 1 FROM treatment
               WHERE start_time IS NOT NULL OR end_time IS NOT NULL) THEN
        RAISE EXCEPTION 'Hay tratamientos con hora de inicio o de fin: revertir las perderia';
    END IF;

    ALTER TABLE treatment DROP COLUMN start_time;
    ALTER TABLE treatment DROP COLUMN end_time;

    IF EXISTS (SELECT 1 FROM pg_attribute
               WHERE attrelid = to_regclass('treatment') AND NOT attisdropped
                 AND attname IN ('start_time', 'end_time')) THEN
        RAISE EXCEPTION 'Las columnas de hora siguen existiendo';
    END IF;
END $$;

COMMIT;
