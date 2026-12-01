-- ============================================================================
-- Operadores: alta de medicos
-- No son datos de ejemplo. Se ejecuta a mano y de a un bloque, reemplazando
-- antes los valores entre < >. No ejecutar este archivo completo.
-- Las fechas usan la zona America/Argentina/Buenos_Aires: si la aplicacion
-- corre con otra MEDTRACKER_TIMEZONE, cambiar la zona en los bloques.
-- ============================================================================

-- a) Bandeja de pendientes, del pedido mas viejo al mas nuevo.
-- same_license_count: cuantos OTROS usuarios no dados de baja (con cualquier
-- estado de pedido) tienen la misma matricula. same_license_deleted_count: lo
-- mismo entre las cuentas dadas de baja. El numero se compara en la misma forma
-- canonica que usa el indice unico.
-- active_treatments_count: tratamientos vigentes de quien pide. Si tiene, hay
-- que resolverlos o hablar con la persona antes de aprobar: como medico deja de
-- tener las pantallas para confirmar sus tomas.
-- patient_appointments_count, caregiver_links_count y caregiver_requests_count:
-- lo que aprobar (bloque b) va a cancelar o dar de baja, contado donde quien
-- pide figura como paciente.
SELECT u.id, u.name, u.email, u.doctor_specialty, u.doctor_license_type,
       u.doctor_license_number, u.doctor_license_province, u.doctor_requested_at::text AS requested_at,
       (SELECT count(*)
          FROM "user" o
         WHERE o.id <> u.id
           AND o.deleted_at IS NULL
           AND o.doctor_license_type = u.doctor_license_type
           AND ltrim(regexp_replace(upper(o.doctor_license_number), '[^A-Z0-9]', '', 'g'), '0')
             = ltrim(regexp_replace(upper(u.doctor_license_number), '[^A-Z0-9]', '', 'g'), '0')
           AND lower(o.doctor_license_province) IS NOT DISTINCT FROM lower(u.doctor_license_province)
       ) AS same_license_count,
       (SELECT count(*)
          FROM "user" o
         WHERE o.id <> u.id
           AND o.deleted_at IS NOT NULL
           AND o.doctor_license_type = u.doctor_license_type
           AND ltrim(regexp_replace(upper(o.doctor_license_number), '[^A-Z0-9]', '', 'g'), '0')
             = ltrim(regexp_replace(upper(u.doctor_license_number), '[^A-Z0-9]', '', 'g'), '0')
           AND lower(o.doctor_license_province) IS NOT DISTINCT FROM lower(u.doctor_license_province)
       ) AS same_license_deleted_count,
       (SELECT count(*)
          FROM treatment t
         WHERE t.user_id = u.id
           AND t.deleted_at IS NULL
           AND t.completed = false
       ) AS active_treatments_count,
       (SELECT count(*)
          FROM medical_appointment a
         WHERE a.patient_id = u.id
           AND a.deleted_at IS NULL
           AND a.status IN ('PENDING', 'CONFIRMED')
       ) AS patient_appointments_count,
       (SELECT count(*)
          FROM caregiver_link l
         WHERE l.patient_id = u.id
           AND l.deleted_at IS NULL
       ) AS caregiver_links_count,
       (SELECT count(*)
          FROM caregiver_request r
         WHERE r.patient_id = u.id
           AND r.deleted_at IS NULL
       ) AS caregiver_requests_count
  FROM "user" u
 WHERE u.role = 'PATIENT'
   AND u.doctor_request_status = 'PENDING'
   AND u.deleted_at IS NULL
 ORDER BY u.doctor_requested_at ASC;

