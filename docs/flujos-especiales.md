# Flujos especiales

Volver al [README](../README.md).

## Solicitudes de vínculo tutor-paciente

Un vínculo entre un tutor y un paciente nace de una solicitud: el paciente busca al tutor y se la manda, y el tutor la acepta o la rechaza. Una solicitud no es un vínculo: mientras no se acepte no da acceso a ningún dato. Las solicitudes se guardan en `caregiver_request` y los vínculos aceptados en `caregiver_link` (RF-14, CU-12).

**Contrato.** Todos exigen `Authorization: Bearer <token>`. El usuario propio sale siempre del token; la ruta o el body nombran solo a la otra persona.

| Método y ruta | Quién | Body | Éxito | Errores |
|---|---|---|---|---|
| `POST /caregiver-requests/caregiver-search` | `PATIENT` | `{email}` | 200, lista de 0 o 1 `{id, name}` | 400, 403, 415, 429 |
| `POST /caregiver-requests` | `PATIENT` | `{caregiverId}` | 201 con `{caregiverId, patientId, status, requestedAt}` | 400, 403, 409, 415, 429 |
| `GET /caregiver-requests/incoming` | `CAREGIVER` | — | 200, lista de `{patientId, patientName, requestedAt}` | 403 |
| `GET /caregiver-requests/outgoing` | `PATIENT` | — | 200, lista de `{caregiverId, caregiverName, status, requestedAt, respondedAt}` | 403 |
| `PUT /caregiver-requests/{patientId}/accept` | `CAREGIVER` | — | 200 con el vínculo | 400, 403, 404, 409 |
| `PUT /caregiver-requests/{patientId}/reject` | `CAREGIVER` | — | 204 | 400, 403, 404 |
| `DELETE /caregiver-requests/{caregiverId}` | `PATIENT` | — | 204 | 400, 403, 404 |

- **403:** el rol del usuario no es el de la columna "Quién".
- **404:** no hay una solicitud pendiente entre el usuario del token y la persona de la ruta.

**Orden de los errores.** Responde el primero que corresponda:

- Búsqueda y envío: 401, 415 (el `Content-Type` no es JSON), 400 del cuerpo, 403 de rol, 429 y, solo en el envío, 400 de cuidador inválido y 409.
- Aceptar, rechazar y cancelar: 401, 400 (el id de la ruta no es un UUID), 403, 404 y, solo en aceptar, 409.

**Búsqueda del tutor.** Es por email exacto: el valor se normaliza igual que en el registro (sin espacios en los extremos y en minúsculas) y no hay búsqueda parcial ni por nombre. Devuelve como mucho un resultado, con `id` y `name`, y solo si es un `CAREGIVER` vigente. Un email que no existe y uno de un usuario que no es tutor vigente reciben la misma respuesta: 200 con lista vacía.

**Envío.** Solo un `PATIENT` puede enviar y solo un `CAREGIVER` vigente puede ser tutor. Un destinatario que no cumple (inexistente, dado de baja o con otro rol) responde 400 con un único mensaje para todos los casos. Responde 409 si ya hay una solicitud `PENDING` con ese tutor (una sola por par) o si ya hay un vínculo activo con él.

**Estados.** Una solicitud está `PENDING`, `ACCEPTED` o `REJECTED`. Hay una sola fila por par tutor-paciente, que se reutiliza:

- Después de un `REJECTED`, un nuevo envío vuelve la misma fila a `PENDING`, sin tiempo de espera.
- Cortar el vínculo da de baja la solicitud `PENDING` que hubiera entre los dos. Para volver a vincularse, el paciente envía de nuevo y el tutor tiene que aceptar (salvo el cruce descrito en las limitaciones).
- El paciente puede cancelar su solicitud mientras está `PENDING` (baja lógica), y después puede volver a enviarla.
- Al volver a `PENDING`, la fila toma la fecha del nuevo envío en `requested_at` y queda sin `responded_at` ni baja lógica.
- Las solicitudes no vencen, y no hay aviso al tutor de una solicitud nueva.

