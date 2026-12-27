# Esquema de la base de datos

Volver al [README](../README.md).

## Diccionario de datos

> Nombres de tablas y campos en inglés (consistente con las convenciones de código del proyecto). Las descripciones se mantienen en español para facilitar la lectura del documento.
>
> **Criterio de claves primarias:** usamos tres criterios distintos según la naturaleza de cada tabla.
>
> **UUID** para toda entidad que representa datos de una persona y se expone individualmente por API (`user`, `treatment`, `reminder`, `dose`, `notification`, `medical_appointment`, `medical_history`): un ID secuencial permitiría enumerar o adivinar registros de otros usuarios (riesgo de enumeración/IDOR) sobre datos personales/médicos sensibles (RNF-04). Tampoco depende de una secuencia centralizada de la base. El id lo genera siempre el backend: el que mande el cliente al crear un registro se descarta.
>
> **Autoincremental** para catálogos compartidos, de solo lectura y sin dueño ni dato sensible. En nuestro caso, el único es `medication`: no hay riesgo de enumeración porque no hay nada que proteger ni que atribuir a un usuario puntual.
>
> **Clave compuesta** cuando la tabla es una relación entre dos usuarios sin identidad propia. En nuestro caso, `caregiver_link` y `caregiver_request`: el par (`caregiver_id`, `patient_id`) ya identifica la fila de forma única, así que agregar un `id` aparte sería redundante.

### Tabla: `user`

| Campo | Tipo | Descripción |
|---|---|---|
| id | UUID | Identificador único |
| name | VARCHAR | Nombre del usuario |
| email | VARCHAR | Email (único, usado para login) |
| password_hash | VARCHAR | Contraseña encriptada |
| role | ENUM | `PATIENT` / `CAREGIVER` / `DOCTOR` (paciente, tutor/responsable, o médico aprobado). Pesa en las citas (el médico de una cita debe ser `DOCTOR` y el paciente `PATIENT`), en los tratamientos, el historial médico y los vínculos de cuidador y sus solicitudes (solo las envía un `PATIENT`; el cuidador debe ser `CAREGIVER`), en el alta de medicamentos (`PATIENT` o `CAREGIVER`), en la baja de la propia cuenta (un `DOCTOR` no puede), en el pedido de médico (solo `PATIENT`), en el registro (no admite `DOCTOR`) y en el listado de médicos. El acceso a un historial ajeno no mira el rol: depende de una cita `CONFIRMED` en la que se figura como médico (el cuidador no accede) |
| fcm_token | VARCHAR | Token del dispositivo para notificaciones push (uno por usuario; se quita si otro usuario registra el mismo, al cerrar sesión o si FCM lo rechaza) |
| doctor_specialty | VARCHAR(100) (nullable) | Especialidad declarada en el pedido de médico |
| doctor_license_type | VARCHAR(20) (nullable) | `NATIONAL` / `PROVINCIAL` (restringido con `CHECK`) |
| doctor_license_number | VARCHAR(20) (nullable) | Número de matrícula |
| doctor_license_province | VARCHAR(100) (nullable) | Provincia que emitió la matrícula; tiene valor si y solo si el tipo es `PROVINCIAL` (`CHECK`) |
| doctor_request_status | VARCHAR(20) (nullable) | Estado del pedido: `PENDING` / `APPROVED` / `REJECTED` (restringido con `CHECK`) |
| doctor_requested_at | TIMESTAMP (nullable) | Fecha del último envío del pedido (o de la carga manual de la matrícula). Con la especialidad, el tipo, el número y el estado se cargan todos juntos o ninguno (`CHECK`) |
| doctor_request_rejection_reason | VARCHAR(255) (nullable) | Motivo del rechazo o la revocación, cargado por el operador. Solo puede tener valor, y no vacío, con el estado `REJECTED` (`CHECK`) |
| doctor_request_notified_status | VARCHAR(20) (nullable) | Estado de la última decisión avisada por push (o marcada para no avisarla): `APPROVED` / `REJECTED` (restringido con `CHECK`) |
| doctor_request_notified_for | TIMESTAMP (nullable) | `doctor_requested_at` de esa decisión avisada |
| created_at | TIMESTAMP | Fecha de alta del registro |
| updated_at | TIMESTAMP | Fecha de última modificación del registro |
| deleted_at | TIMESTAMP (nullable) | Fecha de eliminación lógica (soft delete). NULL si el registro está activo |

### Tabla: `medication`

Catálogo general de medicamentos, independiente de los usuarios (un mismo medicamento puede estar asociado a muchos usuarios distintos).