-- b) Aprobar un pedido. Es UNA transaccion: ejecutar en psql, en UNA sola
-- sesion, mirar cada resultado y recien entonces hacer COMMIT. NO correrlo
-- sentencia por sentencia en el SQL Editor de Neon: alli no hay transaccion ni
-- bloqueo y un error a mitad dejaria cambios sueltos.
-- NO dejar la transaccion abierta: el FOR UPDATE frena el login y el refresh de
-- esa persona. Si pasa mas de 120 segundos sin ejecutar nada, el servidor corta
-- la sesion. Si psql avisa que se corto la conexion, NO seguir con las
-- sentencias que faltan (quedarian fuera de la transaccion): empezar de nuevo
-- desde la bandeja.
-- Copiar la columna requested_at completa de la bandeja en TODAS las
-- sentencias. El primer SELECT y el ultimo UPDATE deben devolver EXACTAMENTE
-- 1 fila. Las filas que devuelven los tres UPDATE intermedios deben coincidir
-- con los tres contadores de la bandeja (bloque a):
--   citas       -> patient_appointments_count
--   solicitudes -> caregiver_requests_count
--   vinculos    -> caregiver_links_count
-- Si algo no coincide (por ejemplo 0 filas por un requested_at mal pegado), o
-- si alguna sentencia da error, hacer ROLLBACK antes del COMMIT y volver a mirar
-- la bandeja.
-- Como medico deja de ser paciente: cancela sus citas PENDING y CONFIRMED como
-- paciente (tambien las pasadas: una CONFIRMED vieja da acceso al historial) y
-- da de baja las solicitudes y los vinculos de tutor donde es el paciente. Sus
-- tratamientos no se tocan.
BEGIN;
SET LOCAL idle_in_transaction_session_timeout = '120s';

-- Bloquea la fila y confirma que el pedido sigue pendiente.
SELECT id, name, email
  FROM "user"
 WHERE id = '<ID>'
   AND deleted_at IS NULL
   AND role = 'PATIENT'
   AND doctor_request_status = 'PENDING'
   AND doctor_requested_at = TIMESTAMP '<copiar de la bandeja>'
   FOR UPDATE;

-- Citas: tantas filas como patient_appointments_count.
UPDATE medical_appointment
   SET status = 'CANCELLED',
       updated_at = now() AT TIME ZONE 'America/Argentina/Buenos_Aires'
 WHERE patient_id = '<ID>'
   AND deleted_at IS NULL
   AND status IN ('PENDING', 'CONFIRMED')
   AND EXISTS (SELECT 1 FROM "user"
                WHERE id = '<ID>' AND deleted_at IS NULL AND role = 'PATIENT'
                  AND doctor_request_status = 'PENDING'
                  AND doctor_requested_at = TIMESTAMP '<copiar de la bandeja>')
RETURNING id, doctor_id, date_time;

-- Solicitudes: tantas filas como caregiver_requests_count.
UPDATE caregiver_request
   SET deleted_at = now() AT TIME ZONE 'America/Argentina/Buenos_Aires',
       updated_at = now() AT TIME ZONE 'America/Argentina/Buenos_Aires'
 WHERE patient_id = '<ID>'
   AND deleted_at IS NULL
   AND EXISTS (SELECT 1 FROM "user"
                WHERE id = '<ID>' AND deleted_at IS NULL AND role = 'PATIENT'
                  AND doctor_request_status = 'PENDING'
                  AND doctor_requested_at = TIMESTAMP '<copiar de la bandeja>')
RETURNING caregiver_id, status;

-- Vinculos: tantas filas como caregiver_links_count.
UPDATE caregiver_link
   SET deleted_at = now() AT TIME ZONE 'America/Argentina/Buenos_Aires',
       updated_at = now() AT TIME ZONE 'America/Argentina/Buenos_Aires'
 WHERE patient_id = '<ID>'
   AND deleted_at IS NULL
   AND EXISTS (SELECT 1 FROM "user"
                WHERE id = '<ID>' AND deleted_at IS NULL AND role = 'PATIENT'
                  AND doctor_request_status = 'PENDING'
                  AND doctor_requested_at = TIMESTAMP '<copiar de la bandeja>')
RETURNING caregiver_id;

-- Va al final: las sentencias de arriba exigen que el pedido siga pendiente.
UPDATE "user"
   SET role = 'DOCTOR',
       doctor_request_status = 'APPROVED',
       doctor_request_rejection_reason = NULL,
       updated_at = now() AT TIME ZONE 'America/Argentina/Buenos_Aires'
 WHERE id = '<ID>'
   AND deleted_at IS NULL
   AND role = 'PATIENT'
   AND doctor_request_status = 'PENDING'
   AND doctor_requested_at = TIMESTAMP '<copiar de la bandeja>'
RETURNING id, role, doctor_request_status;

COMMIT;

