-- Reversion de migration-doctor-request-notified.sql: quita las dos columnas.
-- La restriccion user_doctor_request_notified_status_check se va sola al quitar
-- su columna.
-- Se pierde que decisiones ya se avisaron (volver a migrar las marca todas como
-- avisadas, incluidas las que estaban pendientes).
-- Antes hay que volver a la version anterior de la aplicacion, y usar el bloque d
-- anterior de operator-queries.sql (el actual escribe estas columnas).
BEGIN;

-- Si la tabla esta ocupada, la reversion falla limpio a los 5 segundos en vez de
-- quedar esperando el bloqueo y trabando a los demas pedidos.
SET LOCAL lock_timeout = '5s';

ALTER TABLE "user" DROP COLUMN doctor_request_notified_status;
ALTER TABLE "user" DROP COLUMN doctor_request_notified_for;

COMMIT;