**Respuesta del tutor.** Al aceptar se vuelve a comprobar que los dos sigan vigentes y con su rol (`PATIENT` y `CAREGIVER`). Si el tutor está dado de baja responde 401 (su token ya no autentica) y si su rol en la base ya no es `CAREGIVER`, 403. Si la solicitud sigue `PENDING` y el que no está disponible es el paciente (dado de baja o con otro rol) responde 409. Una solicitud que ya se dio de baja, por la baja de la cuenta o por la aprobación del paciente como médico (bloque b del [alta de médicos](#alta-de-médicos)), responde antes 404. Si se cumple, la solicitud queda `ACCEPTED` y se crea el vínculo en `caregiver_link`, o se reactiva si estaba dado de baja; el cuerpo de la respuesta es el vínculo (`caregiverId`, `patientId`, `createdAt`, `updatedAt`). Al rechazar queda `REJECTED` y no se crea ningún vínculo. En los dos casos se registra la fecha en `responded_at`.

**Listados.** El tutor ve solo las solicitudes recibidas que están `PENDING`; cada una trae `{patientId, patientName, requestedAt}`. El paciente ve las que envió que están `PENDING` o `REJECTED`; cada una trae `{caregiverId, caregiverName, status, requestedAt, respondedAt}`, con `respondedAt` en `null` si está `PENDING`. Las aceptadas se ven como vínculos (`GET /caregiver-links`) y las canceladas no aparecen. Ninguno de los dos listados incluye emails.

**Sin acceso antes de aceptar.** Con una solicitud pendiente o rechazada, `GET /users/{id}` sigue respondiendo 404 para la otra persona, no aparece en `GET /users` y el tutor no accede a ningún dato del paciente.

**Cortar el vínculo.** Cualquiera de los dos, en cualquier momento, con `DELETE /caregiver-links/{caregiverId}/{patientId}`. En la misma transacción, y antes que el vínculo, se da de baja la solicitud `PENDING` de ese par, si la hay.

**Límite de intentos.** Por usuario: 5 envíos y 10 búsquedas cada 15 minutos, con claves separadas. Usa el mismo limitador en memoria que el login y responde 429, con un mensaje que no habla de contraseñas ni de intentos fallidos. Cuenta todo pedido de un `PATIENT` que pasó el chequeo de rol y llegó a la lógica del service, termine en 200, 201, 400 o 409. No cuentan los que terminan en 401, en 403 o en el 400 de un cuerpo mal formado.

**Vínculos anteriores.** Los vínculos creados antes de este cambio se conservan como aceptados y no tienen una solicitud asociada.

**Cambio de contrato para el frontend:**

- `POST /caregiver-links/register` se elimina: un paciente ya no puede crear un vínculo sin la aceptación del tutor.
- Para vincular a un tutor, el paciente lo busca por su email completo (`POST /caregiver-requests/caregiver-search`) y le manda la solicitud con el `id` que devuelve (`POST /caregiver-requests`).
- La app tiene una pantalla del paciente para buscar, enviar, ver el estado y cancelar, y una del tutor para ver las recibidas y aceptarlas o rechazarlas.
- Los listados de vínculos (`GET /caregiver-links...`) y la baja (`DELETE /caregiver-links/{caregiverId}/{patientId}`) no cambian.

**Limitaciones conocidas de las solicitudes.**

- No hay tiempo de espera ni bloqueo tras un rechazo: un paciente puede volver a enviar enseguida, sujeto solo al límite de envíos.
- Los límites viven en memoria: se pierden al reiniciar la aplicación y no se comparten entre varias instancias.
- Se guarda una sola solicitud por par, sin historial de envíos, rechazos ni cancelaciones anteriores.
- La baja de una cuenta procesa primero las solicitudes y después los vínculos: si una aceptación ya está en curso, la espera y da de baja también el vínculo que creó. Un envío simultáneo con la baja puede dejar una solicitud (y, si además se acepta mientras la baja sigue en curso, un vínculo) de un usuario dado de baja; el vínculo no da acceso.
- Un envío ya en curso que no vio el vínculo puede reabrir la solicitud si durante ese mismo envío ocurren la aceptación y el corte. Queda una `PENDING` sin acceso, que el tutor puede aceptar y el paciente puede cancelar.

## Baja de la propia cuenta

`POST /users/me/deactivate` da de baja la cuenta del usuario autenticado. Es una baja lógica y **la API no permite revertirla**.

**Contrato.** Exige `Authorization: Bearer <token>`. Body `{"password": "..."}` con la contraseña actual: obligatoria, no en blanco y de hasta 128 caracteres. El usuario sale siempre del token, nunca de un id que mande el cliente. Éxito: 204 sin body.

**Errores.**

| Status | `message` | Cuándo |
|---|---|---|
| 400 | El cuerpo de la solicitud no es válido | Falta el body o el JSON es ilegible |
| 400 | Campos inválidos: password | `password` falta, está en blanco o supera los 128 caracteres |
| 401 | Se requiere un token de autenticación válido | Sin token, con uno inválido o con uno de un usuario ya dado de baja |
| 401 | Sesión inválida o vencida. Iniciá sesión de nuevo | El usuario dejó de estar vigente después de autenticarse (por ejemplo, dos bajas simultáneas) |
| 403 | La contraseña actual no es correcta | La contraseña no coincide. No es 401: la sesión sigue vigente |
| 403 | Los médicos no pueden darse de baja desde la aplicación | El usuario es `DOCTOR` (según la base, no según el token) |
| 415 | Tipo de contenido no soportado | El `Content-Type` no es JSON |
| 429 | Demasiados intentos fallidos. Probá de nuevo más tarde | Bloqueo por intentos fallidos |

Después de las validaciones del token y del body, el orden es: usuario vigente, rol, límite de intentos y contraseña.

**Límite de intentos.** Tras 5 contraseñas incorrectas se bloquea 15 minutos, por usuario y por IP, y mientras dure responde 429 aunque la contraseña sea correcta. Usa los mismos valores, el mismo mensaje y el mismo contador en memoria que el login, pero con claves propias: los fallos de la baja no bloquean el login ni al revés. Una baja exitosa limpia solo el contador del usuario, no el de la IP.

El contador no es atómico: pedidos paralelos pueden superar los 5 intentos antes de que se registre el bloqueo (igual que en el login). Como usa claves propias, el presupuesto de intentos de la baja es aparte del del login.

**Qué se cierra.** Todo en una sola transacción:

- El usuario queda dado de baja (`user.deleted_at`) y sin `fcmToken`.
- Se revocan todos sus refresh tokens.
- Se dan de baja sus vínculos cuidador-paciente, como cuidador y como paciente.
- Se dan de baja sus [solicitudes de vínculo](#solicitudes-de-vínculo-tutor-paciente), como emisor o como receptor, en cualquier estado.
- Se **cancelan** todas sus citas no canceladas (y no eliminadas), **también las de fechas pasadas**: la cita no tiene un estado "realizada". No se eliminan: la otra persona las ve como `CANCELLED` y el estado anterior no se conserva.

El access token deja de servir de inmediato (401), porque el filtro JWT comprueba en cada pedido que el usuario siga vigente; el refresh y el login también responden 401.

**Qué se conserva.** Los tratamientos, recordatorios, tomas, notificaciones, el historial médico, el nombre y el email no se modifican. El email **sigue ocupado**: registrarse otra vez con él responde 409 "El email ya está registrado". Como la baja es lógica y no toca el historial, el nombre de un autor dado de baja sigue visible en las entradas que escribió.

**Médicos.** No pueden usar este endpoint (403), tampoco el paciente que pasó a ser médico por la aprobación de su pedido: la baja de un médico no está contemplada. El alta la aprueba un operador (ver [Alta de médicos](#alta-de-médicos)) y la API no ofrece forma de darlos de baja.

**Efectos en los demás accesos.** Valen para cualquier usuario con `user.deleted_at` no nulo:

- Un vínculo con el cuidador **o** con el paciente dado de baja cuenta como "sin vínculo" en las dos direcciones: no da acceso a datos ni al perfil, no aparece en `GET /users` y no figura en los listados de vínculos por cuidador o por paciente.
- Un médico pierde el acceso al historial médico, al perfil reducido y a los listados de citas de un paciente dado de baja, y el paciente deja de ver el perfil y los listados de citas de un médico dado de baja. La cita en sí sigue visible para quien participa, con `GET /medical-appointments` y `GET /medical-appointments/{id}`.
- `PUT /medical-appointments/{id}/status` sobre una cita con el paciente o el médico dados de baja solo admite `CANCELLED`; otro estado responde 409 "La otra persona de la cita ya no está activa; la cita solo se puede cancelar". Este chequeo es el último, después del 404, del 409 "La cita ya fue cancelada" y del 403 del médico; como la baja cancela las citas, lo normal es recibir el 409 de cita cancelada.
- `PUT /users/me/fcm-token` de un usuario ya dado de baja responde 401: lo rechaza el filtro JWT. El token nuevo se guarda con un `UPDATE` condicional, y solo si la baja sucede entre la autenticación y el guardado no se escribe y responde 404. Si el token enviado es igual al ya guardado, ese `UPDATE` no se ejecuta: una baja concurrente en esa ventana (mínima) no se detecta, se responde 204 y el token se les quita igual a los otros usuarios que lo tuvieran.

**Cambio de contrato para el frontend:** hay un endpoint nuevo, y la app tiene una pantalla de baja que pide la contraseña como confirmación. Tras el 204 cierra la sesión local (borra sus tokens). El 403 por contraseña incorrecta **no** es una sesión vencida (a diferencia de un 401): la app no refresca ni cierra la sesión, solo avisa y deja reintentar. También puede responder 429.

**Limitaciones conocidas de la baja de cuenta.**

- Es irreversible desde la API: no hay reactivación.
- El email no se libera.
- Las citas canceladas por la baja, incluidas las de fechas pasadas, siguen visibles como `CANCELLED`; el estado que tenían no se conserva.
- El límite de intentos vive en memoria: se pierde al reiniciar la aplicación.
- La IP es la de la conexión: detrás de un proxy sin cabeceras reenviadas, todos los clientes compartirían la clave de IP (igual que en el login).
- La aceptación de una solicitud ya en curso queda cubierta: la baja procesa las solicitudes antes que los vínculos, la espera y da de baja el vínculo que creó.
- Un alta de cita, de solicitud de vínculo, de tratamiento o de recordatorio simultánea con la baja, o un pedido propio que ya pasó el filtro JWT, puede dejar filas de un usuario dado de baja. Los filtros de arriba niegan el acceso por vínculo y por cita, pero una cita creada así seguiría figurando como no cancelada.
- Un login o un refresh simultáneo con la baja podría dejar un refresh token sin revocar. Es inutilizable, porque el refresh y el filtro JWT comprueban la baja.
- Un push que ya estaba en envío al momento de la baja puede llegar al dispositivo; en Android, FCM puede entregarlo más tarde a un dispositivo desconectado mientras dure el TTL con el que se envió.
- Cinco contraseñas erróneas desde una IP, de cualquier cuenta de paciente o cuidador y cada una a menos de 15 minutos de la anterior, bloquean durante 15 minutos la baja de todos los usuarios que comparten esa IP.
- Un refresh con un token revocado por la baja cuenta como intento sospechoso en el límite por IP de `POST /auth/refresh` (con 5, esa IP recibe 429 durante 15 minutos).
- Un logout simultáneo con la baja puede provocar un deadlock en la base: una de las dos operaciones falla con 500. Si falla la baja, se revierte completa y se puede reintentar.
- No hay registro de auditoría de la baja más allá de `user.deleted_at`.
- `GET /caregiver-links` y `GET /caregiver-links/{caregiverId}/{patientId}` miran la baja del vínculo y no la de los usuarios. La baja por la API da de baja los vínculos, así que esto solo se vería con una fila que quedara activa por un alta simultánea con la baja o con una baja hecha a mano en la base.
- Una baja hecha a mano en la base (poniendo solo `user.deleted_at`) no cancela citas ni da de baja vínculos o solicitudes.

## Alta de médicos

El auto-registro (`POST /users/register`) no permite el rol `DOCTOR`: si no, cualquiera podría registrarse como médico y la RN-09 perdería sentido. Quien quiere ser médico se registra como `PATIENT`, envía su especialidad y su matrícula, y sigue siendo paciente hasta que un operador las verifica y aprueba el pedido. El rol `DOCTOR` significa médico aprobado (los dados de alta antes de este cambio lo son por su rol, aunque no tengan matrícula cargada). El pedido no cambia ninguna regla de autorización existente.

**1. El pedido.** `PUT /users/me/doctor-request`, con `Authorization: Bearer <token>`. Solo texto, sin archivos adjuntos.

```json
{
  "specialty": "Especialidad de ejemplo",
  "licenseType": "PROVINCIAL",
  "licenseNumber": "PRUEBA-0001",
  "licenseProvince": "Córdoba"
}
```

Éxito: 204 sin body. El usuario sale siempre del token; un `id`, `role`, `status` o `requestedAt` en el body se ignoran.

| Campo | Regla |
|---|---|
| `specialty` | Obligatoria. Se recorta; de 1 a 100 caracteres, con al menos una letra. No admite caracteres de control, de formato (ancho cero, bidireccionales), separadores de línea o párrafo ni espacios distintos del común |
| `licenseType` | Obligatorio: el texto `NATIONAL` o `PROVINCIAL` (un número no se acepta) |
| `licenseNumber` | Obligatorio. Se recorta; de 1 a 20 caracteres entre letras `A-Z` o `a-z`, dígitos y guion, con al menos un dígito del 1 al 9 y sin guiones al principio, al final o seguidos. Se guarda en mayúsculas. Es un supuesto: el formato real de las matrículas está **sin verificar** |
| `licenseProvince` | Con `PROVINCIAL`, obligatoria: una de las 24 jurisdicciones (las 23 provincias y la Ciudad Autónoma de Buenos Aires), sin importar mayúsculas ni tildes; se guarda el nombre canónico. Con `NATIONAL`, debe faltar o estar vacía (solo espacios cuenta como vacía) |

Los largos máximos del DTO (`specialty` ≤ 100, `licenseNumber` ≤ 20, `licenseProvince` ≤ 100) se miden sobre el valor enviado, antes de recortar: un valor que solo entra después de recortar se rechaza.

| Status | `message` | Cuándo |
|---|---|---|
| 400 | El cuerpo de la solicitud no es válido | Falta el body, el JSON está mal formado o `licenseType` es desconocido o no es un texto |
| 400 | Campos inválidos: … | Un campo falta o no cumple su regla. Las validaciones del DTO nombran todos los campos que fallan; las del service, solo el primero, en este orden: `specialty`, `licenseType`, `licenseNumber`, `licenseProvince` |
| 401 | Se requiere un token de autenticación válido | Sin token, con uno inválido o con uno de un usuario dado de baja |
| 401 | Sesión inválida o vencida. Iniciá sesión de nuevo | El usuario dejó de estar vigente después de autenticarse |
| 403 | Solo un paciente puede pedir ser médico | El usuario es `CAREGIVER` o `DOCTOR` (según la base, no según el token) |
| 409 | No se pudo guardar el pedido. Probá de nuevo | El guardado no afectó ninguna fila y el usuario sigue siendo un paciente vigente (caso defensivo: el rol o el estado del usuario cambió justo durante el guardado) |
| 415 | Tipo de contenido no soportado | El `Content-Type` no es JSON |
| 429 | Demasiados intentos fallidos. Probá de nuevo más tarde | Bloqueo por cantidad de envíos |

El orden es: token y validaciones del DTO, usuario vigente, rol, límite de envíos, validaciones del service y guardado. Por eso un usuario que no es paciente y manda un body que el DTO rechaza recibe 400 y no 403.

**Límite de envíos.** Tras 5 envíos aceptados de un usuario, cada uno a menos de 15 minutos del anterior, se bloquea 15 minutos y responde 429. Usa el mismo limitador que el login, con una clave propia por usuario (sin IP), por eso el mensaje dice "fallidos" aunque los envíos hayan sido válidos. Un body inválido no cuenta. El contador vive en memoria: se pierde al reiniciar la aplicación, no se comparte entre varias instancias y no es atómico (pedidos paralelos pueden superar los 5).

**2. Estados.** El pedido queda en `doctor_request_status` (`PENDING`, `APPROVED` o `REJECTED`) con su fecha en `doctor_requested_at`. Enviarlo lo deja `PENDING` con la fecha actual; reenviarlo mientras está `PENDING` pisa los datos y renueva la fecha; después de un `REJECTED`, un nuevo envío vuelve a `PENDING`.

**3. Verificación y aprobación.** Un operador (Agustin o MarEluneyGomez) verifica en el registro público que la matrícula sea válida, que esté a nombre de la persona (comparando con el nombre de la cuenta) y que la especialidad coincida. Si los datos coinciden, aprueba. Si la matrícula, el nombre o la especialidad no coinciden o dejan dudas, puede escribir a la persona al email con el que se registró para pedir una aclaración antes de decidir (aprobar o rechazar); no es un paso obligatorio de cada aprobación. Si quien pide tiene tratamientos activos (columna `active_treatments_count` de la bandeja), hay que resolverlos o hablar con la persona antes de aprobar. Al rechazar o revocar, el operador puede dejar un motivo, que la persona ve en `doctorRequest.rejectionReason`. No hay endpoint ni rol de administrador para esto (mejora futura). La decisión se puede avisar por push (ver [Aviso de la decisión sobre el pedido de médico](procesos-automaticos.md#aviso-de-la-decisión-sobre-el-pedido-de-médico); apagado por defecto). El SQL está en [`database/operator-queries.sql`](../database/operator-queries.sql):

- **a)** bandeja de pedidos pendientes, con la cantidad de otros usuarios vigentes (`same_license_count`) y de cuentas dadas de baja (`same_license_deleted_count`) que declararon la misma matrícula, los tratamientos activos de quien pide (`active_treatments_count`) y lo que aprobar le va a cancelar o dar de baja como paciente (`patient_appointments_count`, `caregiver_links_count` y `caregiver_requests_count`);
- **b)** aprobar, en una transacción: cambia el rol a `DOCTOR` y el estado a `APPROVED`, cancela todas sus citas `PENDING` y `CONFIRMED` como paciente (también las pasadas, porque una `CONFIRMED` da acceso al historial) y da de baja sus solicitudes y vínculos de tutor como paciente. Las filas de esos tres cambios tienen que coincidir con los tres contadores de la bandeja (si no, `ROLLBACK` antes del `COMMIT`). Termina con una consulta de verificación que debe devolver 0 citas, 0 vínculos y 0 solicitudes activas como paciente;
- **c)** rechazar: cambia el estado a `REJECTED` sin tocar el rol y guarda el motivo;
- **d)** cargar la matrícula de médicos que ya existían. No avisa por push: el mismo `UPDATE` completa `doctor_request_notified_status` y `doctor_request_notified_for` (los bloques b, c y e no necesitan tocarlas);
- **e)** revocar una aprobación, en una transacción: vuelve el rol a `PATIENT`, deja el pedido `REJECTED` (con motivo o sin él), revoca los refresh tokens y cancela las citas `PENDING` y `CONFIRMED` donde figura como médico. No borra los historiales que ya cargó. La matrícula queda libre, porque el índice solo cubre los `APPROVED`;
- **f)** consulta de solo lectura: médicos que todavía tienen citas `PENDING` o `CONFIRMED`, vínculos o solicitudes como paciente (ids y cantidades);
- **g)** limpiar eso en un médico con pedido `APPROVED`, en una transacción, con la misma comparación de filas y la misma verificación que el bloque b.

