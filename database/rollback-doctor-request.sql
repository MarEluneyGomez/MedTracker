-- Reversion de migration-doctor-request.sql.
-- Aborta si hay pedidos de medico cargados: revertir los perderia.
BEGIN;

-- Si la tabla esta ocupada, la reversion falla limpio a los 5 segundos en vez de
-- quedar esperando el bloqueo y trabando a los demas pedidos.
SET LOCAL lock_timeout = '5s';

-- El bloqueo evita que se cargue un pedido entre el chequeo de abajo y los
-- DROP COLUMN, que lo perderian.
LOCK TABLE "user" IN ACCESS EXCLUSIVE MODE;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM "user"
               WHERE num_nonnulls(doctor_specialty, doctor_license_type, doctor_license_number,
                   doctor_license_province, doctor_request_status, doctor_requested_at) > 0) THEN
        RAISE EXCEPTION 'Hay pedidos de medico cargados: revertir los perderia';
    END IF;
END $$;

DROP INDEX user_doctor_license_approved_key;

ALTER TABLE "user" DROP CONSTRAINT user_doctor_license_type_check;
ALTER TABLE "user" DROP CONSTRAINT user_doctor_request_status_check;
ALTER TABLE "user" DROP CONSTRAINT user_doctor_request_complete_check;
ALTER TABLE "user" DROP CONSTRAINT user_doctor_license_province_check;

ALTER TABLE "user" DROP COLUMN doctor_specialty;
ALTER TABLE "user" DROP COLUMN doctor_license_type;
ALTER TABLE "user" DROP COLUMN doctor_license_number;
ALTER TABLE "user" DROP COLUMN doctor_license_province;
ALTER TABLE "user" DROP COLUMN doctor_request_status;
ALTER TABLE "user" DROP COLUMN doctor_requested_at;

COMMIT;