> **Nota de diseño:** a diferencia del resto de las tablas, usa `id` autoincremental en vez de `UUID`: es un catálogo compartido, de solo lectura para los usuarios, sin dueño individual ni dato sensible, así que no hay riesgo de enumeración/IDOR al exponerlo con un ID secuencial. Ver el criterio completo en **Criterio de claves primarias** más arriba.

| Campo | Tipo | Descripción |
|---|---|---|
| id | INTEGER (autoincremental) | Identificador único |
| name | VARCHAR | Nombre del medicamento |
| administration_form | VARCHAR | Oral, inyectable, tópico, etc. |
| created_at | TIMESTAMP | Fecha de alta del registro |
| updated_at | TIMESTAMP | Fecha de última modificación del registro |
| deleted_at | TIMESTAMP (nullable) | Fecha de eliminación lógica (soft delete). NULL si el registro está activo |

### Tabla: `treatment`

Relación entre un usuario y un medicamento. Acá viven los datos que varían según el caso (dosis, frecuencia, vigencia), ya que un mismo medicamento puede tomarse con distinta dosis o frecuencia según el usuario.

| Campo | Tipo | Descripción |
|---|---|---|
| id | UUID | Identificador único |
| user_id | FK → user.id | Usuario al que pertenece el tratamiento |
| medication_id | FK → medication.id | Medicamento asociado |
| dosage | VARCHAR | Dosis (ej. "500mg", "1 comprimido") |
| frequency | VARCHAR | Diaria, semanal, cada X horas, etc. |
| start_date | TIMESTAMP | Inicio del tratamiento |
| end_date | TIMESTAMP (nullable) | Fin del tratamiento (si aplica) |
| start_time | TIME (nullable) | Hora de inicio el primer día: no se generan tomas anteriores a esta hora. NULL = sin restricción |
| end_time | TIME (nullable) | Hora de fin el último día: no se generan tomas posteriores a esta hora. NULL = sin restricción |
| completed | BOOLEAN | Indica si el tratamiento fue completado |
| created_at | TIMESTAMP | Fecha de alta del registro |
| updated_at | TIMESTAMP | Fecha de última modificación del registro |
| deleted_at | TIMESTAMP (nullable) | Fecha de eliminación lógica (soft delete). NULL si el registro está activo |

### Tabla: `reminder`

> **Nota de diseño (corregido tras la devolución del profesor):** `reminder` es el **patrón recurrente** de un recordatorio, asociado a un tratamiento: una hora del día (`time`) y, opcionalmente, qué días de la semana aplica (`days_of_week`; `NULL` = todos los días). **No es una fila por cada toma.** Si un tratamiento indica "cada 8 horas" (`treatment.frequency`), se crean hasta 3 `reminder` (uno por horario del día: 08:00, 16:00, 00:00), no uno por cada toma individual. Las tomas puntuales se modelan en `dose` (ver abajo), que sí es una fila por toma real y se genera a partir de estos `reminder` mientras el tratamiento esté vigente (`treatment.start_date` / `end_date`).

| Campo | Tipo | Descripción |
|---|---|---|
| id | UUID | Identificador único |
| treatment_id | FK → treatment.id | Tratamiento asociado |
| time | TIME | Hora del día en que corresponde la toma |
| days_of_week | VARCHAR[] (nullable) | Días en que aplica; `NULL` = todos los días. Excluyente con `interval_days` |
| interval_days | INTEGER (nullable) | Se repite cada N días (≥ 1; la API admite hasta 365) contando desde `start_date`. `NULL` = sin intervalo |
| start_date | DATE (nullable) | Día desde el que se cuenta `interval_days` (ese día incluido). Existe si y solo si hay `interval_days` |
| message | VARCHAR | Texto del recordatorio |
| active | BOOLEAN | Si el recordatorio sigue generando tomas |
| created_at | TIMESTAMP | Fecha de alta del registro |
| updated_at | TIMESTAMP | Fecha de última modificación del registro |
| deleted_at | TIMESTAMP (nullable) | Fecha de eliminación lógica (soft delete). NULL si el registro está activo |

### Tabla: `dose`

Cada fila es **una toma real**, generada a partir de un `reminder` para una fecha concreta (ej. "el `reminder` de las 08:00 generó la toma del 15/10 a las 08:00"). Acá sí corresponde una fila por toma: es lo que permite llevar el historial de adherencia (RF-08, RF-09, RN-05).

