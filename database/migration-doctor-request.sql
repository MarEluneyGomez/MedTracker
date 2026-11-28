-- Pedido de alta como medico, con especialidad y matricula, sobre el usuario.
-- Cambio aditivo: las columnas admiten NULL, asi que los usuarios existentes
-- quedan sin pedido cargado.
BEGIN;

-- Si la tabla esta ocupada, la migracion falla limpio a los 5 segundos en vez de
-- quedar esperando el bloqueo y trabando a los demas pedidos que llegan despues.
SET LOCAL lock_timeout = '5s';

ALTER TABLE "user" ADD COLUMN doctor_specialty VARCHAR(100);
ALTER TABLE "user" ADD COLUMN doctor_license_type VARCHAR(20);
ALTER TABLE "user" ADD COLUMN doctor_license_number VARCHAR(20);
ALTER TABLE "user" ADD COLUMN doctor_license_province VARCHAR(100);
ALTER TABLE "user" ADD COLUMN doctor_request_status VARCHAR(20);
ALTER TABLE "user" ADD COLUMN doctor_requested_at TIMESTAMP;

ALTER TABLE "user" ADD CONSTRAINT user_doctor_license_type_check
    CHECK (doctor_license_type IN ('NATIONAL', 'PROVINCIAL'));

ALTER TABLE "user" ADD CONSTRAINT user_doctor_request_status_check
    CHECK (doctor_request_status IN ('PENDING', 'APPROVED', 'REJECTED'));

-- Un pedido se carga completo o no se carga (la provincia va aparte).
ALTER TABLE "user" ADD CONSTRAINT user_doctor_request_complete_check
    CHECK (num_nonnulls(doctor_specialty, doctor_license_type, doctor_license_number,
        doctor_request_status, doctor_requested_at) IN (0, 5));

-- La provincia existe si y solo si la matricula es provincial.
ALTER TABLE "user" ADD CONSTRAINT user_doctor_license_province_check
    CHECK ((doctor_license_province IS NOT NULL)
        = (doctor_license_type IS NOT DISTINCT FROM 'PROVINCIAL'));

-- Una matricula aprobada no puede repetirse entre usuarios activos.
-- NULLS NOT DISTINCT hace que dos matriculas nacionales (provincia NULL) con el
-- mismo numero cuenten como duplicadas. El numero se compara en su forma
-- canonica (mayusculas, solo letras y digitos, sin ceros iniciales).
CREATE UNIQUE INDEX user_doctor_license_approved_key
    ON "user" (doctor_license_type,
        ltrim(regexp_replace(upper(doctor_license_number), '[^A-Z0-9]', '', 'g'), '0'),
        lower(doctor_license_province)) NULLS NOT DISTINCT
    WHERE doctor_request_status = 'APPROVED' AND deleted_at IS NULL;

COMMIT;
