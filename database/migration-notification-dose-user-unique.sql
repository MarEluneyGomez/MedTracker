-- Una notificacion por toma y destinatario, sobre notification: el indice unico
-- pasa de (dose_id) a (dose_id, user_id), para avisar tambien a los cuidadores.
-- NO es puramente aditiva: elimina una restriccion (notification_dose_id_key).
-- No es idempotente: si el indice nuevo ya existe o el viejo falta, aborta.
-- Migrar PRIMERO y desplegar DESPUES la aplicacion que la usa.
BEGIN;

-- Si la tabla esta ocupada, la migracion falla limpio a los 5 segundos en vez de
-- quedar esperando el bloqueo y trabando a los demas pedidos que llegan despues.
SET LOCAL lock_timeout = '5s';

-- Se toma desde el principio el bloqueo que va a pedir el DROP INDEX, para no
-- escalarlo a mitad de la transaccion.
LOCK TABLE notification IN ACCESS EXCLUSIVE MODE;

-- Primero el indice nuevo (las filas con dose_id NULL siguen permitidas) y
-- despues se borra el viejo: la tabla nunca queda sin garantia de unicidad.
CREATE UNIQUE INDEX notification_dose_user_key ON notification (dose_id, user_id);

DROP INDEX notification_dose_id_key;

COMMIT;
