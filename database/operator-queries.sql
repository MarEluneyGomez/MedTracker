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
       ) AS active_treatments_count
  FROM "user" u
 WHERE u.role = 'PATIENT'
   AND u.doctor_request_status = 'PENDING'
   AND u.deleted_at IS NULL
 ORDER BY u.doctor_requested_at ASC;

-- b) Aprobar un pedido. Copiar la columna requested_at completa de la bandeja.
-- Debe devolver EXACTAMENTE 1 fila. Si devuelve 0, el pedido cambio: volver a
-- mirar la bandeja.
UPDATE "user"
   SET role = 'DOCTOR',
       doctor_request_status = 'APPROVED',
       updated_at = now() AT TIME ZONE 'America/Argentina/Buenos_Aires'
 WHERE id = '<ID>'
   AND deleted_at IS NULL
   AND role = 'PATIENT'
   AND doctor_request_status = 'PENDING'
   AND doctor_requested_at = TIMESTAMP '<copiar de la bandeja>'
RETURNING id, role, doctor_request_status;

-- c) Rechazar un pedido (el rol no cambia). Copiar la columna requested_at
-- completa de la bandeja.
-- Debe devolver EXACTAMENTE 1 fila. Si devuelve 0, el pedido cambio: volver a
-- mirar la bandeja.
UPDATE "user"
   SET doctor_request_status = 'REJECTED',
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
UPDATE "user"
   SET doctor_specialty = btrim('<ESPECIALIDAD>'),
       doctor_license_type = '<NATIONAL|PROVINCIAL>',
       doctor_license_number = upper(btrim('<NUMERO>')),
       doctor_license_province = btrim(<'PROVINCIA' o NULL>),
       doctor_request_status = 'APPROVED',
       doctor_requested_at = now() AT TIME ZONE 'America/Argentina/Buenos_Aires',
       updated_at = now() AT TIME ZONE 'America/Argentina/Buenos_Aires'
 WHERE id = '<ID>'
   AND role = 'DOCTOR'
   AND deleted_at IS NULL
   AND doctor_request_status IS NULL
RETURNING id, doctor_request_status;

-- e) Revocar una aprobacion. Es UNA transaccion: ejecutar sentencia por
-- sentencia, mirar cada resultado y recien entonces hacer COMMIT. El primer
-- SELECT y el ultimo UPDATE deben devolver EXACTAMENTE 1 fila; si no, hacer
-- ROLLBACK.
-- Cancela las citas PENDING y CONFIRMED donde figura como medico (el acceso al
-- historial depende de ellas), revoca sus sesiones y lo deja PATIENT con el
-- pedido REJECTED, que puede volver a enviar. NO borra los historiales que ya
-- cargo. La matricula queda libre: el indice unico solo cubre los APPROVED.
-- Solo alcanza a pedidos APPROVED: no a un medico sin matricula cargada.
-- refresh_token usa TIMESTAMPTZ: por eso revoked_at va con now() sin zona.
BEGIN;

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
       updated_at = now() AT TIME ZONE 'America/Argentina/Buenos_Aires'
 WHERE id = '<ID>'
   AND role = 'DOCTOR'
   AND doctor_request_status = 'APPROVED'
RETURNING id, role, doctor_request_status;

COMMIT;
