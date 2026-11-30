-- Reversion de migration-doctor-rejection-reason.sql.
-- Aborta si hay algun motivo cargado: borrar la columna lo perderia.
-- Antes hay que volver a la version anterior de la aplicacion. Va antes que
-- rollback-doctor-request.sql, porque el CHECK usa doctor_request_status.
--
-- Si aborta porque hay motivos cargados:
--   1. Respaldarlos fuera del repositorio (son texto sobre personas):
--        SELECT id, doctor_request_rejection_reason FROM "user"
--         WHERE doctor_request_rejection_reason IS NOT NULL;
--   2. Ponerlos en NULL sin tocar el estado, que sigue REJECTED:
--        UPDATE "user" SET doctor_request_rejection_reason = NULL
--         WHERE doctor_request_rejection_reason IS NOT NULL;
--   3. Volver a correr este archivo.
-- Con la aplicacion anterior ya en marcha, quien todavia tenga motivo no puede
-- reenviar su pedido: esa version no lo limpia y el CHECK lo impide.
BEGIN;

-- Si la tabla esta ocupada, la reversion falla limpio a los 5 segundos en vez de
-- quedar esperando el bloqueo y trabando a los demas pedidos.
SET LOCAL lock_timeout = '5s';

DO $$
BEGIN
    -- El bloqueo evita que se cargue un motivo entre el chequeo y el
    -- DROP COLUMN, que lo perderia.
    LOCK TABLE "user" IN ACCESS EXCLUSIVE MODE;

    IF EXISTS (SELECT 1 FROM "user" WHERE doctor_request_rejection_reason IS NOT NULL) THEN
        RAISE EXCEPTION 'Hay motivos de rechazo cargados: revertir los perderia';
    END IF;

    ALTER TABLE "user" DROP CONSTRAINT user_doctor_rejection_reason_check;
    ALTER TABLE "user" DROP COLUMN doctor_request_rejection_reason;

    IF EXISTS (SELECT 1 FROM pg_attribute
               WHERE attrelid = to_regclass('"user"') AND NOT attisdropped
                 AND attname = 'doctor_request_rejection_reason') THEN
        RAISE EXCEPTION 'La columna del motivo sigue existiendo';
    END IF;
END $$;

COMMIT;