Se ejecuta un bloque a la vez, reemplazando antes los valores entre `< >` (no ejecutar el archivo completo). Los bloques c y d deben devolver exactamente una fila. Los bloques b, e y g son transacciones: se ejecutan en `psql`, en una sola sesión, revisando cada resultado antes del `COMMIT`. **No** se corren sentencia por sentencia en el SQL Editor de Neon: allí no hay transacción ni bloqueo y un error a mitad dejaría cambios sueltos. No hay que dejar la transacción abierta, porque bloquea el login y el refresh de esa persona (a los 120 segundos sin actividad el servidor corta la sesión). El primer `SELECT` de los tres y el último `UPDATE` de b y e deben devolver exactamente una fila. Si b o c no encuentran el pedido, cambió y hay que volver a mirar la bandeja (en b, con `ROLLBACK`). El motivo es texto libre: se duplican las comillas simples y admite hasta 255 caracteres. Lo lee la persona, así que no lleva datos de terceros ni notas internas, y no se carga ninguno hasta que esta versión esté desplegada. Las fechas usan la zona `America/Argentina/Buenos_Aires`: con otra `MEDTRACKER_TIMEZONE` hay que cambiarla en los bloques.

**Matrículas repetidas.** El índice único parcial `user_doctor_license_approved_key` cubre solo los pedidos `APPROVED` de usuarios no dados de baja, y compara tipo, número en forma canónica (mayúsculas, solo letras y dígitos, sin ceros iniciales: `012-345` y `12345` son la misma) y provincia en minúsculas. Dos pedidos `PENDING` con la misma matrícula se aceptan: el operador lo ve en el contador de la bandeja, y la segunda aprobación falla por el índice. Dar de baja a un médico (a mano, porque la API no lo permite) libera su matrícula. El índice distingue tildes: por la API la provincia se guarda siempre con su nombre canónico, pero en el bloque d hay que escribirla así a mano ("Córdoba", no "Cordoba"), porque la base no valida la lista de provincias ni el formato del número.

