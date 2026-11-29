-- Solicitudes de vinculo tutor-paciente (caregiver_request).
-- Cambio aditivo: tabla nueva, no toca caregiver_link ni los datos existentes.
-- No es idempotente: si la tabla ya existe, aborta.
BEGIN;

-- La tabla nueva referencia a "user": si "user" esta ocupada, la migracion falla
-- limpio a los 5 segundos en vez de quedar esperando el bloqueo y trabando a los
-- demas pedidos que llegan despues.
SET LOCAL lock_timeout = '5s';

-- Crea la tabla y la verifica en un solo bloque: cualquier diferencia con lo
-- esperado deshace la creacion. Solo consulta el catalogo, no lee filas.
DO $$
DECLARE
    tbl regclass;
    columnas text;
    chequeo text;
BEGIN
    IF to_regclass('caregiver_request') IS NOT NULL THEN
        RAISE EXCEPTION 'La tabla caregiver_request ya existe';
    END IF;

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

    -- la clave primaria empieza por caregiver_id: las busquedas por paciente
    -- necesitan su propio indice
    CREATE INDEX caregiver_request_patient_id_idx ON caregiver_request (patient_id);

    tbl := to_regclass('caregiver_request');
    IF tbl IS NULL THEN
        RAISE EXCEPTION 'La tabla caregiver_request no se creo';
    END IF;

    -- nombre, tipo, nulabilidad y default de cada columna, en orden
    SELECT string_agg(a.attname || ' ' || format_type(a.atttypid, a.atttypmod)
               || CASE WHEN a.attnotnull THEN ' not null' ELSE '' END
               || COALESCE(' default ' || pg_get_expr(d.adbin, d.adrelid), ''),
               ', ' ORDER BY a.attnum)
      INTO columnas
      FROM pg_attribute a
      LEFT JOIN pg_attrdef d ON d.adrelid = a.attrelid AND d.adnum = a.attnum
     WHERE a.attrelid = tbl AND a.attnum > 0 AND NOT a.attisdropped;
    IF columnas IS DISTINCT FROM
            'caregiver_id uuid not null, '
            || 'patient_id uuid not null, '
            || 'status character varying(20) not null, '
            || 'requested_at timestamp without time zone not null, '
            || 'responded_at timestamp without time zone, '
            || 'created_at timestamp without time zone not null default now(), '
            || 'updated_at timestamp without time zone not null default now(), '
            || 'deleted_at timestamp without time zone' THEN
        RAISE EXCEPTION 'Columnas inesperadas en caregiver_request: %', columnas;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conrelid = tbl AND contype = 'p'
                     AND pg_get_constraintdef(oid) = 'PRIMARY KEY (caregiver_id, patient_id)') THEN
        RAISE EXCEPTION 'La clave primaria de caregiver_request no es la esperada';
    END IF;

    IF (SELECT count(*) FROM pg_constraint
        WHERE conrelid = tbl AND contype = 'f'
          AND pg_get_constraintdef(oid) IN (
              'FOREIGN KEY (caregiver_id) REFERENCES "user"(id)',
              'FOREIGN KEY (patient_id) REFERENCES "user"(id)')) <> 2 THEN
        RAISE EXCEPTION 'Las claves foraneas de caregiver_request no son las esperadas';
    END IF;

    -- El texto de un CHECK cambia segun la version de PostgreSQL: se comprueba
    -- que mencione los tres estados y ningun otro.
    SELECT pg_get_constraintdef(oid) INTO chequeo
      FROM pg_constraint
     WHERE conrelid = tbl AND contype = 'c' AND convalidated
       AND conname = 'caregiver_request_status_check';
    IF chequeo IS NULL
            OR position('status' IN chequeo) = 0
            OR position('''PENDING''' IN chequeo) = 0
            OR position('''ACCEPTED''' IN chequeo) = 0
            OR position('''REJECTED''' IN chequeo) = 0
            OR (SELECT count(*) FROM regexp_matches(chequeo, '''[^'']*''', 'g')) <> 3 THEN
        RAISE EXCEPTION 'El CHECK de status no es el esperado: %', chequeo;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conrelid = tbl AND contype = 'c' AND convalidated
                     AND conname = 'caregiver_request_distinct_users_check'
                     AND pg_get_constraintdef(oid) = 'CHECK ((caregiver_id <> patient_id))') THEN
        RAISE EXCEPTION 'El CHECK de usuarios distintos no es el esperado';
    END IF;

    -- indice comun (no unico ni parcial) y solo sobre patient_id
    IF NOT EXISTS (SELECT 1 FROM pg_index i
                   JOIN pg_class c ON c.oid = i.indexrelid
                   JOIN pg_attribute a ON a.attrelid = i.indrelid AND a.attnum = i.indkey[0]
                   WHERE i.indrelid = tbl AND c.relname = 'caregiver_request_patient_id_idx'
                     AND i.indnatts = 1 AND a.attname = 'patient_id'
                     AND i.indisvalid AND NOT i.indisunique AND i.indpred IS NULL) THEN
        RAISE EXCEPTION 'El indice sobre patient_id no es el esperado';
    END IF;

    -- los unicos indices son el de la clave primaria y el de patient_id, y los
    -- unicos CHECK el de status y el de usuarios distintos
    IF (SELECT count(*) FROM pg_index WHERE indrelid = tbl) <> 2
            OR (SELECT count(*) FROM pg_constraint WHERE conrelid = tbl AND contype = 'c') <> 2 THEN
        RAISE EXCEPTION 'caregiver_request no tiene los indices y CHECK esperados';
    END IF;
END $$;

COMMIT;
