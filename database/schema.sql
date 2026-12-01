CREATE TYPE user_role AS ENUM ('PATIENT', 'CAREGIVER', 'DOCTOR');
CREATE TYPE dose_status AS ENUM ('PENDING', 'CONFIRMED', 'SKIPPED');

CREATE TABLE "user" (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name VARCHAR(150) NOT NULL,
    email VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    role user_role NOT NULL,
    fcm_token VARCHAR(255),
    -- pedido de alta como medico: todo NULL si el usuario nunca lo hizo
    doctor_specialty VARCHAR(100),
    doctor_license_type VARCHAR(20),
    doctor_license_number VARCHAR(20),
    doctor_license_province VARCHAR(100),
    doctor_request_status VARCHAR(20),
    doctor_requested_at TIMESTAMP,
    -- lo carga el operador al rechazar o revocar
    doctor_request_rejection_reason VARCHAR(255),
    -- par (estado, fecha del pedido) del ultimo aviso push de la decision
    doctor_request_notified_status VARCHAR(20),
    doctor_request_notified_for TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now(),
    deleted_at TIMESTAMP,
    CONSTRAINT user_doctor_license_type_check
        CHECK (doctor_license_type IN ('NATIONAL', 'PROVINCIAL')),
    CONSTRAINT user_doctor_request_status_check
        CHECK (doctor_request_status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT user_doctor_request_notified_status_check
        CHECK (doctor_request_notified_status IN ('APPROVED', 'REJECTED')),
    -- un pedido se carga completo o no se carga (la provincia va aparte)
    CONSTRAINT user_doctor_request_complete_check
        CHECK (num_nonnulls(doctor_specialty, doctor_license_type, doctor_license_number,
            doctor_request_status, doctor_requested_at) IN (0, 5)),
    -- la provincia existe si y solo si la matricula es provincial
    CONSTRAINT user_doctor_license_province_check
        CHECK ((doctor_license_province IS NOT NULL)
            = (doctor_license_type IS NOT DISTINCT FROM 'PROVINCIAL')),
    -- solo un pedido rechazado tiene motivo, y no vacio. IS NOT DISTINCT FROM
    -- tambien rechaza un motivo sin pedido (estado NULL)
    CONSTRAINT user_doctor_rejection_reason_check
        CHECK (doctor_request_rejection_reason IS NULL
            OR (doctor_request_status IS NOT DISTINCT FROM 'REJECTED'
                AND length(btrim(doctor_request_rejection_reason)) > 0))
);

-- Una matricula aprobada no puede repetirse entre usuarios activos.
-- NULLS NOT DISTINCT hace que dos matriculas nacionales (provincia NULL) con el
-- mismo numero cuenten como duplicadas. El numero se compara en su forma
-- canonica (mayusculas, solo letras y digitos, sin ceros iniciales).
CREATE UNIQUE INDEX user_doctor_license_approved_key
    ON "user" (doctor_license_type,
        ltrim(regexp_replace(upper(doctor_license_number), '[^A-Z0-9]', '', 'g'), '0'),
        lower(doctor_license_province)) NULLS NOT DISTINCT
    WHERE doctor_request_status = 'APPROVED' AND deleted_at IS NULL;

-- Catálogo compartido, de solo lectura para los usuarios y sin dato sensible
-- ni dueño individual: no hay riesgo de enumeración/IDOR, por eso usa clave
-- autoincremental en vez de UUID.
CREATE TABLE medication (
    id SERIAL PRIMARY KEY,
    name VARCHAR(150) NOT NULL,
    administration_form VARCHAR(50) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now(),
    deleted_at TIMESTAMP
);

CREATE TABLE treatment (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES "user"(id),
    medication_id INTEGER NOT NULL REFERENCES medication(id),
    dosage VARCHAR(100) NOT NULL,
    frequency VARCHAR(100) NOT NULL,
    start_date TIMESTAMP NOT NULL,
    end_date TIMESTAMP,
    start_time TIME,
    end_time TIME,
    completed BOOLEAN NOT NULL DEFAULT false,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now(),
    deleted_at TIMESTAMP
);

-- Patron recurrente de recordatorio para un tratamiento: una hora del dia
-- (y, opcionalmente, dias de la semana puntuales o un intervalo de N dias
-- contado desde start_date) que se repite mientras el
-- tratamiento este vigente. Para "4 veces al dia" se crean hasta 4 filas de
-- reminder (una por horario), NO una fila por cada toma real: las tomas
-- individuales se modelan en "dose", generadas a partir de este patron
-- (por un job diario, o al consultar) usando treatment.start_date/end_date
-- como limites. Asi se evita insertar una fila de reminder por cada toma
-- (ej. 40 filas para 4 veces al dia durante 10 dias).
CREATE TABLE reminder (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    treatment_id UUID NOT NULL REFERENCES treatment(id),
    time TIME NOT NULL,
    days_of_week VARCHAR(20)[],
    interval_days INTEGER,
    start_date DATE,
    message VARCHAR(255) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT true,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now(),
    deleted_at TIMESTAMP,
    CONSTRAINT reminder_interval_days_check
        CHECK (interval_days IS NULL OR interval_days >= 1),
    -- cada N dias y dias de la semana son excluyentes
    CONSTRAINT reminder_interval_xor_days_check
        CHECK (interval_days IS NULL OR days_of_week IS NULL),
    -- la fecha de inicio existe si y solo si hay intervalo
    CONSTRAINT reminder_interval_start_check
        CHECK ((interval_days IS NULL) = (start_date IS NULL))
);

-- RN-07: un tratamiento no puede tener dos recordatorios con la misma hora y
-- el mismo patron (dias de la semana, o intervalo y fecha de inicio).
-- NULLS NOT DISTINCT hace que dos "todos los dias" (days_of_week e
-- interval_days NULL) cuenten como duplicados, y el WHERE deja fuera a los
-- eliminados logicamente para poder volver a crear uno igual.
CREATE UNIQUE INDEX reminder_treatment_time_days_key
    ON reminder (treatment_id, time, days_of_week, interval_days, start_date) NULLS NOT DISTINCT
    WHERE deleted_at IS NULL;

-- Cada fila es UNA toma real, generada a partir de un reminder para una
-- fecha concreta. Aca si corresponde una fila por toma: es lo que permite
-- llevar el historial de adherencia (RF-08, RF-09, RN-05).
CREATE TABLE dose (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    reminder_id UUID NOT NULL REFERENCES reminder(id),
    scheduled_at TIMESTAMP NOT NULL,
    confirmed_at TIMESTAMP,
    status dose_status NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now(),
    deleted_at TIMESTAMP
);

-- Un reminder genera como maximo una toma por horario: hace idempotente el job
-- diario de generacion de dosis aunque corra dos veces a la vez.
CREATE UNIQUE INDEX dose_reminder_scheduled_key
    ON dose (reminder_id, scheduled_at);

-- Asociada al usuario destinatario y, opcionalmente, al reminder que la originó,
-- con flag de lectura en vez de un estado de envío separado.
CREATE TABLE notification (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES "user"(id),
    reminder_id UUID REFERENCES reminder(id),
    dose_id UUID REFERENCES dose(id),
    message VARCHAR(255) NOT NULL,
    read BOOLEAN NOT NULL DEFAULT false,
    sent_at TIMESTAMP NOT NULL DEFAULT now(),
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now(),
    deleted_at TIMESTAMP
);

-- Una notificacion como maximo por toma y destinatario (dose_id NULL = sin toma
-- asociada; el unique comun admite varias filas con NULL).
CREATE UNIQUE INDEX notification_dose_user_key ON notification (dose_id, user_id);

-- Tabla de vinculo puro entre dos usuarios: no tiene identidad propia mas
-- alla del par (caregiver_id, patient_id), asi que no lleva un "id"
-- surrogado aparte -- la clave primaria es la propia relacion.
CREATE TABLE caregiver_link (
    caregiver_id UUID NOT NULL REFERENCES "user"(id),
    patient_id UUID NOT NULL REFERENCES "user"(id),
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now(),
    deleted_at TIMESTAMP,
    PRIMARY KEY (caregiver_id, patient_id)
);

-- Solicitud de vinculo que un paciente le manda a un tutor. No da acceso a
-- datos: el acceso sale solo de caregiver_link. Una sola fila por par, que se
-- reutiliza en cada nuevo envio.
CREATE TABLE caregiver_request (
    caregiver_id UUID NOT NULL REFERENCES "user"(id),
    patient_id UUID NOT NULL REFERENCES "user"(id),
    status VARCHAR(20) NOT NULL,
    requested_at TIMESTAMP NOT NULL,
    responded_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now(),
    deleted_at TIMESTAMP,
    PRIMARY KEY (caregiver_id, patient_id),
    CONSTRAINT caregiver_request_status_check
        CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED')),
    CONSTRAINT caregiver_request_distinct_users_check
        CHECK (caregiver_id <> patient_id)
);

-- La clave primaria empieza por caregiver_id: las busquedas por paciente
-- necesitan su propio indice.
CREATE INDEX caregiver_request_patient_id_idx ON caregiver_request (patient_id);

CREATE TABLE medical_appointment (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    patient_id UUID NOT NULL REFERENCES "user"(id),
    doctor_id UUID NOT NULL REFERENCES "user"(id),
    date_time TIMESTAMP NOT NULL,
    reason VARCHAR(255) NOT NULL,
    status VARCHAR(50) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'CONFIRMED', 'CANCELLED')),
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now(),
    deleted_at TIMESTAMP
);

CREATE TABLE medical_history (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    patient_id UUID NOT NULL REFERENCES "user"(id),
    -- quien cargo la entrada; NULL en las anteriores a esta columna
    author_id UUID REFERENCES "user"(id),
    diagnosis VARCHAR(255) NOT NULL,
    notes TEXT,
    record_date TIMESTAMP NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT now(),
    updated_at TIMESTAMP NOT NULL DEFAULT now(),
    deleted_at TIMESTAMP
);

-- Sesion renovable: de cada refresh token solo se guarda el hash SHA-256,
-- nunca el token. Cada uso lo rota (revoked_at + replaced_by) y emite otro;
-- reusar uno ya revocado revoca todos los del usuario.
CREATE TABLE refresh_token (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES "user"(id),
    token_hash VARCHAR(64) NOT NULL UNIQUE CHECK (length(token_hash) = 64),
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    revoked_at TIMESTAMPTZ,
    replaced_by UUID REFERENCES refresh_token(id) ON DELETE SET NULL
);

CREATE INDEX refresh_token_user_id_idx ON refresh_token (user_id);
CREATE INDEX refresh_token_expires_at_idx ON refresh_token (expires_at);