**Qué cambia para el médico aprobado.** Cada usuario tiene un solo rol, así que deja de usar la aplicación como paciente. Al aprobar se cancelan sus citas `PENDING` y `CONFIRMED` como paciente y se dan de baja sus solicitudes y vínculos de tutor como paciente. Conserva el resto (tratamientos incluidos), pero el job de generación de dosis, la omisión automática y el push dejan de procesarlo: sus tomas `PENDING` quedan como están. Crear o editar un recordatorio, reabrir un tratamiento y `POST /doses/register` todavía pueden generar tomas para un médico; esas tomas no reciben push ni se omiten solas. Además, no se le pueden crear tratamientos, citas ni historial como paciente (400 de usuario con otro rol), tampoco puede buscar tutores ni enviarles solicitudes de vínculo (403), no puede dar de alta medicamentos (403) y no puede darse de baja con `POST /users/me/deactivate` (403; la baja de un médico no está contemplada).

**Cuándo se ve el rol nuevo.** El rol viaja dentro del JWT, y `POST /auth/refresh` lo vuelve a leer de la base. Con el token anterior a la aprobación, el único chequeo que decide con el rol del token es el alta de medicamentos (`MedicationService`), así que un médico recién aprobado todavía puede crear medicamentos hasta que lo renueve. El frontend renueva la sesión cuando recibe un 401 y también cuando detecta un cambio de rol al volver a leer el usuario (`AuthContext.reloadUser`, que corre al restaurar la sesión y al volver la app a primer plano): para ver el modo médico no hace falta cerrar sesión.

