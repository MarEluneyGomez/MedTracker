# Procesos automáticos

Volver al [README](../README.md).

## Omisión automática de tomas (RN-04)

Un job (`DoseAutoSkipScheduler`) corre cada 5 minutos y pasa a `SKIPPED` las tomas `PENDING` cuyo `scheduledAt` es anterior a (ahora − 2 horas), con el mismo reloj y zona que el resto (`medtracker.timezone`). Es un `UPDATE` masivo y condicional: solo toca tomas vigentes de recordatorios, tratamientos y usuarios que no estén dados de baja y cuyo dueño es `PATIENT` (si alguien vuelve a ser paciente, el ciclo siguiente omite las que quedaron vencidas), no modifica `confirmedAt` (queda nulo, igual que una omisión manual) y no pisa una toma que otro pedido ya confirmó u omitió. Es idempotente. La primera ejecución ocurre pasado un intervalo desde el arranque de la app, no al arrancar. No confundir con la generación: esta no crea dosis de hoy con más de 5 minutos de retraso; el job omite las que ya existen con más de 120 minutos.

| Propiedad | Variable de entorno | Por defecto | Qué hace |
|---|---|---|---|
| `medtracker.dose.skip-after-minutes` | `MEDTRACKER_DOSE_SKIP_AFTER_MINUTES` | `120` | Ventana en minutos. Debe estar entre 1 y 525600 (un año): fuera de ese rango la app no arranca, aunque el job esté apagado. |
| `medtracker.dose.auto-skip.interval` | `MEDTRACKER_DOSE_AUTO_SKIP_INTERVAL` | `PT5M` | Intervalo entre ejecuciones, como duración ISO-8601. |
| `medtracker.dose.auto-skip.enabled` | `MEDTRACKER_DOSE_AUTO_SKIP_ENABLED` | `true` | Con `false` el job no se registra. |

