-- Aviso push de la decision sobre un pedido de medico, sobre "user": agrega el
-- par (estado, fecha del pedido) ya avisado. El estado avisado solo admite
-- APPROVED, REJECTED o NULL (CHECK).
-- En la misma transaccion marca como ya avisadas todas las decisiones que
-- existen (APPROVED y REJECTED), para no avisarlas al encender el job.
-- No es idempotente: si las columnas ya existen, aborta.
-- Orden: migrar PRIMERO, desplegar la aplicacion con el aviso apagado, revisar
-- los pendientes y recien despues encenderlo. El bloque d de
-- operator-queries.sql necesita estas columnas.
BEGIN;

-- Si la tabla esta ocupada, la migracion falla limpio a los 5 segundos en vez de
-- quedar esperando el bloqueo y trabando a los demas pedidos que llegan despues.
SET LOCAL lock_timeout = '5s';

-- Se toma desde el principio el bloqueo que va a pedir el ALTER TABLE: ninguna
-- decision puede entrar entre el backfill y el COMMIT.
LOCK TABLE "user" IN ACCESS EXCLUSIVE MODE;

ALTER TABLE "user" ADD COLUMN doctor_request_notified_status VARCHAR(20);
ALTER TABLE "user" ADD COLUMN doctor_request_notified_for TIMESTAMP;
ALTER TABLE "user" ADD CONSTRAINT user_doctor_request_notified_status_check
    CHECK (doctor_request_notified_status IN ('APPROVED', 'REJECTED'));

-- Backfill, tambien de las cuentas dadas de baja. notified_for copia
-- doctor_requested_at aunque sea NULL.
UPDATE "user"
   SET doctor_request_notified_status = doctor_request_status,
       doctor_request_notified_for = doctor_requested_at
 WHERE doctor_request_status IN ('APPROVED', 'REJECTED');

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM "user"
               WHERE doctor_request_status IN ('APPROVED', 'REJECTED')
                 AND (doctor_request_notified_status IS DISTINCT FROM doctor_request_status
                   OR doctor_request_notified_for IS DISTINCT FROM doctor_requested_at)) THEN
        RAISE EXCEPTION 'Quedaron decisiones sin marcar como avisadas';
    END IF;
END $$;

COMMIT;