-- Verificacion, despues del COMMIT: los tres deben dar 0.
SELECT (SELECT count(*)
          FROM medical_appointment
         WHERE patient_id = '<ID>'
           AND deleted_at IS NULL
           AND status IN ('PENDING', 'CONFIRMED')
       ) AS active_patient_appointments,
       (SELECT count(*)
          FROM caregiver_link
         WHERE patient_id = '<ID>'
           AND deleted_at IS NULL
       ) AS active_caregiver_links,
       (SELECT count(*)
          FROM caregiver_request
         WHERE patient_id = '<ID>'
           AND deleted_at IS NULL
       ) AS active_caregiver_requests;

-- c) Rechazar un pedido (el rol no cambia). Copiar la columna requested_at
-- completa de la bandeja y escribir el motivo, que la persona va a leer.
-- El motivo es texto libre: duplicar toda comilla simple (') y no pasar de 255
-- caracteres. No puede quedar vacio.
-- Debe devolver EXACTAMENTE 1 fila. Si devuelve 0, el pedido cambio: volver a
-- mirar la bandeja.
-- OJO: no cargar ningun motivo hasta que el codigo nuevo este desplegado.
-- El motivo lo lee la persona: sin datos de terceros (por ejemplo quien mas
-- tiene esa matricula) ni notas internas. Si no se reemplaza <MOTIVO>, se
-- guarda tal cual. En psql conviene usar una variable en vez de pegar el texto
-- entre comillas: \set motivo '...' y despues btrim(:'motivo').
UPDATE "user"
   SET doctor_request_status = 'REJECTED',
       doctor_request_rejection_reason = btrim('<MOTIVO>'),
       updated_at = now() AT TIME ZONE 'America/Argentina/Buenos_Aires'
 WHERE id = '<ID>'
   AND deleted_at IS NULL
   AND role = 'PATIENT'
   AND doctor_request_status = 'PENDING'
   AND doctor_requested_at = TIMESTAMP '<copiar de la bandeja>'
RETURNING id, role, doctor_request_status;

-- d) Cargar la matricula de medicos que YA existen.
-- Los 5 campos (especialidad, tipo, numero, estado y fecha del pedido) se cargan
-- juntos: lo exige user_doctor_request_complete_check. La provincia va solo si
-- el tipo es PROVINCIAL (entre comillas simples y con su nombre oficial, con
-- tildes); si es NATIONAL va NULL. La base no valida el formato: usar el mismo
-- que la API (letras, digitos y guiones sueltos, con algun digito del 1 al 9).
-- Los datos los dio otra persona: duplicar toda comilla simple que traigan. Con
-- psql se pueden usar variables (\set y despues :'especialidad') en vez de pegar
-- texto entre comillas.
-- Debe devolver EXACTAMENTE 1 fila. Si devuelve 0, revisar el id, el rol y que
-- no tenga ya un pedido.
-- No avisa por push: el mismo UPDATE deja la decision marcada como ya avisada
-- (doctor_request_notified_status y doctor_request_notified_for, que lleva la
-- misma fecha que doctor_requested_at; now() no cambia dentro de la sentencia).
-- Necesita migration-doctor-request-notified.sql. Los bloques b, c y e no tocan
-- esas columnas: sus decisiones se avisan.
UPDATE "user"
   SET doctor_specialty = btrim('<ESPECIALIDAD>'),
       doctor_license_type = '<NATIONAL|PROVINCIAL>',
       doctor_license_number = upper(btrim('<NUMERO>')),
       doctor_license_province = btrim(<'PROVINCIA' o NULL>),
       doctor_request_status = 'APPROVED',
       doctor_requested_at = now() AT TIME ZONE 'America/Argentina/Buenos_Aires',
       doctor_request_notified_status = 'APPROVED',
       doctor_request_notified_for = now() AT TIME ZONE 'America/Argentina/Buenos_Aires',
       updated_at = now() AT TIME ZONE 'America/Argentina/Buenos_Aires'
 WHERE id = '<ID>'
   AND role = 'DOCTOR'
   AND deleted_at IS NULL
   AND doctor_request_status IS NULL
RETURNING id, doctor_request_status;