- **Primera ejecución sobre datos existentes:** no hay límite inferior de fecha, así que el primer ciclo marca `SKIPPED` todas las tomas `PENDING` históricas ya vencidas. Tenerlo presente antes de desplegar contra una base con datos reales.
- **Pruebas contra una base compartida:** arrancar la app con `MEDTRACKER_DOSE_AUTO_SKIP_ENABLED=false` para que el job no modifique datos ajenos.
- **Varias instancias:** el job corre en cada instancia. El `UPDATE` es idempotente, pero no hay un bloqueo distribuido.
- **Base con suspensión por inactividad (por ejemplo Neon):** un job cada 5 minutos mantiene actividad en la base y puede impedir que el cómputo se suspenda. Si el consumo importa, subir `MEDTRACKER_DOSE_AUTO_SKIP_INTERVAL` o apagar el job en entornos de prueba.
- **Tomas con un `scheduledAt` ya vencido al crearse:** ni `POST /doses/register` (rechaza las anteriores a ahora - 5 minutos; ver [Reglas y errores de `POST /doses/register`](api.md#reglas-y-errores-de-post-dosesregister)) ni la generación automática las crean. Una toma creada dentro de ese margen se trata como cualquier otra: si no se confirma, el job la pasa a `SKIPPED` cuando se cumple la ventana de omisión (2 horas desde su horario, por defecto).
- **Cambio para el frontend:** `PUT /doses/{id}/confirm` ahora acepta una toma `SKIPPED` de hoy o ayer. Con el job activo, una toma `PENDING` anterior a ayer ya no se puede confirmar: el job la pasa a `SKIPPED` y, fuera de la ventana, el `confirm` da 409. Y deshacer una toma que sigue vencida no sirve: el job la vuelve a omitir (ver [`PUT /doses/{id}/undo`](api.md#endpoints-de-consulta-edición-y-procesos)).

## Push de recordatorios (RF-06, CU-05)

Un job (`DosePushScheduler`) envía un push al paciente dueño del tratamiento y a cada tutor (`CAREGIVER`) con vínculo vigente con ese paciente (nunca a médicos) cuando una toma sigue `PENDING` pasada una demora desde su horario. Si la toma ya fue confirmada u omitida, no se envía nada. **El job está apagado por defecto.**

| Propiedad | Variable de entorno | Por defecto | Qué hace |
|---|---|---|---|
| `medtracker.push.enabled` | `MEDTRACKER_PUSH_ENABLED` | `false` | Con `true` se registra el job; sin la propiedad o con `false` no existe. |
| `medtracker.push.interval` | `MEDTRACKER_PUSH_INTERVAL` | `PT1M` | Intervalo entre ejecuciones, como duración ISO-8601. |
| `medtracker.push.delay-minutes` | `MEDTRACKER_PUSH_DELAY_MINUTES` | `15` | Minutos después del horario de la toma en que se manda el push (0 = a la hora de la toma). Debe ser mayor o igual que 0 y menor que `medtracker.dose.skip-after-minutes`. |
| `medtracker.push.catch-up-minutes` | `MEDTRACKER_PUSH_CATCH_UP_MINUTES` | `30` | Ventana de recuperación, mínimo 1: no se mandan pushes de tomas más viejas que demora + ventana (por ejemplo, tras una caída o al encender el job). |
| `medtracker.push.allowed-user-ids` | `MEDTRACKER_PUSH_ALLOWED_USER_IDS` | vacío | Lista de UUID separados por coma que limita el envío a esos usuarios; vacío = todos. El aviso al paciente exige que el paciente esté en la lista; el aviso al tutor exige que estén el paciente **y** el tutor. Pensado para pruebas contra una base compartida. |
| `medtracker.push.provider` | `MEDTRACKER_PUSH_PROVIDER` | `log` | Cliente de envío: `log` (simulado, no entrega nada) o `fcm` (Firebase Cloud Messaging real). |
| `medtracker.push.fcm.credentials-json` | `MEDTRACKER_PUSH_FCM_CREDENTIALS_JSON` | vacío | Contenido del JSON de la cuenta de servicio. Tiene prioridad sobre el archivo. Solo con `provider=fcm`. |
| `medtracker.push.fcm.credentials-file` | `GOOGLE_APPLICATION_CREDENTIALS` | vacío | Ruta al archivo JSON de la cuenta de servicio. Solo con `provider=fcm`. |
| `medtracker.push.fcm.connect-timeout-ms` | `MEDTRACKER_PUSH_FCM_CONNECT_TIMEOUT_MS` | `5000` | Tiempo límite de conexión a FCM, en ms. Entre 1 y 60000. |
| `medtracker.push.fcm.read-timeout-ms` | `MEDTRACKER_PUSH_FCM_READ_TIMEOUT_MS` | `10000` | Tiempo límite de lectura de FCM, en ms. Entre 1 y 60000. |
| `spring.task.scheduling.pool.size` | `SPRING_TASK_SCHEDULING_POOL_SIZE` | `3` | Hilos de los jobs programados. |
| `spring.task.scheduling.shutdown.await-termination-period` | `SPRING_TASK_SCHEDULING_SHUTDOWN_PERIOD` | `30s` | Espera máxima, al apagar la app, a que termine el envío en curso (`await-termination=true`). |

> **PELIGRO: avisos reales.** Con `provider=fcm`, `enabled=true` y `allowed-user-ids` vacío se envían avisos REALES a todos los pacientes que tengan token y a los tutores vinculados que tengan token. Con `provider=log` y la lista vacía, las tomas se marcan como notificadas sin enviar nada. En pruebas, limitar siempre con `MEDTRACKER_PUSH_ALLOWED_USER_IDS`.

- **Arranque:** con una demora negativa o no menor que `skip-after-minutes` (si no, el auto-skip omitiría la toma antes del push), una ventana menor que 1 o un UUID inválido en `allowed-user-ids`, la app no arranca, aunque el job esté apagado. Un `provider` distinto de `log` y `fcm` también deja la app sin arrancar (no existe ningún cliente de envío para ese valor).
- **Cliente simulado (`provider=log`):** no se entrega nada al dispositivo. Si se enciende el job con este proveedor, se crean notificaciones sin que llegue ningún push.
- **Cliente FCM (`provider=fcm`), credenciales:** solo por variable de entorno, nunca en el repositorio: `MEDTRACKER_PUSH_FCM_CREDENTIALS_JSON` (contenido del JSON, tiene prioridad) o `GOOGLE_APPLICATION_CREDENTIALS` (ruta al archivo). Si no hay ninguna, la app no arranca, aunque `enabled=false`. Si hay ambas, se usa el contenido y se avisa con un `warn`. Tiene que ser una cuenta de servicio y el archivo no puede pesar más de 64 KB. Los mensajes de error no incluyen rutas ni contenido. La cuenta de servicio solo necesita el rol "Administrador de la API de Firebase Cloud Messaging". No pasar el JSON por línea de comandos.
- **Hilos de los jobs:** antes los jobs programados compartían un solo hilo, así que un envío lento retrasaba la omisión automática de tomas (RN-04). Ahora son 3 y, al apagar la app, se espera al envío en curso hasta 30 s.
- **Dos pasadas por ciclo:** primero se avisa a los pacientes y después a los tutores. Cada pasada procesa hasta 200, las más antiguas primero (tomas en la de pacientes, pares toma-tutor en la de tutores). Si falla la consulta de la pasada de tutores, se registra el error y se conservan los conteos de la de pacientes.
- **Tope por ciclo:** el tope de 45 segundos es común a las dos pasadas y se chequea antes de cada envío: pasado ese tiempo no se empieza ninguno nuevo (el envío en curso termina, con sus propios timeouts). Si corta, deja un `warn` sin datos de usuarios; lo que quedó sin procesar se reintenta en el ciclo siguiente mientras la toma siga `PENDING` dentro de la ventana.
- **Qué toma es elegible:** `PENDING`, vigente junto con su recordatorio (activo), su tratamiento (sin baja y no completado) y su paciente (sin baja y con rol `PATIENT`, tanto en la consulta como al releer); `scheduledAt` es anterior o igual a (ahora − demora) y posterior a (ahora − demora − ventana de recuperación), en la zona `medtracker.timezone`. Además, según el destinatario:
  - **Paciente:** tiene un `fcm_token` no vacío y todavía no tiene una `notification` de esa toma.
  - **Tutor:** tiene un vínculo activo con el paciente (`caregiver_link.deleted_at` nulo), no está dado de baja, tiene rol `CAREGIVER` y un `fcm_token` no vacío, y todavía no tiene una `notification` de esa toma. No se exige que el paciente tenga token. Un tutor vinculado después de que el paciente fue avisado recibe el aviso si la toma sigue `PENDING` dentro de la ventana.
- **Qué pasa con cada toma y destinatario:** se relee de la base la toma con su recordatorio, su tratamiento y su paciente (y, para el tutor, el vínculo y el tutor), y se verifica que sigan vigentes (el token que se usa es el releído, no el de la consulta); se reserva una `notification` del destinatario con `dose_id` (único junto con `user_id`: una por toma y destinatario, también entre varias instancias); se llama al proveedor fuera de toda transacción. Si se entrega, la `notification` queda. Si el token es inválido, se borra la reserva y se pone en `null` el `fcmToken` solo de ese destinatario (solo si sigue siendo el mismo token). Si hay un error transitorio, se borra solo la reserva de ese destinatario y el próximo ciclo reintenta mientras la toma siga dentro de la ventana. Con FCM, solo el código `UNREGISTERED` se trata como token inválido. Todo lo demás (argumento inválido, sender mismatch, cuota, servicio no disponible, error interno, error de autenticación, cualquier excepción) cuenta como error transitorio: se libera la reserva y no se borra el token, porque un error de configuración no debe borrar los tokens de todos los usuarios. En `GET /notifications`, la `notification` se guarda al reservar, antes del envío; puede quedar si la aplicación cae justo después, si falla su borrado tras un envío fallido, y con `provider=log` no se entrega nada al dispositivo. Un fallo con un destinatario no corta el procesamiento de los demás.
- **Garantía "como máximo una vez":** vale por destinatario. Si la app se cae entre la reserva y el envío, ese aviso se pierde; y si fallara el borrado de una reserva, ese destinatario queda con una `notification` sin entregar de esa toma y no se reintenta. Se prefiere no avisar a avisar dos veces.
- **Notificaciones eliminadas:** una notificación eliminada lógicamente (`deleted_at`) sigue contando como ya enviada, así que a ese destinatario no se le vuelve a avisar esa toma; hoy ningún endpoint elimina notificaciones.
- **Desvinculación:** al desvincular no se tocan las notificaciones existentes. En los avisos de medicación, al desvincularse, el ex tutor conserva en sus notificaciones el nombre del paciente, la fecha de envío y el `reminderId`, de modo que puede deducir cuándo y con qué frecuencia el paciente omitió tomas; no se guarda el texto del recordatorio ni el medicamento. Un paciente que pasa a médico (aprobación del alta) pierde sus vínculos, así que sus tutores dejan de recibir avisos.
- **Varios pacientes por tutor:** el tutor recibe un push por toma y por paciente vinculado, posiblemente a la misma hora.
- **Contenido del push al paciente:** título "Recordatorio de medicación", cuerpo genérico "Tenés una toma pendiente" y datos `type=DOSE_REMINDER` y `doseId`. El texto del recordatorio no viaja en el push (puede ser un dato de salud y se vería en la pantalla bloqueada): queda solo en la `notification`, que ve su dueño dentro de la app. Ese texto se guarda recortado; si el recordatorio no tiene mensaje se guarda el texto genérico, y se corta en 255 caracteres.
- **Contenido del push al tutor:** título "Aviso de medicación", cuerpo "A <nombre> le falta una toma" y datos `type=DOSE_REMINDER_CAREGIVER`, `doseId` y `patientId`. Nunca lleva el texto del recordatorio ni el medicamento. En el nombre del paciente los caracteres de control pasan a ser espacios, se quitan los de formato y los separadores de línea o párrafo, se unifican los espacios y se corta en 60 caracteres como máximo; si no queda ninguna letra ni número se usa "una persona que cuidás". La `notification` del tutor guarda ese mismo texto.
- **Vigencia (TTL) del push:** se calcula por toma, como (hora de la toma + `medtracker.dose.skip-after-minutes`) menos el momento del envío. Si ya no queda vigencia (TTL menor o igual a 0), la toma no se avisa (no se reserva ni se envía). Ese TTL es el que se manda a FCM.
- **Cliente simulado y `enabled`:** con `medtracker.push.provider=log` (cliente simulado, el valor por defecto) y `medtracker.push.enabled=true`, el job "envía" de mentira y conserva la `notification` de cada toma y destinatario. Esas tomas quedan consumidas y **no se reintentan** si después se cambia a `provider=fcm`: en un entorno real no se debe habilitar el job con `provider=log`. La propiedad `enabled` sigue en `false` por defecto.
- **Limitaciones conocidas del push:**
  - Un token mal formado se reintenta en cada ciclo mientras la toma esté en la ventana (acotado: con los valores por defecto, unos 30 intentos por toma y por destinatario).
  - Tras un timeout de lectura puede llegar un aviso duplicado a ese destinatario (FCM pudo haberlo aceptado).
  - Si el paciente confirma la toma sin conexión y el servidor todavía la ve `PENDING`, el tutor recibe una falsa alarma (con el push del propio paciente ya pasa lo mismo).
  - El paciente no puede desactivar el aviso al tutor.
  - El nombre del paciente puede verse en la pantalla bloqueada del tutor.
  - Un nombre con emojis compuestos puede verse como sus partes separadas.
  - Con muchos tutores y pacientes el ciclo hace más envíos secuenciales, y las tomas más nuevas pueden esperar al ciclo siguiente.
  - Si el envío a pacientes consume los 45 s del ciclo (FCM lento), los tutores no se procesan en ese ciclo: se reintenta en el siguiente mientras la toma siga `PENDING` en la ventana; si la ventana pasa, se pierde.
  - Una reserva ya hecha puede entregarse tras una desvinculación o una confirmación; con el dispositivo sin conexión, FCM puede entregarla hasta unos 105 minutos más tarde (TTL).
  - Un tutor sin sesión vigente conserva su `fcm_token` y sigue recibiendo avisos (comportamiento previo del cierre de sesión por vencimiento).
  - Un destinatario cuyo token falla siempre vuelve a ocupar cupo y tiempo en cada ciclo; un tutor con muchos pacientes recibe un push por toma, sin agrupar ni tope.
  - No se valida que demora + ventana de recuperación sea menor o igual que `skip-after-minutes` (los valores por defecto, 15 + 30 <= 120, cumplen).
  - Las credenciales no se validan contra Google al arrancar: un error de credenciales aparece como fallos transitorios en el log.
  - No activar el nivel DEBUG para `com.google` ni `com.google.firebase`.
  - Las credenciales en JSON pasan por el `Environment` de Spring; si algún día se agrega actuator, usar `show-values=never`.
  - No se hizo escaneo de CVEs de las dependencias.
  - Usa `setToken`, deprecado en firebase-admin 9.10.0 en favor de `setFid`; sigue funcionando.
- **Tomas cargadas con `POST /doses/register`:** reciben push igual que las generadas automáticamente, cuando pasa la demora, la toma sigue `PENDING` y está dentro de la ventana de recuperación.
- **Un solo token por usuario:** hay un único `fcm_token` por usuario. Si alguien tiene la sesión abierta en dos celulares y cierra sesión en uno, pierde el push hasta que el otro vuelva a mandar el token con `PUT /users/me/fcm-token`. Vale igual para pacientes y tutores.
- **Frontend:** en Android, la app registra el token de push con `PUT /users/me/fcm-token` para `PATIENT`, `CAREGIVER` y `DOCTOR` (en iOS no), pide el permiso de notificaciones y crea el canal de Android; el tutor, al tocar el aviso, navega al paciente usando `data.patientId` (el `data.type` es `DOSE_REMINDER_CAREGIVER`). El médico todavía no registra el token.
- **Operación:** se enciende con `MEDTRACKER_PUSH_ENABLED=true`. Para corridas locales o pruebas contra la base compartida, dejarlo apagado o limitarlo con `MEDTRACKER_PUSH_ALLOWED_USER_IDS`. El job consulta la base en cada intervalo y puede impedir que Neon se suspenda por inactividad.

## Aviso de la decisión sobre el pedido de médico

Un segundo job (`DoctorRequestPushScheduler`) avisa por push a la persona cuando su pedido de médico queda `APPROVED` o `REJECTED`. El operador decide por SQL, así que no hay gancho en la API: el job recorre `user`. **Está apagado por defecto** y es independiente de `medtracker.push.enabled`.

| Propiedad | Variable de entorno | Por defecto | Qué hace |
|---|---|---|---|
| `medtracker.push.doctor-request.enabled` | `MEDTRACKER_PUSH_DOCTOR_REQUEST_ENABLED` | `false` | Con `true` se registra el job; sin la propiedad o con `false` no existe. |
| `medtracker.push.doctor-request.interval` | `MEDTRACKER_PUSH_DOCTOR_REQUEST_INTERVAL` | `PT5M` | Intervalo entre ejecuciones, como duración ISO-8601. |

Usa además `medtracker.push.provider`, las propiedades de FCM y `medtracker.push.allowed-user-ids` (vacío = todos).

> **PELIGRO: avisos reales.** Con `provider=fcm`, el job encendido y `allowed-user-ids` vacío se envían avisos REALES. Con `provider=log` las decisiones quedan marcadas como avisadas sin entregar nada y no se reintentan al cambiar a `fcm`.

- **Qué se avisa:** el par (`doctor_request_status`, `doctor_requested_at`) distinto del par ya avisado (`doctor_request_notified_status`, `doctor_request_notified_for`). Así un reenvío vuelto a rechazar y una revocación se avisan sin que la API ni los bloques b, c y e de [Alta de médicos](flujos-especiales.md#alta-de-médicos) toquen las marcas. El bloque d las completa para no avisar.
- **A quién:** usuario no dado de baja, con `fcm_token` no vacío, y `APPROVED` con rol `DOCTOR` o `REJECTED` con rol `PATIENT` (se vuelve a verificar al reservar).
- **Contenido:** título "Tu pedido de médico". Aprobado: "Fue aprobado. Abrí la app para ver el modo médico." Rechazado o revocado: "Hay una decisión sobre tu pedido. Abrí la app para ver el detalle." Datos `type=DOCTOR_REQUEST` y `status` (`APPROVED` o `REJECTED`). Nunca lleva el motivo, el nombre, el email ni la matrícula. TTL de 24 horas.
- **Solo push:** no se guarda ninguna `notification`.
- **Reserva y reintento:** se marcan las columnas con un `UPDATE` condicional, se envía fuera de la transacción y, si no se entrega, se restauran las marcas y se reintenta en el ciclo siguiente, sin límite. Con token inválido además se limpia el `fcm_token`.
- **Topes:** hasta 200 usuarios por ciclo, los pedidos más viejos primero, y 45 segundos por ciclo.
- **Limitaciones conocidas:**
  - Quien no tiene token queda pendiente y recibe el aviso cuando lo registre, aunque haya pasado mucho tiempo.
  - Si la app cae entre la reserva y el envío, o falla la restauración, ese aviso se pierde.
  - Tras un timeout de lectura puede llegar un aviso duplicado.
  - Los envíos fallidos vuelven al frente de la cola. Con fallas sostenidas del envío (timeouts de 5 s de conexión y 10 s de lectura), unos pocos envíos pueden agotar el tope de 45 s del ciclo y los siguientes no se intentan mientras dure la falla. El reintento sin límite es una decisión aceptada.
  - El logout borra el `fcm_token`: quien cerró sesión recibe el aviso recién cuando vuelve a entrar y la app registra el token de nuevo.
  - La decisión puede cambiar entre la reserva y el envío: puede salir un aviso desactualizado, que el ciclo siguiente corrige.
  - La reserva, la restauración y la limpieza del token esperan el `FOR UPDATE` de un operador que tenga una transacción abierta.
  - Si la app se apaga entre la reserva y el envío, el aviso se pierde, y un ciclo puede superar la espera de apagado.
  - Un `Error` en el envío restaura las marcas pero corta el ciclo (igual que el job de tomas).
  - El job consulta la base en cada intervalo y puede impedir que Neon se suspenda por inactividad.
  - Las decisiones tomadas entre la migración y el encendido se avisan al encender.
  - Las consultas nuevas no se probaron contra una base real.

---

