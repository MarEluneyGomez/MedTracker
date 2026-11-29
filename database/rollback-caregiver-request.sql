-- Reversion de migration-caregiver-request.sql.
-- Aborta si hay solicitudes pendientes. Si no las hay, borra la tabla: se pierden
-- las solicitudes aceptadas, rechazadas y canceladas. No toca caregiver_link.
-- Antes hay que volver a la version anterior de la aplicacion.
BEGIN;

-- Si la tabla esta ocupada, la reversion falla limpio a los 5 segundos en vez de
-- quedar esperando el bloqueo y trabando a los demas pedidos.
SET LOCAL lock_timeout = '5s';

DO $$
BEGIN
    -- El bloqueo evita que se cargue una solicitud entre el chequeo y el
    -- DROP TABLE, que la perderia.
    LOCK TABLE caregiver_request IN ACCESS EXCLUSIVE MODE;

    IF EXISTS (SELECT 1 FROM caregiver_request
               WHERE status = 'PENDING' AND deleted_at IS NULL) THEN
        RAISE EXCEPTION 'Hay solicitudes de vinculo pendientes: revertir las perderia';
    END IF;

    DROP TABLE caregiver_request;

    IF to_regclass('caregiver_request') IS NOT NULL THEN
        RAISE EXCEPTION 'La tabla caregiver_request sigue existiendo';
    END IF;
END $$;

COMMIT;