**Alta manual (solo casos especiales).** Para un médico que no puede pasar por el pedido. Si ya tiene cuenta como paciente y nunca envió un pedido, se le cambia el rol:

```sql
UPDATE "user" SET role = 'DOCTOR' WHERE email = 'medico@example.com' AND deleted_at IS NULL AND role = 'PATIENT' AND doctor_request_status IS NULL RETURNING id;
```

Debe devolver exactamente una fila; si devuelve cero, el usuario no existe, no es paciente o ya tiene un pedido.

Este camino solo cambia el rol: no cancela citas ni da de baja solicitudes o vínculos de tutor (eso lo hace el bloque b). Usarlo solo si la cuenta no tiene ninguno como paciente ni tratamientos activos; antes del `UPDATE`, los cuatro números de esta consulta deben ser 0 (si hay tratamientos activos, resolverlos antes):

```sql
SELECT (SELECT count(*) FROM medical_appointment WHERE patient_id = u.id AND deleted_at IS NULL AND status IN ('PENDING', 'CONFIRMED')) AS citas,
       (SELECT count(*) FROM caregiver_link WHERE patient_id = u.id AND deleted_at IS NULL) AS vinculos,
       (SELECT count(*) FROM caregiver_request WHERE patient_id = u.id AND deleted_at IS NULL) AS solicitudes,
       (SELECT count(*) FROM treatment WHERE user_id = u.id AND deleted_at IS NULL AND completed = false) AS tratamientos
  FROM "user" u WHERE u.email = 'medico@example.com';
```

