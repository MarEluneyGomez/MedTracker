-- Reversion de migration-notification-dose-user-unique.sql.
-- En este contexto reemplaza a rollback-notification-dose-id.sql: vuelve al indice
-- unico sobre (dose_id) y conserva la columna dose_id.
-- Aborta si alguna toma tiene mas de una notificacion (paciente y cuidadores):
-- el indice viejo no las admite y este script no borra datos.
-- Antes hay que volver a la version anterior de la aplicacion.
BEGIN;

-- Si la tabla esta ocupada, la reversion falla limpio a los 5 segundos en vez de
-- quedar esperando el bloqueo y trabando a los demas pedidos.
SET LOCAL lock_timeout = '5s';

-- El bloqueo evita que el job de push inserte una segunda notificacion de una
-- toma entre el chequeo de abajo y la creacion del indice.
LOCK TABLE notification IN ACCESS EXCLUSIVE MODE;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM notification WHERE dose_id IS NOT NULL
               GROUP BY dose_id HAVING count(*) > 1) THEN
        RAISE EXCEPTION 'Hay tomas con mas de una notificacion: no se puede volver al indice unico sobre dose_id';
    END IF;
END $$;

CREATE UNIQUE INDEX notification_dose_id_key ON notification (dose_id);

DROP INDEX notification_dose_user_key;

COMMIT;