| Campo | Tipo | Descripción |
|---|---|---|
| id | UUID | Identificador único |
| reminder_id | FK → reminder.id | Recordatorio (patrón recurrente) que generó la toma |
| scheduled_at | TIMESTAMP | Momento en que debía tomarse |
| confirmed_at | TIMESTAMP (nullable) | Momento real de confirmación |
| status | ENUM | `PENDING` / `CONFIRMED` / `SKIPPED` |
| created_at | TIMESTAMP | Fecha de alta del registro |
| updated_at | TIMESTAMP | Fecha de última modificación del registro |
| deleted_at | TIMESTAMP (nullable) | Fecha de eliminación lógica (soft delete). NULL si el registro está activo |

### Tabla: `notification`

> **Nota de diseño:** la notificación está asociada al usuario destinatario y, opcionalmente, al recordatorio que la originó, con un flag de lectura (`read`) en vez de un estado de envío separado. También guarda la toma que la originó (`dose_id`, única junto con `user_id`), para no duplicar el aviso de una misma toma a un mismo destinatario.

| Campo | Tipo | Descripción |
|---|---|---|
| id | UUID | Identificador único |
| user_id | FK → user.id | Usuario destinatario de la notificación |
| reminder_id | FK → reminder.id (nullable) | Recordatorio que originó la notificación, si aplica |
| dose_id | FK → dose.id (nullable, único junto con user_id) | Toma que originó la notificación: una notificación como máximo por toma y destinatario. NULL en las anteriores |
| message | VARCHAR | Texto de la notificación |
| read | BOOLEAN | Si el usuario ya la leyó |
| sent_at | TIMESTAMP | Momento de envío de la notificación |
| created_at | TIMESTAMP | Fecha de alta del registro |
| updated_at | TIMESTAMP | Fecha de última modificación del registro |
| deleted_at | TIMESTAMP (nullable) | Fecha de eliminación lógica (soft delete). NULL si el registro está activo |

### Tabla: `caregiver_link`