No hay que promover así a quien tiene un pedido `PENDING` (se aprueba con el bloque b) ni `REJECTED` (tiene que reenviarlo): el bloque b exige `PATIENT` y `PENDING`, y el d exige que no haya pedido, así que quedaría como médico sin matrícula publicada.

Si no tiene cuenta, se inserta directamente (sin credenciales reales en el repositorio). Generá un hash BCrypt de la contraseña (cualquiera de los dos comandos pide la contraseña sin dejarla en el historial) y usalo en el `INSERT`. Spring acepta los prefijos `$2a$`, `$2b$` e `$2y$`. En los dos casos, la matrícula se carga después con el bloque d.

```bash
htpasswd -nBC 10 "" | tr -d ':\n'
# o, con Python y el paquete bcrypt:
python -c "import bcrypt, getpass; print(bcrypt.hashpw(getpass.getpass().encode(), bcrypt.gensalt(10)).decode())"
```

```sql
INSERT INTO "user" (name, email, password_hash, role)
VALUES ('Dra. Ejemplo', 'medico@example.com', '<hash BCrypt generado>', 'DOCTOR');
```

Para auditar los médicos existentes: `SELECT id, name, email, created_at, doctor_request_status FROM "user" WHERE role = 'DOCTOR' AND deleted_at IS NULL ORDER BY created_at;` (los que tienen `doctor_request_status` en `NULL` todavía no tienen la matrícula cargada).

