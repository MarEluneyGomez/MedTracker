-- Motivo del rechazo de un pedido de medico, sobre el usuario.
-- Cambio aditivo: la columna admite NULL, asi que los usuarios existentes quedan
-- sin motivo. No es idempotente: si la columna ya existe, aborta.
-- Ejecutar ANTES de desplegar la aplicacion que la usa, y no cargar ningun
-- motivo hasta que este desplegada: la version anterior no lo limpia al reenviar
-- el pedido y el reenvio violaria el CHECK.
BEGIN;

-- Si la tabla esta ocupada, la migracion falla limpio a los 5 segundos en vez de
-- quedar esperando el bloqueo y trabando a los demas pedidos que llegan despues.
SET LOCAL lock_timeout = '5s';

-- Agrega la columna y el CHECK y los verifica en un solo bloque: cualquier
-- diferencia con lo esperado deshace todo.
DO $$
DECLARE
    usuarios_antes bigint;
    columna text;
    chequeo text;
BEGIN
    -- el bloqueo evita que se registre alguien entre los dos conteos
    LOCK TABLE "user" IN ACCESS EXCLUSIVE MODE;
    SELECT count(*) INTO usuarios_antes FROM "user";

    ALTER TABLE "user" ADD COLUMN doctor_request_rejection_reason VARCHAR(255);

    -- solo un pedido rechazado tiene motivo, y no vacio. IS NOT DISTINCT FROM
    -- tambien rechaza un motivo sin pedido (estado NULL)
    ALTER TABLE "user" ADD CONSTRAINT user_doctor_rejection_reason_check
        CHECK (doctor_request_rejection_reason IS NULL
            OR (doctor_request_status IS NOT DISTINCT FROM 'REJECTED'
                AND length(btrim(doctor_request_rejection_reason)) > 0));

    -- tipo, nulabilidad y default de la columna nueva
    SELECT format_type(a.atttypid, a.atttypmod)
               || CASE WHEN a.attnotnull THEN ' not null' ELSE '' END
               || COALESCE(' default ' || pg_get_expr(d.adbin, d.adrelid), '')
      INTO columna
      FROM pg_attribute a
      LEFT JOIN pg_attrdef d ON d.adrelid = a.attrelid AND d.adnum = a.attnum
     WHERE a.attrelid = to_regclass('"user"') AND a.attnum > 0 AND NOT a.attisdropped
       AND a.attname = 'doctor_request_rejection_reason';
    IF columna IS DISTINCT FROM 'character varying(255)' THEN
        RAISE EXCEPTION 'La columna del motivo no es la esperada: %', columna;
    END IF;

    -- El texto de un CHECK cambia segun la version de PostgreSQL: se comprueba
    -- que mencione las dos columnas, el estado y ningun otro texto.
    SELECT pg_get_constraintdef(oid) INTO chequeo
      FROM pg_constraint
     WHERE conrelid = to_regclass('"user"') AND contype = 'c' AND convalidated
       AND conname = 'user_doctor_rejection_reason_check';
    IF chequeo IS NULL
            OR position('doctor_request_rejection_reason' IN chequeo) = 0
            OR position('doctor_request_status' IN chequeo) = 0
            OR position('IS DISTINCT FROM' IN chequeo) = 0
            OR position('btrim' IN chequeo) = 0
            OR position('''REJECTED''' IN chequeo) = 0
            OR (SELECT count(*) FROM regexp_matches(chequeo, '''[^'']*''', 'g')) <> 1 THEN
        RAISE EXCEPTION 'El CHECK del motivo no es el esperado: %', chequeo;
    END IF;

    IF EXISTS (SELECT 1 FROM "user" WHERE doctor_request_rejection_reason IS NOT NULL) THEN
        RAISE EXCEPTION 'Hay usuarios con motivo cargado despues de crear la columna';
    END IF;

    IF (SELECT count(*) FROM "user") <> usuarios_antes THEN
        RAISE EXCEPTION 'La cantidad de usuarios cambio durante la migracion';
    END IF;
END $$;

COMMIT;