Vínculo aceptado entre un tutor/responsable y los pacientes que gestiona. Un usuario `CAREGIVER` puede estar vinculado a uno o varios usuarios `PATIENT`. Un vínculo nuevo se crea solo cuando el tutor acepta una [solicitud](#tabla-caregiver_request).

> **Nota de diseño (corregido tras la devolución del profesor):** esta tabla no tiene identidad propia más allá del par (`caregiver_id`, `patient_id`): es una tabla de vínculo pura entre dos usuarios. Por eso no lleva un `id` surrogado aparte, la clave primaria es la propia combinación de ambas claves foráneas.

| Campo | Tipo | Descripción |
|---|---|---|
| caregiver_id | FK → user.id (PK compuesta) | Usuario con rol `CAREGIVER` |
| patient_id | FK → user.id (PK compuesta) | Usuario con rol `PATIENT` gestionado |
| created_at | TIMESTAMP | Fecha de alta del registro |
| updated_at | TIMESTAMP | Fecha de última modificación del registro |
| deleted_at | TIMESTAMP (nullable) | Fecha de eliminación lógica (soft delete). NULL si el vínculo está activo |

### Tabla: `caregiver_request`

Solicitud de vínculo que un paciente le manda a un tutor. No da acceso a ningún dato: el acceso sale solo de `caregiver_link`.

> **Nota de diseño:** va en una tabla aparte de `caregiver_link` para que una solicitud sin aceptar nunca pueda leerse como un vínculo. La clave primaria es el par (`caregiver_id`, `patient_id`), así que hay una sola fila por par, que se reutiliza en cada nuevo envío y no guarda historial.

| Campo | Tipo | Descripción |
|---|---|---|
| caregiver_id | FK → user.id (PK compuesta) | Tutor que recibe la solicitud (`CAREGIVER`) |
| patient_id | FK → user.id (PK compuesta) | Paciente que la envía (`PATIENT`) |
| status | VARCHAR(20) | `PENDING` / `ACCEPTED` / `REJECTED` (restringido con `CHECK`) |
| requested_at | TIMESTAMP | Fecha del último envío |
| responded_at | TIMESTAMP (nullable) | Fecha en que el tutor aceptó o rechazó. NULL si está pendiente |
| created_at | TIMESTAMP | Fecha de alta del registro |
| updated_at | TIMESTAMP | Fecha de última modificación del registro |
| deleted_at | TIMESTAMP (nullable) | Fecha de eliminación lógica (cancelación, corte del vínculo o baja de cuenta). NULL si está vigente |

Además de la clave primaria y las claves foráneas: el `CHECK` `caregiver_request_distinct_users_check` impide que `caregiver_id` y `patient_id` sean el mismo usuario, y el índice `caregiver_request_patient_id_idx` sobre `patient_id` cubre las búsquedas por paciente.

### Tabla: `medical_appointment`

> **Nota de diseño:** módulo agregado durante el análisis; en ese momento estaba fuera del alcance funcional original y hoy es el requerimiento RF-12. Cita médica entre un paciente y un médico; ambos son `user`, diferenciados por `role`. No hay hora de fin: toda cita dura 30 minutos fijos y un médico no puede tener dos superpuestas (lo valida la aplicación, no la base).

| Campo | Tipo | Descripción |
|---|---|---|
| id | UUID | Identificador único |
| patient_id | FK → user.id | Paciente de la cita |
| doctor_id | FK → user.id | Médico de la cita |
| date_time | TIMESTAMP | Fecha y hora de la cita |
| reason | VARCHAR | Motivo de la cita |
| status | VARCHAR | Estado de la cita: `PENDING` / `CONFIRMED` / `CANCELLED` (restringido con `CHECK`). Nace `CONFIRMED` si la agenda el paciente y `PENDING` si la agenda el médico; el paciente puede dejarlo en cualquier valor y el médico solo en `CANCELLED` |
| created_at | TIMESTAMP | Fecha de alta del registro |
| updated_at | TIMESTAMP | Fecha de última modificación del registro |
| deleted_at | TIMESTAMP (nullable) | Fecha de eliminación lógica (soft delete). NULL si el registro está activo |

### Tabla: `medical_history`

> **Nota de diseño:** módulo agregado durante el análisis; en ese momento estaba fuera del alcance funcional original y hoy es el requerimiento RF-13. Historial médico de un paciente (diagnósticos y observaciones a lo largo del tiempo).

| Campo | Tipo | Descripción |
|---|---|---|
| id | UUID | Identificador único |
| patient_id | FK → user.id | Paciente al que pertenece el registro |
| author_id | FK → user.id (nullable) | Usuario que cargó la entrada, tomado del token; sin `ON DELETE`. NULL en las entradas anteriores a este campo |
| diagnosis | VARCHAR | Diagnóstico principal |
| notes | TEXT (nullable) | Observaciones adicionales de quien carga la entrada (paciente o médico) |
| record_date | TIMESTAMP | Fecha del registro del historial |
| created_at | TIMESTAMP | Fecha de alta del registro |
| updated_at | TIMESTAMP | Fecha de última modificación del registro |
| deleted_at | TIMESTAMP (nullable) | Fecha de eliminación lógica (soft delete). NULL si el registro está activo |

### Tabla: `refresh_token`

> **Nota de diseño:** sesión renovable. Es un registro técnico de seguridad, sin baja lógica: se revoca (`revoked_at`) y los vencidos se borran con un job diario. Guarda solo el hash del token (ver [punto 7 de cambios de esquema](#cambios-de-esquema-sobre-una-base-ya-creada)).

| Campo | Tipo | Descripción |
|---|---|---|
| id | UUID | Identificador único |
| user_id | FK → user.id | Usuario dueño de la sesión |
| token_hash | VARCHAR(64) (único) | SHA-256 en hexadecimal del refresh token; nunca el token |
| expires_at | TIMESTAMPTZ | Vencimiento (48 h desde la emisión por defecto) |
| created_at | TIMESTAMPTZ | Fecha de emisión |
| revoked_at | TIMESTAMPTZ (nullable) | Cuándo se rotó, se cerró con logout, se revocó por reuso o por la baja de la cuenta (`POST /users/me/deactivate` revoca todos los del usuario). NULL si sigue vigente |
| replaced_by | FK → refresh_token.id (nullable) | Token que lo reemplazó al rotar. NULL si se cerró con logout o se revocó por reuso o por la baja de la cuenta |

---

## Base de datos

El motor de base de datos es PostgreSQL, hosteado en [Neon](../README.md#tecnologías). El esquema (`database/schema.sql`) se genera a partir del [diccionario de datos](#diccionario-de-datos) y puede aplicarse sobre una instancia de Neon por dos vías:

- **SQL Editor de Neon:** el contenido de `database/schema.sql` se copia y ejecuta directamente desde la consola web del proyecto, sin requerir herramientas adicionales.
- **`psql` local:** utilizando el connection string del proyecto, definido como variable `DATABASE_URL` en un archivo `database/.env.local` no versionado, el esquema se aplica con:
  ```bash
  set -a && source database/.env.local && set +a
  psql "$DATABASE_URL" -f database/schema.sql
  ```
  El valor de `DATABASE_URL` debe declararse entre comillas, ya que el parámetro `channel_binding` de la cadena de conexión de Neon incluye un `&` que, sin comillas, bash interpreta como operador de segundo plano.

## Zona horaria e índice único de dosis
La zona horaria que define "hoy" y la hora del job diario se configura con `medtracker.timezone` (variable `MEDTRACKER_TIMEZONE`, por defecto `America/Argentina/Buenos_Aires`). Para que la generación sea idempotente también a nivel base, `database/schema.sql` incluye el índice único `dose_reminder_scheduled_key`; en una base ya creada hay que aplicarlo a mano:

```sql
-- Antes: si devuelve filas, hay dosis duplicadas que depurar o el índice falla
SELECT reminder_id, scheduled_at, count(*) FROM dose GROUP BY 1, 2 HAVING count(*) > 1;

CREATE UNIQUE INDEX dose_reminder_scheduled_key ON dose (reminder_id, scheduled_at);
```

## Cambios de esquema sobre una base ya creada

`database/schema.sql` crea todo desde cero. Si la base se creó con una versión anterior del esquema, hay que aplicar a mano estos cambios (en el SQL Editor de Neon o con `psql`). Cada uno ya está reflejado en `schema.sql`.

**1. Valores de enum en mayúsculas.** Los enums Java (`User.Role`, `Dose.DoseStatus`) usan nombres en mayúsculas, así que los valores de `user_role` y `dose_status` en Postgres deben coincidir exactamente. Las versiones anteriores del esquema los definían en minúsculas. `RENAME VALUE` actualiza también las filas y los defaults existentes:

```sql
ALTER TYPE user_role RENAME VALUE 'patient' TO 'PATIENT';
ALTER TYPE user_role RENAME VALUE 'caregiver' TO 'CAREGIVER';
ALTER TYPE user_role RENAME VALUE 'doctor' TO 'DOCTOR';
ALTER TYPE dose_status RENAME VALUE 'pending' TO 'PENDING';
ALTER TYPE dose_status RENAME VALUE 'confirmed' TO 'CONFIRMED';
ALTER TYPE dose_status RENAME VALUE 'skipped' TO 'SKIPPED';
```

**2. Índice único parcial de recordatorios (RN-07).** Requiere PostgreSQL 15 o superior (`NULLS NOT DISTINCT`). Impide dos recordatorios vigentes del mismo tratamiento con la misma hora y los mismos días; los eliminados lógicamente no cuentan.

```sql
-- Antes: si devuelve filas, hay recordatorios duplicados que depurar o el índice falla
SELECT treatment_id, time, days_of_week, count(*) FROM reminder
WHERE deleted_at IS NULL GROUP BY 1, 2, 3 HAVING count(*) > 1;

CREATE UNIQUE INDEX reminder_treatment_time_days_key
    ON reminder (treatment_id, time, days_of_week) NULLS NOT DISTINCT
    WHERE deleted_at IS NULL;
```

**3. Índice único de dosis.** `dose_reminder_scheduled_key` sobre `dose (reminder_id, scheduled_at)` hace idempotente la generación de dosis (job de medianoche, arranque de la aplicación y alta de recordatorios). Su SQL y el chequeo previo están en la sección [Zona horaria e índice único de dosis](#zona-horaria-e-índice-único-de-dosis).

**4. Emails en minúsculas.** El backend normaliza el email (`trim` + minúsculas) al registrar y al iniciar sesión, por lo que las cuentas guardadas con mayúsculas dejarían de poder entrar. Primero, detectar cuentas que ya difieren solo en mayúsculas (si devuelve filas, resolverlas a mano antes del `UPDATE`, porque el `UNIQUE` de `email` haría fallar la normalización):

```sql
SELECT lower(trim(email)) AS email_normalizado, count(*) AS cuentas, array_agg(id) AS ids
FROM "user"
GROUP BY lower(trim(email))
HAVING count(*) > 1;
```

Recién sin resultados, normalizar las existentes:

```sql
UPDATE "user" SET email = lower(trim(email)) WHERE email <> lower(trim(email));
```

**5. Hora de inicio/fin del tratamiento.** `treatment` suma dos columnas `TIME`, `start_time` y `end_time`, ambas **nullable y sin `DEFAULT`**, por lo que los tratamientos existentes siguen funcionando exactamente igual (sin restricción de hora) hasta que se les cargue un valor. Si están cargadas, el primer día del tratamiento (`start_date`) no se generan tomas anteriores a `start_time` y el último día (`end_date`) no se generan tomas posteriores a `end_time`; la hora de los propios campos `start_date`/`end_date` se ignora. Si el tratamiento empieza y termina el mismo día, la API rechaza con 400 un `end_time` anterior a `start_time`. El script está también en `database/migration-treatment-start-end-time.sql`:

```sql
ALTER TABLE treatment ADD COLUMN start_time TIME;
ALTER TABLE treatment ADD COLUMN end_time TIME;
```

La reversión está en `database/rollback-treatment-start-end-time.sql` y aborta si algún tratamiento tiene cargada `start_time` o `end_time`, porque revertir las perdería; primero se vuelve a la versión anterior de la aplicación y después se corre el rollback.

**6. Recordatorios cada N días.** `reminder` suma `interval_days INTEGER` y `start_date DATE`, ambas **nullable y sin `DEFAULT`**: los recordatorios existentes quedan con las dos en `NULL` y se comportan igual que antes. Se agregan tres `CHECK` (`interval_days >= 1`; `interval_days` y `days_of_week` excluyentes; `start_date` existe si y solo si hay `interval_days`) y se reemplaza el índice único de RN-07 para que incluya `interval_days` y `start_date`. Todo va en una transacción, en `database/migration-reminder-interval-days.sql`; la reversión está en `database/rollback-reminder-interval-days.sql` y aborta si ya hay recordatorios con intervalo, porque revertir los perdería. La versión anterior de la aplicación sigue funcionando sobre la base migrada (Hibernate en `validate` ignora las columnas de más), así que se migra primero y se despliega después.

**7. Sesión renovable (refresh token).** Tabla nueva `refresh_token` (id, `user_id`, `token_hash`, `expires_at`, `created_at`, `revoked_at`, `replaced_by`): solo guarda el hash SHA-256 del token, que es opaco y aleatorio (256 bits), y nunca el token. Es un cambio aditivo en una transacción, en `database/migration-refresh-token.sql`; la reversión está en `database/rollback-refresh-token.sql` (borra la tabla: las sesiones activas tendrán que volver a iniciar sesión cuando venza su access token). Como la tabla es nueva y `ddl-auto=validate` la exige, **hay que migrar antes de desplegar** esta versión; la versión anterior sigue funcionando sobre la base migrada.

- **Cómo funciona.** `POST /auth/login` devuelve además `refreshToken` y `refreshExpiresIn` (segundos). `POST /auth/refresh` con `{refreshToken}` revoca ese token y devuelve un par nuevo (access + refresh con otra ventana completa): la sesión se cierra tras 48 h sin uso. `POST /auth/logout` revoca el token enviado. Detalle de códigos en la [tabla de endpoints](api.md#endpoints-de-consulta-edición-y-procesos).
- **Reuso.** Presentar un refresh token ya rotado se toma como robo: se revocan todos los refresh tokens del usuario (en todos sus dispositivos) y se responde 401. Por eso el cliente debe hacer un solo refresh a la vez; dos simultáneos con el mismo token hacen que uno gane y el otro cierre la sesión. Un token cerrado con logout o revocado por la baja, en cambio, responde 401 sin cerrar las demás sesiones.
- **Revalidación.** Un refresh con un token vigente lee el usuario de la base: si fue dado de baja sin que se revocara ese token (por ejemplo, a mano en la base) responde 401 y se revocan sus tokens. La [baja por la API](flujos-especiales.md#baja-de-la-propia-cuenta) ya los revoca, así que ahí el 401 es el de un token revocado. El rol del access token nuevo sale de la base, no del token viejo.
- **Variables.** `JWT_REFRESH_EXPIRATION_MINUTES` (por defecto 2880 = 48 h) y `JWT_EXPIRATION_MINUTES` (access, por defecto 1440 = 24 h). **El access token sigue en 24 h por defecto.** El frontend ya renueva la sesión cuando recibe un 401, así que se puede bajar con `JWT_EXPIRATION_MINUTES=60`, sin cambios de código. El filtro revalida el access token contra la base en cada pedido, pero solo la existencia y la baja del usuario: un usuario dado de baja pierde el acceso de inmediato (401). El rol que trae el token no se actualiza hasta emitir otro, aunque el único chequeo que decide con él es el alta de medicamentos (los demás leen el rol de la base). La app cambia de modo cuando recibe el usuario nuevo: al renovar la sesión o al volver a iniciarla.
- **Rate limit.** Tras 5 refresh inválidos desde una IP, `POST /auth/refresh` responde 429 durante 15 minutos, con el mismo contador en memoria del login. Cuentan un token desconocido y uno ya revocado: rotado, cerrado con logout, revocado por la baja o por la revocación total tras un reuso. Un token vencido que no estaba revocado no cuenta (mientras la limpieza no lo haya borrado: después es desconocido).
- **Limpieza.** Un job diario (03:30, zona `medtracker.timezone`) borra los refresh tokens vencidos hace más de 7 días; los revocados se conservan hasta entonces para poder detectar el reuso. Reusar un token cerrado con logout responde 401 sin cerrar las demás sesiones: solo un token ya rotado dispara la revocación total.

**8. Notificación por toma (`dose_id`).** `notification` suma `dose_id UUID REFERENCES dose(id)`, **nullable y sin `DEFAULT`**, y un índice único sobre esa columna: las notificaciones existentes quedan con `dose_id` en `NULL` (el índice único admite varias filas con `NULL`) y a partir de ahora hay una notificación como máximo por toma. Es un cambio aditivo en una transacción, en `database/migration-notification-dose-id.sql`:

```sql
ALTER TABLE notification ADD COLUMN dose_id UUID REFERENCES dose(id);
CREATE UNIQUE INDEX notification_dose_id_key ON notification (dose_id);
```

La reversión está en `database/rollback-notification-dose-id.sql` y aborta si ya hay notificaciones con `dose_id`, porque revertir las perdería. Como la entidad la mapea y `ddl-auto=validate` la exige, **hay que migrar antes de desplegar** esta versión; la versión anterior sigue funcionando sobre la base migrada (no usa la columna y Hibernate en `validate` ignora las columnas de más). El índice único sobre `dose_id` fue reemplazado después por el del punto 13.

**9. Pedido de médico y matrícula.** `user` suma seis columnas, todas **nullable y sin `DEFAULT`**: `doctor_specialty`, `doctor_license_type`, `doctor_license_number`, `doctor_license_province`, `doctor_request_status` y `doctor_requested_at`. Se agregan cuatro `CHECK` (`user_doctor_license_type_check`, `user_doctor_request_status_check`, `user_doctor_request_complete_check` y `user_doctor_license_province_check`) y el índice único parcial `user_doctor_license_approved_key`, que requiere PostgreSQL 15 o superior (`NULLS NOT DISTINCT`). Es un cambio aditivo en una transacción, en `database/migration-doctor-request.sql`; la reversión está en `database/rollback-doctor-request.sql` y aborta si ya hay datos cargados en esas columnas, porque revertir los perdería. Para revertir, primero se vuelve a la versión anterior de la aplicación y después se corre el rollback. Como la entidad las mapea y `ddl-auto=validate` las exige, **hay que migrar antes de desplegar** esta versión; la versión anterior sigue funcionando sobre la base migrada (Hibernate en `validate` ignora las columnas de más).

**10. Solicitudes de vínculo.** Tabla nueva `caregiver_request` (ver el [diccionario de datos](#tabla-caregiver_request)): clave primaria (`caregiver_id`, `patient_id`), las dos con FK a `user`, y un `CHECK` sobre `status`. `caregiver_link` no cambia y los vínculos existentes se conservan como aceptados. Es un cambio aditivo en una transacción, en `database/migration-caregiver-request.sql`; la reversión está en `database/rollback-caregiver-request.sql` y aborta si hay solicitudes pendientes (`status` `PENDING` y `deleted_at` nulo); si no las hay, borra la tabla: se pierden las solicitudes aceptadas, rechazadas y canceladas, pero no los vínculos. Para revertir, primero se vuelve a la versión anterior de la aplicación y después se corre el rollback. Como la entidad la mapea y `ddl-auto=validate` la exige, **hay que migrar antes de desplegar** esta versión; la versión anterior sigue funcionando sobre la base migrada. **Riesgo al desplegar y al revertir:** una instancia con la versión anterior sobre la misma base vuelve a exponer `POST /caregiver-links/register` y permite vincular sin el consentimiento del tutor. Por eso, al desplegar se apagan las instancias viejas antes de habilitar las nuevas; y antes de revertir la aplicación hay que considerar que ese riesgo vuelve mientras corra la versión anterior, y que los vínculos creados así se conservan.

**11. Motivo del rechazo.** `user` suma `doctor_request_rejection_reason VARCHAR(255)`, **nullable y sin `DEFAULT`**, y el `CHECK` `user_doctor_rejection_reason_check`. Es un cambio aditivo en una transacción, en `database/migration-doctor-rejection-reason.sql`. Orden de despliegue: **(1)** migrar, antes de desplegar (`ddl-auto=validate` exige la columna); **(2)** desplegar esta versión; **(3)** recién entonces cargar el primer motivo. La versión anterior funciona sobre la base migrada solo mientras no haya motivos: no los limpia al reenviar el pedido y ese reenvío violaría el `CHECK`. La reversión está en `database/rollback-doctor-rejection-reason.sql` y aborta si hay algún motivo cargado; primero se vuelve a la versión anterior de la aplicación. Hay que correrla antes que `rollback-doctor-request.sql`.

**12. Autor del historial médico.** `medical_history` suma `author_id UUID REFERENCES "user"(id)`, **nullable y sin `DEFAULT`**, sin `ON DELETE` y sin índice: las entradas existentes quedan sin autor y no se rellenan. Es un cambio aditivo en una transacción, en `database/migration-medical-history-author.sql`. La reversión está en `database/rollback-medical-history-author.sql` y aborta si hay alguna entrada con autor, porque revertir lo perdería; primero se vuelve a la versión anterior de la aplicación y después se corre el rollback. Como la entidad la mapea y `ddl-auto=validate` la exige, **hay que migrar antes de desplegar** esta versión; la versión anterior sigue funcionando sobre la base migrada (Hibernate en `validate` ignora las columnas de más). Si el rollback aborta, se puede respaldar `id` y `author_id` fuera del repositorio, poner `author_id` en `NULL` y volver a correrlo, o dejar la columna. La migración y el rollback pueden bloquear también la tabla `user` mientras duran, así que conviene correrlos con poco tráfico.

**13. Notificación por toma y destinatario.** El índice único de `notification` pasa de `(dose_id)` a `(dose_id, user_id)`, para avisar también a los tutores: se crea `notification_dose_user_key` y se elimina `notification_dose_id_key`. **No es puramente aditiva** (elimina una restricción) y no es idempotente: si el índice nuevo ya existe o falta el viejo, aborta. Va en una transacción que bloquea la tabla `notification` (si no consigue el bloqueo en 5 segundos, falla sin cambiar nada), en `database/migration-notification-dose-user-unique.sql`:

```sql
CREATE UNIQUE INDEX notification_dose_user_key ON notification (dose_id, user_id);
DROP INDEX notification_dose_id_key;
```

Orden de despliegue: **se migra primero y se despliega después**. La versión nueva sobre la base sin migrar arranca igual, pero falla al insertar la segunda notificación de una toma. Si la reserva del tutor entra primero (por ejemplo, paciente sin token o con error transitorio), el afectado puede ser el paciente, que queda sin aviso. Antes de desplegar, verificar que exista el índice `notification_dose_user_key`. La versión anterior funciona sobre la base migrada (Hibernate en `validate` no mira índices), pero si de una toma solo quedó la notificación del tutor, no avisaría al paciente. La reversión está en `database/rollback-notification-dose-user-unique.sql` y en este contexto reemplaza a `rollback-notification-dose-id.sql` (ese script viejo ya no sirve sobre una base migrada): vuelve al índice único sobre `dose_id` y conserva la columna. El script `rollback-notification-dose-user-unique.sql` **aborta** si alguna toma tiene notificaciones de más de un destinatario (no borra datos); en ese caso la salida es conservar el índice nuevo (la versión vieja de la aplicación funciona con él). Primero se vuelve a la versión anterior de la aplicación y después se corre el rollback.

**14. Aviso de la decisión sobre el pedido de médico.** `user` suma `doctor_request_notified_status VARCHAR(20)` y `doctor_request_notified_for TIMESTAMP`, nullable; la primera solo admite `APPROVED` o `REJECTED` (`CHECK` `user_doctor_request_notified_status_check`). Es un cambio aditivo en una transacción que bloquea `user` (si no consigue el bloqueo en 5 segundos, falla sin cambiar nada) y no es idempotente, en `database/migration-doctor-request-notified.sql`. En la misma transacción marca como ya avisados todos los pedidos `APPROVED` y `REJECTED`, y aborta si alguno queda sin marcar.

Orden de despliegue:

1. Migrar (la entidad mapea las columnas y `ddl-auto=validate` las exige). Desde acá usar el bloque d nuevo de [Alta de médicos](flujos-especiales.md#alta-de-médicos).
2. Desplegar con `medtracker.push.doctor-request.enabled=false`.
3. Revisar los pendientes, que se van a avisar al encender:

```sql
SELECT doctor_request_status, count(*)
  FROM "user"
 WHERE deleted_at IS NULL
   AND ((doctor_request_status = 'APPROVED' AND role = 'DOCTOR')
     OR (doctor_request_status = 'REJECTED' AND role = 'PATIENT'))
   AND (doctor_request_notified_status IS DISTINCT FROM doctor_request_status
     OR doctor_request_notified_for IS DISTINCT FROM doctor_requested_at)
 GROUP BY doctor_request_status;
```

4. Encender.

La reversión está en `database/rollback-doctor-request-notified.sql`: primero se vuelve a la versión anterior de la aplicación y del bloque d de [Alta de médicos](flujos-especiales.md#alta-de-médicos), y después se corre. Se pierde qué decisiones se avisaron. Antes de correr `rollback-doctor-request.sql` conviene correr este, o las dos columnas quedan sin uso.

---