**Qué se publica.** `GET /users?role=DOCTOR`, los demás listados de `GET /users` y el perfil reducido de `GET /users/{id}` incluyen `specialty`, `licenseType`, `licenseNumber` y `licenseProvince`, con valor solo para un médico con pedido `APPROVED`; en cualquier otro caso van en `null`. Los médicos que ya existían quedan así hasta que un operador cargue su matrícula con el bloque d. El estado, la fecha y el motivo del rechazo solo los ve su dueño, dentro de `doctorRequest` en su propio usuario (`GET /users/{id}` propio, login y refresh); `doctorRequest` es `null` si nunca hizo un pedido. No existe `GET /users/me`.

**Cambio de contrato para el frontend:**

- Hay un endpoint nuevo, `PUT /users/me/doctor-request`, que usa la pantalla "Quiero ser médico".
- Antes de enviar, la pantalla avisa que ser médico implica dejar de usar la aplicación como paciente.
- Tras la aprobación no hace falta cerrar sesión: la app renueva la sesión al detectar el cambio de rol (`AuthContext.reloadUser`).
- El propio usuario trae `doctorRequest`, con `status`, `specialty`, `licenseType`, `licenseNumber`, `licenseProvince`, `requestedAt` y `rejectionReason` (el motivo cargado por el operador; `null` si el estado no es `REJECTED` o no se cargó ninguno).
- Los listados de usuarios y de médicos y el perfil reducido traen cuatro campos nuevos; agregar campos no rompe al frontend actual.
- Al aprobar a alguien como médico, sus solicitudes de vínculo pendientes se dan de baja: si el tutor intenta aceptar una que tenía en pantalla, recibe 404 y no 409.
- Quien elige "Médico" al registrarse carga su matrícula en el mismo formulario: la app crea la cuenta como paciente y envía el pedido. La API sigue rechazando con 400 un registro con rol médico.
- Cuando el rol deja de ser paciente, la app cancela los avisos locales de tomas ya programados.
- La pantalla de citas del médico muestra solo las citas en las que figura como médico (`doctorId === user.id`): las que tuvo como paciente (las que estaban activas, ya `CANCELLED`) no aparecen.