-- e) Revocar una aprobacion. Es UNA transaccion: ejecutar en psql, en UNA sola
-- sesion, mirar cada resultado y recien entonces hacer COMMIT. NO correrlo
-- sentencia por sentencia en el SQL Editor de Neon: alli no hay transaccion ni
-- bloqueo y un error a mitad dejaria cambios sueltos.
-- NO dejar la transaccion abierta: el FOR UPDATE frena el login y el refresh de
-- esa persona. Si pasa mas de 120 segundos sin ejecutar nada, el servidor corta
-- la sesion. Si psql avisa que se corto la conexion, NO seguir con las
-- sentencias que faltan (quedarian fuera de la transaccion): empezar de nuevo
-- el bloque.
-- El primer SELECT y el ultimo UPDATE deben devolver EXACTAMENTE 1 fila; si no,
-- o si alguna sentencia da error, hacer ROLLBACK.
-- Cancela las citas PENDING y CONFIRMED donde figura como medico (el acceso al
-- historial depende de ellas), revoca sus sesiones y lo deja PATIENT con el
-- pedido REJECTED, que puede volver a enviar. NO borra los historiales que ya
-- cargo. La matricula queda libre: el indice unico solo cubre los APPROVED.
-- Solo alcanza a pedidos APPROVED: no a un medico sin matricula cargada.
-- refresh_token usa TIMESTAMPTZ: por eso revoked_at va con now() sin zona.
-- El motivo (que la persona va a leer) va entre comillas simples o como NULL:
-- duplicar toda comilla simple (') y no pasar de 255 caracteres.
-- OJO: no cargar ningun motivo hasta que el codigo nuevo este desplegado.
-- El motivo lo lee la persona: sin datos de terceros (por ejemplo quien mas
-- tiene esa matricula) ni notas internas. Si se escribe 'MOTIVO' sin cambiar el
-- texto, se guarda tal cual. En psql conviene usar una variable:
-- \set motivo '...' y despues btrim(:'motivo').
BEGIN;
SET LOCAL idle_in_transaction_session_timeout = '120s';

-- Bloquea la fila y confirma que es un medico aprobado.
SELECT id, name, email
  FROM "user"
 WHERE id = '<ID>'
   AND role = 'DOCTOR'
   AND doctor_request_status = 'APPROVED'
   FOR UPDATE;

UPDATE medical_appointment
   SET status = 'CANCELLED',
       updated_at = now() AT TIME ZONE 'America/Argentina/Buenos_Aires'
 WHERE doctor_id = '<ID>'
   AND deleted_at IS NULL
   AND status IN ('PENDING', 'CONFIRMED')
   AND EXISTS (SELECT 1 FROM "user"
                WHERE id = '<ID>' AND role = 'DOCTOR' AND doctor_request_status = 'APPROVED')
RETURNING id, patient_id, date_time;

UPDATE refresh_token
   SET revoked_at = now()
 WHERE user_id = '<ID>'
   AND revoked_at IS NULL
   AND expires_at > now()
   AND EXISTS (SELECT 1 FROM "user"
                WHERE id = '<ID>' AND role = 'DOCTOR' AND doctor_request_status = 'APPROVED')
RETURNING id;

-- Va al final: las sentencias de arriba exigen que todavia sea medico aprobado.
UPDATE "user"
   SET role = 'PATIENT',
       doctor_request_status = 'REJECTED',
       doctor_request_rejection_reason = btrim(<'MOTIVO' o NULL>),
       updated_at = now() AT TIME ZONE 'America/Argentina/Buenos_Aires'
 WHERE id = '<ID>'
   AND role = 'DOCTOR'
   AND doctor_request_status = 'APPROVED'
RETURNING id, role, doctor_request_status;

COMMIT;

-- f) Solo lectura: medicos que todavia tienen algo activo como paciente (por
-- ejemplo, aprobados antes de que el bloque b cancelara y diera de baja). Sin
-- filas = no hay nada que limpiar. El bloque g solo alcanza a los que tienen el
-- pedido APPROVED.
SELECT d.id, d.patient_appointments_count, d.caregiver_links_count, d.caregiver_requests_count
  FROM (SELECT u.id,
               (SELECT count(*)
                  FROM medical_appointment a
                 WHERE a.patient_id = u.id
                   AND a.deleted_at IS NULL
                   AND a.status IN ('PENDING', 'CONFIRMED')
               ) AS patient_appointments_count,
               (SELECT count(*)
                  FROM caregiver_link l
                 WHERE l.patient_id = u.id
                   AND l.deleted_at IS NULL
               ) AS caregiver_links_count,
               (SELECT count(*)
                  FROM caregiver_request r
                 WHERE r.patient_id = u.id
                   AND r.deleted_at IS NULL
               ) AS caregiver_requests_count
          FROM "user" u
         WHERE u.role = 'DOCTOR'
       ) d
 WHERE d.patient_appointments_count + d.caregiver_links_count + d.caregiver_requests_count > 0
 ORDER BY d.id;