**Limitaciones conocidas del alta de médicos.**

- No hay administrador.
- El aviso por push al aprobar, rechazar o revocar está apagado por defecto y exige un `fcm_token`; no queda en `GET /notifications`. Sin push, la persona lo ve cuando la app vuelve a leer su usuario.
- Quien fue aprobado antes de que el bloque b cancelara y diera de baja puede conservar citas, solicitudes y vínculos como paciente. Se detecta con la consulta f de [`database/operator-queries.sql`](../database/operator-queries.sql) y, si el pedido está `APPROVED`, se limpia con el bloque g.
- Un alta a nombre de la persona (cita, vínculo o solicitud) simultánea con el bloque b, entre sus sentencias o alrededor del `COMMIT`, podría quedar activa. La verificación final solo ve lo ya guardado cuando se corre; conviene repasar después con la consulta f.
- Las consultas de acceso no miran el rol de quien figura como paciente: una cita o un vínculo que quede activo sigue dando acceso a sus datos aunque ya sea médico.
- La verificación de la matrícula es manual: la aplicación no la contrasta con ningún registro.
- El nombre de la cuenta lo escribe quien se registra, así que no prueba su identidad: la verificación depende del criterio del operador.
- Aprobar no toca los tratamientos activos: la bandeja los cuenta (`active_treatments_count`) y el operador tiene que resolverlos antes.
- Una aprobación se revoca a mano (bloque e); la revocación no borra los historiales que el médico ya cargó.
- El formato del número de matrícula está sin verificar.
- El límite de envíos vive en memoria.
- Un pedido `APPROVED` conserva en `doctor_requested_at` la fecha del pedido; no hay un campo con la fecha de aprobación. `doctor_request_notified_for` tampoco lo es: copia la fecha del pedido avisado.
- La baja de un médico no está contemplada: ni la app ni la API la ofrecen.
- Cualquier usuario autenticado ve el nombre, la especialidad y la matrícula de los médicos aprobados.
- Los tests usan repositorios mockeados: las migraciones, el SQL de operadores, el `UPDATE` del pedido y los filtros por rol de las consultas están sin verificar contra una base real.