-- g) Limpiar lo que un medico ya aprobado conserva como paciente (ids de la
-- consulta f, de a uno). Es UNA transaccion: ejecutar en psql, en UNA sola
-- sesion, mirar cada resultado y recien entonces hacer COMMIT. NO correrlo
-- sentencia por sentencia en el SQL Editor de Neon: alli no hay transaccion ni
-- bloqueo y un error a mitad dejaria cambios sueltos.
-- NO dejar la transaccion abierta: el FOR UPDATE frena el login y el refresh de
-- esa persona. Si pasa mas de 120 segundos sin ejecutar nada, el servidor corta
-- la sesion. Si psql avisa que se corto la conexion, NO seguir con las
-- sentencias que faltan (quedarian fuera de la transaccion): empezar de nuevo
-- desde la consulta f.
-- El primer SELECT debe devolver EXACTAMENTE 1 fila. Las filas que devuelven los
-- tres UPDATE deben coincidir con los tres contadores de la consulta f:
--   citas       -> patient_appointments_count
--   solicitudes -> caregiver_requests_count
--   vinculos    -> caregiver_links_count
-- Si algo no coincide o alguna sentencia da error, hacer ROLLBACK antes del
-- COMMIT y volver a mirar la consulta f.
BEGIN;
SET LOCAL idle_in_transaction_session_timeout = '120s';

-- Bloquea la fila y confirma que es un medico aprobado.
SELECT id, role, doctor_request_status
  FROM "user"
 WHERE id = '<ID>'
   AND role = 'DOCTOR'
   AND doctor_request_status = 'APPROVED'
   FOR UPDATE;

-- Citas: tantas filas como patient_appointments_count.
UPDATE medical_appointment
   SET status = 'CANCELLED',
       updated_at = now() AT TIME ZONE 'America/Argentina/Buenos_Aires'
 WHERE patient_id = '<ID>'
   AND deleted_at IS NULL
   AND status IN ('PENDING', 'CONFIRMED')
   AND EXISTS (SELECT 1 FROM "user"
                WHERE id = '<ID>' AND role = 'DOCTOR' AND doctor_request_status = 'APPROVED')
RETURNING id, doctor_id, date_time;

-- Solicitudes: tantas filas como caregiver_requests_count.
UPDATE caregiver_request
   SET deleted_at = now() AT TIME ZONE 'America/Argentina/Buenos_Aires',
       updated_at = now() AT TIME ZONE 'America/Argentina/Buenos_Aires'
 WHERE patient_id = '<ID>'
   AND deleted_at IS NULL
   AND EXISTS (SELECT 1 FROM "user"
                WHERE id = '<ID>' AND role = 'DOCTOR' AND doctor_request_status = 'APPROVED')
RETURNING caregiver_id, status;

-- Vinculos: tantas filas como caregiver_links_count.
UPDATE caregiver_link
   SET deleted_at = now() AT TIME ZONE 'America/Argentina/Buenos_Aires',
       updated_at = now() AT TIME ZONE 'America/Argentina/Buenos_Aires'
 WHERE patient_id = '<ID>'
   AND deleted_at IS NULL
   AND EXISTS (SELECT 1 FROM "user"
                WHERE id = '<ID>' AND role = 'DOCTOR' AND doctor_request_status = 'APPROVED')
RETURNING caregiver_id;

COMMIT;

-- Verificacion, despues del COMMIT: los tres deben dar 0.
SELECT (SELECT count(*)
          FROM medical_appointment
         WHERE patient_id = '<ID>'
           AND deleted_at IS NULL
           AND status IN ('PENDING', 'CONFIRMED')
       ) AS active_patient_appointments,
       (SELECT count(*)
          FROM caregiver_link
         WHERE patient_id = '<ID>'
           AND deleted_at IS NULL
       ) AS active_caregiver_links,
       (SELECT count(*)
          FROM caregiver_request
         WHERE patient_id = '<ID>'
           AND deleted_at IS NULL
       ) AS active_caregiver_requests;
