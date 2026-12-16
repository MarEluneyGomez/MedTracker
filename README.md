# Sistema de Seguimiento de Medicación

Aplicación móvil orientada a facilitar la adherencia a tratamientos médicos mediante recordatorios programados, registro de tomas y seguimiento del cumplimiento a lo largo del tiempo.

> **Nota:** este documento describe el estado actual del proyecto: la API del backend, el modelo de datos, los requerimientos y los casos de uso. Las secciones marcadas como pendientes o "a confirmar" todavía no están resueltas.

---

## Tabla de contenidos

1. [Descripción general](#descripción-general)
2. [Integrantes](#integrantes)
3. [Entrega final](#entrega-final)
4. [Tecnologías](#tecnologías)
5. [Ejecución](#ejecución)
6. [Estructura del repositorio](#estructura-del-repositorio)
7. [Requerimientos](#requerimientos-funcionales)
8. [Reglas de negocio](#reglas-de-negocio)
9. [Diccionario de datos](#diccionario-de-datos)
10. [Base de datos](#base-de-datos)
11. [Casos de uso](#casos-de-uso)

---

## Descripción general

El sistema permite a un usuario (paciente) registrar los medicamentos que debe tomar, definir la frecuencia y horarios de administración, y recibir recordatorios: la app avisa con una notificación local a la hora de la toma y el backend envía un push de respaldo (FCM) unos 15 minutos después (por defecto; configurable con `medtracker.push.delay-minutes`) si la toma sigue pendiente; ese push de respaldo llega también a los tutores vinculados con el paciente. Cada toma puede ser confirmada o marcada como omitida, generando un historial que permite visualizar el nivel de adherencia al tratamiento a lo largo del tiempo.

**Objetivo principal:** reducir el olvido y abandono de tratamientos médicos mediante recordatorios automáticos y seguimiento del cumplimiento.

---

## Integrantes

Grupo 145.

| Nombre completo | GitHub |
|---|---|
| Martín Eluney Gómez Piñeiro | [@MarEluneyGomez](https://github.com/MarEluneyGomez) |
| Agustin Ezequiel Martinez | [@AgusMartinez96](https://github.com/AgusMartinez96) |

---

## Entrega final

| Material | Enlace |
|---|---|
| Informe final (PDF) | [Ver en el repositorio](docs/Informe_Final_MedTracker.pdf) o [en Google Drive](https://drive.google.com/file/d/1A82AgyHnjPu2n6PZ3VZFr-RZbRYGOoCu/view?usp=sharing) |
| Video de presentación | [Ver en YouTube](https://www.youtube.com/watch?v=knaGisiF6M4) |
| Sistema desplegado | Backend en Render, por HTTPS: [medtracker-ydtj.onrender.com](https://medtracker-ydtj.onrender.com). Base de datos en Neon (PostgreSQL administrado). La app se ejecuta como se describe en [Ejecución](#ejecución). |
| App para Android (APK) | [Descargar el APK final](https://expo.dev/artifacts/eas/GXH9PJ8Jr0bG-dMSkIVS06XszqLDWzxzjMLRYlpsB4I.apk). Funciona contra el backend en Render; antes de usarla conviene abrir la dirección de Render en el navegador, porque en el plan gratis se apaga tras 15 minutos sin uso. |

---

## Tecnologías

| Capa | Tecnología |
|---|---|
| Frontend / App móvil | React Native con Expo y TypeScript; se compila con EAS Build |
| Backend / API | Spring Boot (Java) |
| Base de datos | PostgreSQL (hosteado en Neon) |
| Despliegue del backend | Render, como servicio web con Docker ([`backend/Dockerfile`](backend/Dockerfile)) |
| Notificaciones push | Notificaciones locales en la app (primer aviso) y Firebase Cloud Messaging (FCM) desde el backend como respaldo, y para avisar la decisión sobre un pedido de médico (cliente real con `medtracker.push.provider=fcm`; por defecto `log`, simulado, y con los dos jobs apagados) |
| Autenticación | JWT propio, manejado en el backend (Spring Boot) |
| Control de versiones | Git / GitHub |
| Gestión de dependencias backend | Maven |

---

## Ejecución

Cada parte tiene su README con el detalle; este es el orden para levantar el sistema completo:

1. **Base de datos (PostgreSQL):** aplicar [`database/schema.sql`](database/schema.sql) (ver [Base de datos](#base-de-datos)). La conexión va en `database/.env.local`, a partir de [`database/.env.example`](database/.env.example).
2. **Backend (Java 21, Spring Boot):** definir las variables de entorno de [`backend/.env.example`](backend/.env.example) (como mínimo la base y `JWT_SECRET`) y correr `./mvnw spring-boot:run` desde `backend/`. Ver [`backend/README.md`](backend/README.md).
3. **App (Node.js, Expo):** copiar [`frontend/.env.example`](frontend/.env.example) a `frontend/.env.local` con la dirección del backend, instalar con `npm install` y levantar con `npx expo start --dev-client`, con el development build instalado en el celular. Ver [`frontend/README.md`](frontend/README.md).

**Backend desplegado en Render.** No hace falta levantar los pasos 1 y 2: la app puede usar el backend publicado, con `EXPO_PUBLIC_API_URL=https://medtracker-ydtj.onrender.com` en `frontend/.env.local`. Se despliega desde `main` con [`backend/Dockerfile`](backend/Dockerfile), y las credenciales (base, `JWT_SECRET`) se cargan solo en el panel de Render. Está en el plan gratis: se apaga tras 15 minutos sin pedidos, y el primero después puede tardar un par de minutos en despertarlo (mientras tanto, la app muestra "Sin conexión"). Antes de una demo conviene despertarlo abriendo la dirección en el navegador: una respuesta 401 significa que ya está andando. Mientras está apagado no corren los procesos automáticos, como el aviso push de respaldo y la omisión de tomas vencidas.

Las credenciales reales (base, JWT, Firebase) nunca se versionan: los `.env.local` y `google-services.json` están en `.gitignore`.

---

## Estructura del repositorio

```
MedTracker/
├── frontend/                  # App React Native (Expo + TypeScript)
│   ├── assets/                 # Íconos de la app y de las notificaciones, y su sonido
│   ├── src/
│   │   ├── screens/            # Pantallas
│   │   ├── components/         # Componentes reutilizables
│   │   ├── navigation/         # Navegación según la sesión y el rol
│   │   ├── context/            # Estado compartido (sesión del usuario y paciente que se está viendo)
│   │   ├── hooks/              # Hooks reutilizables
│   │   ├── services/           # Llamadas a la API, datos sin conexión, notificaciones y push
│   │   ├── types/              # Tipos de los datos que devuelve el backend
│   │   ├── theme/              # Paleta de colores y estilos de texto compartidos
│   │   └── utils/              # Fechas, dosis, frecuencia, horarios, tomas que vienen, citas, texto y calendario en español
│   ├── App.tsx                 # Componente raíz
│   ├── index.ts                # Punto de entrada
│   ├── app.json                # Configuración de Expo
│   ├── app.config.js           # Ubicación del google-services.json (no versionado)
│   ├── eas.json                # Perfiles de compilación con EAS Build
│   ├── .env.example            # Variables de entorno de la app (copiar a .env.local)
│   ├── .prettierrc             # Reglas de formato del código
│   ├── tsconfig.json
│   └── package.json
│
├── backend/                   # API Spring Boot
│   ├── src/
│   │   ├── main/
│   │   │   ├── java/com/medtracker/medtracker/
│   │   │   │   ├── controller/  # Endpoints REST
│   │   │   │   ├── service/     # Lógica de negocio
│   │   │   │   ├── repository/  # Acceso a datos (JPA)
│   │   │   │   ├── model/       # Entidades
│   │   │   │   ├── dto/         # Objetos de transferencia de datos
│   │   │   │   ├── security/    # Filtro y servicio JWT, y errores 401/403 en JSON
│   │   │   │   ├── validation/  # Validación propia: largo máximo en bytes UTF-8 (`@Utf8MaxBytes`)
│   │   │   │   └── config/      # Configuración: seguridad y hash de contraseñas, reloj, cliente FCM y manejo global de errores
│   │   │   └── resources/
│   │   │       └── application.properties
│   │   └── test/                # Tests
│   ├── .env.example             # Variables de entorno del backend, sin valores reales
│   ├── Dockerfile               # Imagen para desplegar el backend en Render
│   ├── .dockerignore            # Lo que no entra en la imagen (build, IDE y credenciales)
│   └── pom.xml
│
├── database/
│   ├── schema.sql              # DDL de tipos y tablas
│   ├── queries.sql             # DML de ejemplo
│   ├── operator-queries.sql    # SQL de operadores (alta de médicos)
│   ├── migration-*.sql         # Cambios de esquema sobre una base ya creada
│   ├── rollback-*.sql          # Reversión de cada migración
│   ├── er-diagram.md           # Diagrama de entidad-relación en notación de Chen
│   ├── diagrama-er/            # Vista general y un diagrama por área (SVG editables con draw.io)
│   └── .env.example            # Cadena de conexión para psql (copiar a .env.local)
│
├── docs/
│   ├── modulos.md               # Listado de módulos funcionales y prioridad
│   ├── arquitectura.md          # Arquitectura, stack y justificación técnica
│   └── Informe_Final_MedTracker.pdf # Informe final del proyecto
│
├── .vscode/
│   └── settings.json           # Formateo automático al guardar (Prettier)
│
└── README.md
```

### Módulos del backend

Cada módulo tiene su capa completa: `model` (entidad JPA) → `repository` (JPA repository) → `service` → `controller` (REST) → `dto`. Los errores de negocio se responden con 400 (datos inválidos o rol incorrecto), 401 (credenciales o sesión inválidas), 403 (el rol o el usuario no tiene permiso), 404 (recurso inexistente), 409 (duplicados o estados que no admiten el cambio) o 429 (demasiados intentos).

> **Autenticación y autorización:** `POST /auth/login` valida las credenciales (CU-02) y emite un JWT (HS256, 24 h por defecto, configurable con `JWT_EXPIRATION_MINUTES`; el secreto sale de `JWT_SECRET`). Todos los endpoints exigen `Authorization: Bearer <token>`, salvo `POST /auth/login`, `POST /auth/refresh`, `POST /auth/logout` y `POST /users/register`; sin token, con uno inválido o con uno de un usuario dado de baja o inexistente responde 401. Además, cada recurso se autoriza por dueño con el usuario del token, nunca con un id que mande el cliente (ver [Autorización por dueño](#autorización-por-dueño-rn-01-rn-09)). Para frenar fuerza bruta, tras 5 intentos fallidos el login se bloquea 15 minutos (por email y por IP) y responde 429. La sesión es renovable con un refresh token (48 h por defecto, `JWT_REFRESH_EXPIRATION_MINUTES`): `POST /auth/refresh` y `POST /auth/logout` son públicos y se identifican con ese token (ver [Cambios de esquema, punto 7](#cambios-de-esquema-sobre-una-base-ya-creada)). El access token sigue en 24 h por defecto. El frontend ya renueva la sesión cuando recibe un 401, así que se puede bajar con `JWT_EXPIRATION_MINUTES=60`, sin cambios de código.

| Módulo | Descripción | Endpoint REST |
|---|---|---|
| `Auth` | Inicio de sesión (CU-02) | `/auth` |
| `User` | Usuarios (pacientes, tutores y médicos) | `/users` |
| `Medication` | Catálogo de medicamentos | `/medications` |
| `Treatment` | Tratamiento (medicamento + dosis + frecuencia por usuario) | `/treatments` |
| `Reminder` | Patrón recurrente de recordatorio asociado a un tratamiento | `/reminders` |
| `Dose` | Toma real generada a partir de un recordatorio | `/doses` |
| `Notification` | Notificación enviada a un usuario por el push de respaldo del backend (una por toma y destinatario) | `/notifications` |
| `CaregiverLink` | Vínculo aceptado entre un tutor y sus pacientes | `/caregiver-links` |
| `CaregiverRequest` | Solicitud de vínculo que un paciente le manda a un tutor, y su respuesta | `/caregiver-requests` |
| `MedicalAppointment` | Cita médica entre paciente y médico | `/medical-appointments` |
| `MedicalHistory` | Historial médico de un paciente | `/medical-histories` |

#### Endpoints de consulta, edición y procesos

| Método y ruta | Descripción |
|---|---|
| `POST /auth/login` | Body `{email, password}`. 200 con el JWT (`accessToken`, `tokenType`, `expiresIn`), el usuario y el refresh token (`refreshToken`, `refreshExpiresIn` en segundos), 401 si las credenciales son inválidas (mismo mensaje para email inexistente), 429 si está bloqueado por intentos fallidos. |
| `POST /auth/refresh` | Público. Body `{refreshToken}`. 200 con la misma forma que el login: un access token nuevo y un refresh token nuevo (el recibido queda revocado: cada uso lo rota y le da otra ventana de 48 h). El usuario y su rol se leen de la base. 401 genérico ("Sesión inválida o vencida. Iniciá sesión de nuevo") si el token es desconocido, vencido, ya usado o el usuario fue dado de baja; reusar un token ya rotado revoca además todas las sesiones del usuario. 400 si falta el campo; 429 tras 5 intentos inválidos desde una IP (15 min). |
| `POST /auth/logout` | Público. Body `{refreshToken}`. Revoca ese refresh token. Con un body válido responde 204, también si el token no existe o ya estaba revocado; 400 si falta `refreshToken` (o está en blanco) o supera los 128 caracteres. Si el token estaba vigente (ni revocado ni vencido) y este logout lo revocó, el usuario queda con `fcmToken` en `null`; con un token desconocido, ya revocado o vencido no se toca. |
| `GET /users?role=DOCTOR` | Lista los médicos vigentes, para elegir uno al agendar una cita: `id`, `name`, `specialty`, `licenseType`, `licenseNumber` y `licenseProvince`. Los cuatro últimos tienen valor solo si el pedido del médico está `APPROVED`; si no, van en `null`. Cualquier otro `role`, o sin `role`, devuelve solo al propio usuario y a sus vinculados (`id`, `name`, `email`, `role` y esos cuatro campos, con valor solo para un `DOCTOR` con pedido `APPROVED`; sin `fcmToken`). |
| `GET /users/{id}` | El propio perfil completo, con `doctorRequest` (el pedido para ser médico, o `null` si nunca lo hizo); un vinculado (cuidador-paciente) o la contraparte de una cita, en versión reducida (`id`, `name`, `email`, `role`, `specialty`, `licenseType`, `licenseNumber` y `licenseProvince`, estos cuatro con valor solo para un `DOCTOR` con pedido `APPROVED`; sin `fcmToken` ni `doctorRequest`). La regla de la cita depende de la dirección: un paciente ve al médico de una cita vigente y no cancelada (`PENDING` o `CONFIRMED`); un médico ve al paciente solo con una cita vigente y `CONFIRMED` (con una cita solo `PENDING` recibe 404). Cualquier otro usuario: 404. Solo el listado de médicos (`GET /users?role=DOCTOR`) va sin `email`. |
| `POST /users/register` | Solo roles `PATIENT` o `CAREGIVER`; sin `role` queda `PATIENT`. `DOCTOR` responde 400: para ser médico hay que registrarse como `PATIENT` y pedirlo con `PUT /users/me/doctor-request` (ver [Alta de médicos](#alta-de-médicos)). La contraseña se manda en `passwordHash` (también se acepta `password`) y tiene una política mínima: ver [Validación de entradas](#validación-de-entradas). Si se manda `fcmToken`, se guarda sin espacios en los extremos (vacío o solo espacios queda sin token) y se le quita a cualquier otro usuario que lo tuviera. |
| `PUT /users/me/fcm-token` | Body `{fcmToken}`. Guarda el token de notificaciones push del usuario del token y reemplaza el anterior (el token de FCM rota). 204 sin body. 400 si falta, está vacío, tiene solo espacios o solo caracteres de control, o supera los 255 caracteres (el límite se mide sobre el valor enviado, antes de quitar los espacios; se guarda sin espacios ni caracteres de control en los extremos); 401 sin token; 404 si el usuario no existe o fue dado de baja entre la autenticación y el guardado (caso raro: normalmente el filtro JWT ya responde 401). Si el token es igual al que ya tiene, no se vuelve a guardar (y una baja simultánea no se detecta: ver [Baja de la propia cuenta](#baja-de-la-propia-cuenta)). Al guardarlo (o confirmarlo) se le quita a cualquier otro usuario que tuviera el mismo token (comparado sin espacios en los extremos). El usuario sale siempre del token, nunca de un id que mande el cliente, y cualquier otro campo del body se ignora. El valor se trata como texto opaco (no se valida el formato) y solo se devuelve en el perfil propio. **Cambio de contrato para el frontend:** la app debe llamarlo cuando cambie el token del dispositivo, porque hasta ahora solo se podía mandar al registrarse. |
| `PUT /users/me/doctor-request` | Body `{specialty, licenseType, licenseNumber, licenseProvince}`. Un `PATIENT` pide ser médico; sigue siendo paciente hasta que un operador lo apruebe. 204 sin body; 400, 401, 403, 409, 415 o 429. Detalle en [Alta de médicos](#alta-de-médicos). |
| `POST /users/me/deactivate` | Body `{password}`. Da de baja la cuenta del usuario del token (`PATIENT` o `CAREGIVER`) y cierra sus accesos. 204 sin body; 400, 401, 403, 415 o 429. Detalle en [Baja de la propia cuenta](#baja-de-la-propia-cuenta). |
| `GET /treatments/user/{userId}` | Tratamientos vigentes (sin eliminados) del usuario. 403 si `userId` no es el propio ni el de un paciente vigente (no dado de baja) que el usuario cuida; ver la tabla de permisos de [Autorización por dueño](#autorización-por-dueño-rn-01-rn-09). |
| `GET /treatments`, `GET /treatments/{id}` | Tratamientos vigentes (sin eliminados ni los de usuarios dados de baja) propios y de los pacientes que el usuario cuida. Por id: 404 si no existe, está eliminado o es ajeno (ver [Autorización por dueño](#autorización-por-dueño-rn-01-rn-09)). |
| `PUT /treatments/{id}` | Edita `dosage`, `frequency`, `startDate`, `endDate`, `startTime` y `endTime` (CU-08). Omitir `endDate`, `startTime` o `endTime` borra el valor guardado. 400 si `endDate` < `startDate`; 404 si no existe o está eliminado. |
| `DELETE /treatments/{id}` | Eliminación lógica + desactiva sus recordatorios (RN-06); conserva las dosis ya generadas. 204. |
| `GET /reminders/treatment/{treatmentId}` | Recordatorios vigentes (sin eliminados) del tratamiento. |
| `PUT /reminders/{id}` | Edita `time`, `daysOfWeek` o `intervalDays` + `startDate`, y `message` (RF-11), con la misma normalización de días y validación de duplicados (RN-07), sin contar el propio recordatorio. Como el PUT reemplaza todo, omitir `intervalDays` vuelve el recordatorio a su forma sin intervalo. Mueve la dosis `PENDING` de hoy solo si el nuevo horario no pasó (margen de 5 minutos); si pasó, queda `PENDING` en su horario anterior. Tampoco la mueve si el nuevo patrón (días o intervalo) ya no incluye hoy: queda `PENDING` en su horario anterior. Las `CONFIRMED`/`SKIPPED` no se tocan. Si el recordatorio ya tiene una dosis hoy en cualquier estado, no se crea otra; si no tiene ninguna y el nuevo patrón incluye hoy, la crea cuando su hora no pasó. |
| `POST /reminders/register` | `intervalDays` (1 a 365) repite el recordatorio cada N días desde `startDate` (`yyyy-MM-dd`, ese día incluido): se genera dosis el día D si `D ≥ startDate` y `(D − startDate)` es múltiplo de `intervalDays`, siempre dentro de las fechas del tratamiento. Es excluyente con `daysOfWeek`, y `startDate` es obligatorio con `intervalDays` y no se admite sin él (400). Además de guardar, si hoy coincide con `daysOfWeek` o con el intervalo y el tratamiento está vigente hoy, genera ya la dosis de hoy (idempotente), solo si su hora no pasó (margen de 5 minutos). |
| `PUT /treatments/{id}/complete` | Marca el tratamiento como completado: solo cambia `completed`, no toca recordatorios ni dosis. Completar uno ya completado también responde 200. Mientras está completado no se generan dosis nuevas. La respuesta incluye `hasActiveReminders`. |
| `PUT /treatments/{id}/reopen` | Reabre un tratamiento completado (`completed=false`), sin límite de tiempo: sirve para deshacer un "completar" por error o para continuar el tratamiento días después. Sin body; responde 200 con el tratamiento. No toca los recordatorios (un recordatorio desactivado a mano sigue desactivado) y genera las dosis de **hoy** que correspondan y que todavía no pasaron (margen de 5 minutos); **no genera dosis de días pasados**, así que el período en que estuvo completado queda sin dosis. Si la `endDate` ya venció se reabre igual (200), pero no se generan dosis mientras no se la extienda con **`PUT /treatments/{id}`** (la edición en sí no genera las de hoy: ver el apartado **Pendientes** al final de [Autorización por dueño](#autorización-por-dueño-rn-01-rn-09)). 409 si no está completado (también al reabrirlo dos veces); 404 si no existe, tiene baja lógica o no es del usuario ni de un paciente que cuida (el médico tampoco puede). La respuesta incluye `hasActiveReminders`. |
| `PUT /doses/{id}/confirm`, `PUT /doses/{id}/skip` | 404 si la dosis no existe. 409 si la toma ya no está `PENDING` (RN-03): `skip` sobre una `SKIPPED` o `CONFIRMED` y `confirm` sobre una `CONFIRMED` dan 409 con el mensaje "La toma ya fue confirmada" o "La toma ya fue omitida", según el estado actual de la toma. También 409 "La toma ya cambió de estado" si otro pedido la cambió entre la lectura y la escritura. **Excepción para `confirm`:** una toma `SKIPPED` (omitida a mano o por el job de RN-04) se puede confirmar si fue programada **hoy o ayer** (la misma ventana que `undo`, desde las 00:00 de ayer según `medtracker.timezone`): queda `CONFIRMED`. Fuera de la ventana, 409 "La toma omitida ya no se puede confirmar". **Hora de la toma:** `confirm` acepta un body JSON opcional `{ "confirmedAt": "2026-11-18T08:05:00" }` con la hora real de la toma (pensado para acciones registradas sin conexión y enviadas después). Es una fecha-hora local sin zona con el formato exacto `yyyy-MM-ddTHH:mm:ss` y milisegundos opcionales (`.SSS`); con `Z`, offset, sin segundos u otro formato responde 400 "El cuerpo de la solicitud no es válido". Se toma tal cual y se interpreta en `medtracker.timezone`; en un cambio de horario de verano una hora ambigua no se corrige. Sin body, con `{}` o con `confirmedAt` null se guarda la hora del servidor, como antes. Se acepta una hora anterior a `scheduledAt` y no hay límite hacia atrás. Si es posterior a ahora + 5 minutos responde 400 "La hora de confirmación no puede ser posterior a la hora actual (se admiten hasta 5 minutos de diferencia)"; esa validación corre antes de buscar la toma, así que con una hora futura una toma inexistente también da 400 y no 404. Vale al confirmar una `PENDING` y una `SKIPPED` de hoy o ayer (D1b). Si se manda body hay que enviar `Content-Type: application/json`; un body sin ese tipo responde 415 (antes se ignoraba). Un `confirmedAt` con formato inválido o un JSON mal formado responde 400 "El cuerpo de la solicitud no es válido". `skip` no recibe hora (el body, si lo hay, se ignora). El cambio se aplica con un `UPDATE` condicional por estado (`confirm` acepta `PENDING` o `SKIPPED`; `skip` solo `PENDING`), así que una toma ya `CONFIRMED` nunca se pisa: si dos `confirm` simultáneos intentan cambiarla, uno gana y el otro recibe 409, y un `skip` sobre una toma que ya se confirmó también recibe 409. En cambio, un `confirm` que llega después de un `skip` o de la omisión automática se acepta (D1b); si el `skip` o el job se cruzan con un `confirm` ya en curso, la ventana de hoy o ayer no se vuelve a comprobar al escribir. |
| `PUT /doses/{id}/undo` | Deshace una toma marcada por error: `CONFIRMED` o `SKIPPED` vuelve a `PENDING` y se limpia `confirmedAt` (sigue limpiándolo igual que antes, aunque la toma se haya confirmado con una hora enviada). Sin body; responde 200 con la toma. **Ventana de deshacer:** solo las tomas programadas **hoy o ayer** (según `medtracker.timezone`, con `scheduledAt` desde las 00:00 de ayer); así no se reescribe la adherencia de períodos anteriores (RN-05). 409 "La toma ya no se puede deshacer" fuera de la ventana; 409 si la toma ya está `PENDING` o si otro pedido la cambió antes; 404 si no existe o no es del usuario ni de un paciente que cuida. **Con el job de RN-04 activo:** si se deshace una toma (`CONFIRMED` u omitida) cuyo `scheduledAt` ya pasó hace más que la ventana (2 h por defecto), vuelve a `PENDING` y el próximo ciclo del job (hasta un intervalo: 5 minutos por defecto) la marca `SKIPPED` otra vez. Para una toma omitida automáticamente, el camino correcto es `PUT /doses/{id}/confirm` directo. |
| `POST /caregiver-requests/caregiver-search` | Body `{email}`. Un `PATIENT` busca un tutor por email exacto. 200 con una lista de 0 o 1 `{id, name}`; 400, 403, 415 o 429. Detalle en [Solicitudes de vínculo](#solicitudes-de-vínculo-tutor-paciente). |
| `POST /caregiver-requests` | Body `{caregiverId}`. El paciente le manda una solicitud al tutor. 201 con `{caregiverId, patientId, status, requestedAt}`; 400, 403, 409, 415 o 429. |
| `GET /caregiver-requests/incoming` | Solo `CAREGIVER`: sus solicitudes recibidas `PENDING`, cada una con `{patientId, patientName, requestedAt}`. 200 o 403. |
| `GET /caregiver-requests/outgoing` | Solo `PATIENT`: sus solicitudes enviadas `PENDING` y `REJECTED`, cada una con `{caregiverId, caregiverName, status, requestedAt, respondedAt}`. 200 o 403. |
| `PUT /caregiver-requests/{patientId}/accept` | El tutor acepta la solicitud de ese paciente y queda el vínculo. 200 con el vínculo; 400, 403, 404 o 409. |
| `PUT /caregiver-requests/{patientId}/reject` | El tutor rechaza la solicitud de ese paciente. 204; 400, 403 o 404. |
| `DELETE /caregiver-requests/{caregiverId}` | El paciente cancela su solicitud pendiente a ese tutor (baja lógica). 204; 400, 403 o 404. |
| `DELETE /caregiver-links/{caregiverId}/{patientId}` | Baja lógica del vínculo; la puede pedir el paciente o el cuidador involucrado, un tercero recibe 404. 204. Los `GET` solo devuelven vínculos del propio usuario; si la ruta nombra a otro usuario sin vínculo activo con él, 403. |
| `DELETE /reminders/{id}` | Eliminación lógica (`deleted_at`) y `active=false`: deja de generar dosis. 204. |
| `GET /reminders`, `GET /reminders/{id}` | Recordatorios vigentes (sin eliminados, de tratamientos y usuarios vigentes) propios y de los pacientes que el usuario cuida. Por id: 404 si no existe, está eliminado, su tratamiento está eliminado o es ajeno (ver [Autorización por dueño](#autorización-por-dueño-rn-01-rn-09)). |
| `PUT /reminders/{id}/deactivate` | Desactiva el recordatorio (`active=false`): deja de generar dosis nuevas, pero no lo elimina (`deleted_at` no cambia) y conserva las dosis ya generadas. Sin body; 200 con el recordatorio; 404 si no existe, está eliminado o es ajeno. Se puede repetir: sobre uno ya desactivado también responde 200. Para eliminarlo, `DELETE /reminders/{id}`. |
| `GET /doses` | Tomas vigentes propias y de los pacientes que el usuario cuida, ordenadas por hora. No incluye tomas eliminadas ni las de recordatorios, tratamientos o usuarios eliminados. |
| `GET /doses/{id}` | Una toma. 404 si no existe, está eliminada, su recordatorio o su tratamiento están eliminados, o es ajena. |
| `GET /doses/reminder/{reminderId}` | Tomas vigentes (sin eliminadas) del recordatorio. 404 si el recordatorio no existe, está eliminado, su tratamiento está eliminado o es ajeno. |
| `GET /doses/user/{userId}?date=YYYY-MM-DD` | Dosis del usuario para ese día (por defecto, hoy), ordenadas por hora. No incluye dosis de tratamientos o recordatorios eliminados. 403 si `userId` no es el propio ni el de un paciente vigente (no dado de baja) que el usuario cuida; ver la tabla de permisos de [Autorización por dueño](#autorización-por-dueño-rn-01-rn-09). |
| `GET /doses/user/{userId}/history?from=YYYY-MM-DD&to=YYYY-MM-DD[&treatmentId=...]` | Historial de tomas del usuario (RF-08, CU-07), de la más reciente a la más antigua y sin paginar, con los mismos campos que `GET /doses/user/{userId}`. Incluye las `PENDING` futuras de tratamientos vigentes. Sin tomas: 200 con lista vacía. Parámetros, errores y autorización: ver [debajo de la tabla](#parámetros-errores-y-autorización-de-history-y-adherence). |
| `GET /doses/user/{userId}/adherence?from=YYYY-MM-DD&to=YYYY-MM-DD[&treatmentId=...]` | Adherencia del usuario en el rango (RF-09, RN-05, CU-07). Devuelve `{from, to, treatmentId, total, confirmed, skipped, overduePending, upcoming, percentage}`. `overduePending` son las `PENDING` con `scheduledAt` ya cumplido (<= ahora; todavía no las omitió el job de RN-04); `upcoming` son las `PENDING` con `scheduledAt` posterior a ahora y quedan fuera del total. `total = confirmed + skipped + overduePending`. `percentage = confirmed × 100 / total`, entero redondeado `HALF_UP`; `null` si `total` es 0. Sin tomas (CU-07, flujo 1a): 200 con todo en 0 y `percentage` `null`; el mensaje informativo lo arma el cliente. `treatmentId` sale `null` si no se filtró. Parámetros, errores y autorización: ver [debajo de la tabla](#parámetros-errores-y-autorización-de-history-y-adherence). |
| `POST /doses/register` | Registra una toma de un recordatorio propio o de un paciente que el usuario cuida. Nace `PENDING` y responde 201 con la toma. Valida la fecha y hora, el recordatorio y el tratamiento (400) y los duplicados (409): ver [reglas y errores](#reglas-y-errores-de-post-dosesregister). |
| `POST /doses/generate-daily` | **Herramienta de desarrollo/testing**, apagada por defecto: con `medtracker.dev-tools.enabled=false` (variable de entorno `MEDTRACKER_DEV_TOOLS_ENABLED`) responde 404 "Recurso no encontrado", igual que una ruta inexistente. Encendida, dispara a demanda la generación de dosis de hoy (la misma que corre sola cada día a medianoche y al arrancar, RF-06/CU-05, que no dependen de la propiedad), con la misma regla: no crea las dosis de hoy cuya hora ya pasó (margen de 5 minutos). Es idempotente. Devuelve `{"generated": n}`. No encenderla en un entorno con recordatorios reales. Con `MEDTRACKER_DEV_TOOLS_ENABLED=true` cualquier usuario autenticado, de cualquier rol, puede dispararlo; es una herramienta de desarrollo y no debe activarse en producción. |
| `POST /medications/register` | Solo `PATIENT` o `CAREGIVER` (RN-08); un `DOCTOR` recibe 403 "Solo un paciente o un cuidador puede dar de alta medicamentos". `GET /medications` y `GET /medications/{id}` siguen abiertos a todos los roles autenticados y no incluyen medicamentos dados de baja (por id, 404). Un tratamiento existente que referencia un medicamento dado de baja se sigue leyendo con su `medicationId`. |
| `PUT /medical-appointments/{id}/status?status=...` | Cambia el estado de la cita (`PENDING`, `CONFIRMED` o `CANCELLED`; el parámetro `status` es obligatorio). Solo el paciente o el médico de la cita: otro usuario recibe 404. El paciente puede dejarla en cualquier estado (`CONFIRMED`, `PENDING` para retirarle el acceso al médico sin cancelar, o `CANCELLED`). El médico solo puede dejarla en `CANCELLED`: cualquier otro valor responde 403 "El médico solo puede cancelar la cita; la confirma el paciente". Una cita cancelada es definitiva: 409 "La cita ya fue cancelada", que se chequea antes que la regla por rol; si otra petición la cancela justo antes del cambio, también responde 409 y no se reabre. 400 si falta `status` ("Falta el parámetro obligatorio 'status'") o no es un valor válido ("El valor del parámetro 'status' no es válido"). 200 con la cita. Con el paciente o el médico dados de baja solo admite `CANCELLED` (ver [Baja de la propia cuenta](#baja-de-la-propia-cuenta)). |

##### Parámetros, errores y autorización de `history` y `adherence`

- `from` y `to` son obligatorios, en formato `yyyy-MM-dd` y ambos inclusive, en la zona `medtracker.timezone` (desde las 00:00 de `from` hasta las 00:00 del día siguiente a `to`); `treatmentId` es opcional.
- Las tomas de tratamientos o recordatorios eliminados entran solo si están `CONFIRMED` o `SKIPPED` (RN-06, CU-08); sus `PENDING` quedan fuera y una toma eliminada nunca entra (a propósito distinto de `GET /doses/user/{userId}?date`, que excluye todo lo eliminado).
- 400 con "Falta el parámetro obligatorio 'to'" (idem `'from'`), "El valor del parámetro 'from' no es válido" (fecha o `treatmentId` mal formados; el nombre cambia según el parámetro), "La fecha 'to' no puede ser anterior a la fecha 'from'" o "El rango no puede superar los 92 días" (`to` menos `from` mayor a 92).
- 404 si `treatmentId` no existe, está eliminado o no es de ese usuario.
- Autorización igual que `GET /doses/user/{userId}`: el propio usuario o un cuidador con vínculo activo; 403 si `userId` es ajeno o es de un paciente dado de baja; el médico no tiene acceso.

##### Reglas y errores de `POST /doses/register`

Los chequeos se hacen en este orden y responde el primero que falla (una toma pasada que además es duplicada recibe el 400 de "pasada"):

- **0. Forma (400):** falta `reminder.id` o `scheduledAt`; el mensaje nombra los campos ("Campos inválidos: ...").
- **1. Recordatorio (404):** no existe, está eliminado, su tratamiento está eliminado o es ajeno.
- **2. Hora pasada (400):** "La toma no puede ser anterior a la hora actual (se admiten hasta 5 minutos de diferencia)". Rige para cualquier día: se rechaza si `scheduledAt` es anterior a (ahora - 5 minutos); justo ahora - 5 minutos se acepta. No hay tope hacia adelante. El margen es fijo (el mismo que usa la generación automática) y no se configura.
- **3. Recordatorio desactivado (400):** "El recordatorio está desactivado" (`active=false`).
- **4. Tratamiento no vigente (400):** "El tratamiento no está vigente en esa fecha y hora". El día debe caer dentro de [`startDate`, `endDate`] del tratamiento (la hora de esos campos se ignora); el primer día la hora debe ser mayor o igual que `startTime` y el último día menor o igual que `endTime` (inclusive), si están cargados. `startTime` y `endTime` se comparan con la hora de `scheduledAt` (no con la hora del recordatorio, a diferencia de la generación automática). También se rechaza si el tratamiento está completado. Un tratamiento eliminado ya responde 404 en el chequeo 1, igual que un paciente dado de baja para su cuidador (el propio paciente dado de baja recibe 401 antes de llegar al servicio).
- **5. Mismo horario (409):** "Ya existe una toma de ese recordatorio en ese horario". Cuenta también las tomas dadas de baja, que el índice único no admite repetir.
- **6. Misma fecha (409):** "Ese recordatorio ya tiene una toma ese día". Hay otra toma vigente del mismo recordatorio ese día, en cualquier estado; el día se toma en `medtracker.timezone`. Una toma dada de baja no cuenta como toma del día.
- No se exige que `scheduledAt` coincida con la hora, los días de la semana ni el intervalo del recordatorio. La toma nace `PENDING`; si el cliente manda `status` o `confirmedAt`, se ignoran.
- `scheduledAt` es una fecha-hora local sin zona, interpretada en `medtracker.timezone`.
- Las reglas de mismo horario y mismo día no son atómicas: dos pedidos simultáneos para el mismo recordatorio y día con horas distintas pueden dejar dos tomas ese día. Con el mismo horario exacto la base lo frena y responde 409 "Ya existe un registro con esos datos". La generación automática tiene la misma limitación.
- Como no se exige que la hora coincida con la del recordatorio, una toma manual a otra hora cuenta como la toma de ese día y la generación automática no crea la del horario del recordatorio ese día.
- **Cambio de contrato:** el endpoint rechaza ahora las tomas anteriores a (ahora - 5 minutos), las de un recordatorio desactivado, las fuera de la vigencia del tratamiento y una segunda toma del mismo recordatorio el mismo día (la regla de una toma por recordatorio por día ya regía para la generación automática). El frontend actual no usa este endpoint.

##### `hasActiveReminders` en el tratamiento (RN-02)

Todo endpoint que devuelve un tratamiento (`POST /treatments/register`, `GET /treatments`, `GET /treatments/{id}`, `GET /treatments/user/{userId}`, `PUT /treatments/{id}`, `PUT /treatments/{id}/complete` y `PUT /treatments/{id}/reopen`) incluye el booleano `hasActiveReminders`: `true` si el tratamiento tiene al menos un recordatorio activo (`active=true`) y no eliminado (`deleted_at` nulo); `false` si no tiene ninguno (RN-02: sin horario de recordatorio el tratamiento queda inactivo, CU-03 flujo 5a). Un tratamiento recién creado devuelve `false`. Es independiente de `completed`. Se calcula al responder, con a lo sumo una consulta adicional por pedido (ninguna al crear un tratamiento ni en un listado vacío), nunca una por tratamiento, y no cambia el esquema de la base.

##### Solicitudes de vínculo tutor-paciente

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
- Hacen falta una pantalla del paciente para buscar, enviar, ver el estado y cancelar, y una del tutor para ver las recibidas y aceptarlas o rechazarlas.
- Los listados de vínculos (`GET /caregiver-links...`) y la baja (`DELETE /caregiver-links/{caregiverId}/{patientId}`) no cambian.

**Limitaciones conocidas de las solicitudes.**

- No hay tiempo de espera ni bloqueo tras un rechazo: un paciente puede volver a enviar enseguida, sujeto solo al límite de envíos.
- Los límites viven en memoria: se pierden al reiniciar la aplicación y no se comparten entre varias instancias.
- Se guarda una sola solicitud por par, sin historial de envíos, rechazos ni cancelaciones anteriores.
- La baja de una cuenta procesa primero las solicitudes y después los vínculos: si una aceptación ya está en curso, la espera y da de baja también el vínculo que creó. Un envío simultáneo con la baja puede dejar una solicitud (y, si además se acepta mientras la baja sigue en curso, un vínculo) de un usuario dado de baja; el vínculo no da acceso.
- Un envío ya en curso que no vio el vínculo puede reabrir la solicitud si durante ese mismo envío ocurren la aceptación y el corte. Queda una `PENDING` sin acceso, que el tutor puede aceptar y el paciente puede cancelar.

##### Baja de la propia cuenta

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

**Médicos.** No pueden usar este endpoint (403), tampoco el paciente que pasó a ser médico por la aprobación de su pedido; qué hacer con esa baja es una decisión de producto pendiente. El alta la aprueba un operador (ver [Alta de médicos](#alta-de-médicos)) y la API no ofrece forma de darlos de baja.

**Efectos en los demás accesos.** Valen para cualquier usuario con `user.deleted_at` no nulo:

- Un vínculo con el cuidador **o** con el paciente dado de baja cuenta como "sin vínculo" en las dos direcciones: no da acceso a datos ni al perfil, no aparece en `GET /users` y no figura en los listados de vínculos por cuidador o por paciente.
- Un médico pierde el acceso al historial médico, al perfil reducido y a los listados de citas de un paciente dado de baja, y el paciente deja de ver el perfil y los listados de citas de un médico dado de baja. La cita en sí sigue visible para quien participa, con `GET /medical-appointments` y `GET /medical-appointments/{id}`.
- `PUT /medical-appointments/{id}/status` sobre una cita con el paciente o el médico dados de baja solo admite `CANCELLED`; otro estado responde 409 "La otra persona de la cita ya no está activa; la cita solo se puede cancelar". Este chequeo es el último, después del 404, del 409 "La cita ya fue cancelada" y del 403 del médico; como la baja cancela las citas, lo normal es recibir el 409 de cita cancelada.
- `PUT /users/me/fcm-token` de un usuario ya dado de baja responde 401: lo rechaza el filtro JWT. El token nuevo se guarda con un `UPDATE` condicional, y solo si la baja sucede entre la autenticación y el guardado no se escribe y responde 404. Si el token enviado es igual al ya guardado, ese `UPDATE` no se ejecuta: una baja concurrente en esa ventana (mínima) no se detecta, se responde 204 y el token se les quita igual a los otros usuarios que lo tuvieran.

**Cambio de contrato para el frontend:** hay un endpoint nuevo y hace falta una pantalla de baja que pida la contraseña como confirmación. Tras el 204, la app debe cerrar la sesión local (borrar sus tokens). El 403 por contraseña incorrecta **no** es una sesión vencida (a diferencia de un 401): no hay que refrescar ni desloguear, solo avisar y dejar reintentar. También puede responder 429.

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

#### Validación de entradas

Los endpoints de las tandas A y B reciben un DTO de entrada con Bean Validation (`@Valid`) y no la entidad JPA, así que el cliente solo puede mandar los campos que le corresponden. La forma del JSON no cambió: las referencias siguen siendo objetos con `id` (la excepción es `caregiverId` en `POST /caregiver-requests`). Los campos que no figuran en la tabla se **ignoran** sin error (por ejemplo `id`, `deletedAt`, `createdAt` o un objeto referenciado completo en lugar de `{id}`); esto evita romper al frontend si manda de más, pero el cliente no se entera de que se descartaron.

| Endpoint | Campos aceptados | Obligatorios | Límites |
|---|---|---|---|
| `POST /users/register` | `name`, `email`, `passwordHash` (alias `password`), `role`, `fcmToken` | `name`, `email`, contraseña | `name` ≤ 150; `email` con formato válido y ≤ 254; `fcmToken` ≤ 255; `role` solo `PATIENT` o `CAREGIVER` |
| `PUT /users/me/fcm-token` | `fcmToken` | `fcmToken` | No vacío (después de quitar espacios y caracteres de control en los extremos) y ≤ 255, medido sobre el valor enviado |
| `POST /users/me/deactivate` | `password` | `password` | No en blanco y ≤ 128 |
| `PUT /users/me/doctor-request` | `specialty`, `licenseType`, `licenseNumber`, `licenseProvince` | `specialty`, `licenseType`, `licenseNumber`; `licenseProvince` si es `PROVINCIAL` | `specialty` ≤ 100, `licenseNumber` ≤ 20 y `licenseProvince` ≤ 100, medidos sobre el valor enviado; además el service aplica las reglas de [Alta de médicos](#alta-de-médicos) sobre el valor recortado |
| `POST /treatments/register` | `user{id}`, `medication{id}`, `dosage`, `frequency`, `startDate`, `endDate`, `startTime`, `endTime` | `user.id`, `medication.id`, `dosage`, `frequency`, `startDate` | `dosage` y `frequency` ≤ 100. Nace con `completed=false` y `hasActiveReminders=false` |
| `PUT /treatments/{id}` | `dosage`, `frequency`, `startDate`, `endDate`, `startTime`, `endTime` | `dosage`, `frequency`, `startDate` | `dosage` y `frequency` ≤ 100 |
| `POST /reminders/register` | `treatment{id}`, `time`, `daysOfWeek`, `intervalDays`, `startDate`, `message` | `treatment.id`, `time`, `message` | `message` ≤ 255; `daysOfWeek` hasta 7 elementos; `intervalDays` entre 1 y 365; `intervalDays` y `daysOfWeek` no pueden ir juntos; `startDate` va si y solo si va `intervalDays`. Nace con `active=true` |
| `PUT /reminders/{id}` | `time`, `daysOfWeek`, `intervalDays`, `startDate`, `message` | `time`, `message` | igual que el alta |
| `POST /doses/register` | `reminder{id}`, `scheduledAt` | `reminder.id`, `scheduledAt` | Nace `PENDING`; el estado y `confirmedAt` se ignoran. Las reglas de fecha, recordatorio, tratamiento y duplicados están en [Reglas y errores de `POST /doses/register`](#reglas-y-errores-de-post-dosesregister) |
| `PUT /doses/{id}/confirm` | `confirmedAt` (opcional; el body entero es opcional) | ninguno | `confirmedAt` es una fecha-hora sin zona con el formato exacto `yyyy-MM-ddTHH:mm:ss` (milisegundos opcionales), no posterior a ahora + 5 minutos |
| `POST /medical-appointments/register` | `patient{id}`, `doctor{id}`, `dateTime`, `reason` | los cuatro | `reason` no vacío y ≤ 255. Nace `CONFIRMED` si la agenda el paciente y `PENDING` si la agenda el médico; el estado no se acepta. Chequeos en orden: body (400), el usuario del token es el paciente o el médico (403), los dos usuarios existen con su rol (400) y el horario del médico está libre (409 "El médico ya tiene una cita en ese horario; las citas duran 30 minutos"); ver *Superposición de citas del médico* en [Autorización por dueño](#autorización-por-dueño-rn-01-rn-09) |
| `POST /medical-histories/register` | `patient{id}`, `diagnosis`, `notes`, `recordDate` | `patient.id`, `diagnosis`, `recordDate` | `diagnosis` no vacío y ≤ 255; `notes` ≤ 5000 caracteres (límite de la aplicación: la columna es `TEXT`) |
| `POST /caregiver-requests/caregiver-search` | `email` | `email` | `email` ≤ 254 (el mismo máximo que en el registro), medido sobre el valor enviado. Se normaliza como en el registro (sin espacios en los extremos y en minúsculas) |
| `POST /caregiver-requests` | `caregiverId` | `caregiverId` | UUID suelto, no un objeto `{id}`. Las reglas de negocio (400 de cuidador inválido, 403, 409, 429) van en el service |
| `POST /medications/register` | `name`, `administrationForm` | los dos | `name` no vacío y ≤ 150; `administrationForm` no vacío y ≤ 50 |

- **Contraseña de registro.** Entre 8 y 72 caracteres, con al menos una letra y un dígito, y como máximo **72 bytes en UTF-8** (límite de BCrypt: una `ñ` ocupa 2 bytes, así que una contraseña con acentos puede ser rechazada antes de los 72 caracteres). El login no aplica esta política, para no dejar afuera a quienes ya tienen una contraseña anterior; una contraseña de más de 72 bytes en el login responde 401 "Credenciales incorrectas" como cualquier contraseña incorrecta.
- **Mensaje de error.** Una falla de validación responde 400 con `Campos inválidos: a, b`: solo los **nombres** de los campos (ordenados, sin repetir; los anidados como `medication.id`), nunca el valor rechazado. La contraseña se nombra `password`, venga como `passwordHash` o como `password`.
- **Orden.** La validación corre antes que la autorización por dueño: con un body inválido se responde 400 antes que 403 o 404.
- **Pedido de médico.** `PUT /users/me/doctor-request` valida en dos etapas: primero las anotaciones del DTO (con el mensaje de arriba, que nombra todos los campos que fallan) y, después de comprobar usuario, rol y límite de envíos, las reglas del service, que nombran solo el primer campo inválido.
- **Medicamento.** En `POST /treatments/register`, un medicamento inexistente o dado de baja responde 400 "El medicamento indicado no existe". Se chequea después de autorizar sobre el paciente.
- **Usuarios referenciados.** Un usuario inexistente, eliminado o con un rol que no corresponde (por ejemplo un `doctor` que no es `DOCTOR`) responde siempre el mismo 400 "El usuario indicado no existe o no tiene el rol requerido (ROL)", para que no se pueda averiguar qué ids existen ni qué rol tienen.
- **Mensajes de los services.** Las reglas de negocio conservan su mensaje (409 de solicitud pendiente o vínculo ya activo, 400 de cuidador inválido, 400 unificado de usuario inexistente o de otro rol, 403/404 de la autorización). Con un campo faltante o fuera de límite responde antes el 400 "Campos inválidos: …".

#### Autorización por dueño (RN-01, RN-09)

La identidad sale siempre del token. Un recurso ajeno, inexistente o eliminado lógicamente responde igual: **404**. Un id de usuario ajeno nombrado explícitamente (alta con otro dueño, listados por usuario) responde **403**.

| Recursos | Quién puede verlos y gestionarlos |
|---|---|
| Tratamientos, recordatorios y dosis (`/treatments`, `/reminders`, `/doses`) | El propio paciente y los cuidadores con vínculo activo con él (`caregiver_link.deleted_at` nulo). La pertenencia de un recordatorio y de una dosis se resuelve a través de su tratamiento. Los listados (`GET /treatments`, `/reminders`, `/doses`) devuelven solo lo propio y lo de los pacientes que cuida. Un paciente dado de baja (`user.deleted_at` no nulo) deja de ser accesible para sus cuidadores: 403 en las listas por usuario y en `POST /treatments/register` para ese paciente (antes 400), y 404 en tratamientos, recordatorios y dosis por id, incluidas las rutas anidadas (recordatorios y dosis por tratamiento o recordatorio, y las altas de recordatorios y dosis). Con el cuidador dado de baja el vínculo tampoco cuenta (ver [Baja de la propia cuenta](#baja-de-la-propia-cuenta)). Una solicitud de vínculo pendiente o rechazada no da acceso. |
| Solicitudes de vínculo (`/caregiver-requests`) | El paciente busca tutores, envía, cancela y ve las suyas enviadas; el tutor ve las recibidas y las acepta o rechaza. Otro rol recibe 403. Cada uno actúa solo sobre solicitudes en las que es parte: sin una pendiente con la persona de la ruta, 404 (ver [Solicitudes de vínculo](#solicitudes-de-vínculo-tutor-paciente)). |
| Citas médicas (`/medical-appointments`) | Solo el paciente y el médico (`doctor_id`) de la cita; el cuidador no tiene acceso. Para agendar, el usuario del token debe ser el paciente o el médico de la cita (si no 403). `PUT /medical-appointments/{id}/status`: el paciente puede dejar cualquier estado, el médico solo `CANCELLED` (si no, 403), una cita cancelada no cambia (409) y otro usuario recibe 404. Para `GET /users/{id}` y los listados por paciente o por médico, ver *Perfil reducido y listados de citas* debajo de la tabla. |
| Historial médico (`/medical-histories`) | El propio paciente y un médico con una cita vigente (`deleted_at` nulo) y con `status` **`CONFIRMED`** con ese paciente (una cita `PENDING` no alcanza), sin que ninguno de los dos esté dado de baja; ambos leen y crean. El cuidador no tiene acceso, aunque tenga vínculo activo. `GET /medical-histories/{id}` de un historial ajeno, inexistente o eliminado responde 404; `GET /medical-histories/patient/{id}` y `POST /medical-histories/register` que nombran a un paciente sin acceso responden 403. `GET /medical-histories` devuelve solo los historiales visibles, del más reciente al más antiguo (`record_date` descendente). `diagnosis` y `record_date` son obligatorios y `diagnosis` admite hasta 255 caracteres (si no, 400). |
| Notificaciones (`/notifications`) | Solo su destinatario (`user_id`), incluso con vínculo de cuidador: el cuidador y el médico ven únicamente las propias. Una notificación ajena, inexistente o eliminada responde 404; `GET /notifications/user/{id}` con otro usuario responde 403; `GET /notifications` devuelve solo las propias. `PUT /notifications/{id}/read` solo sobre las propias. Sobre los avisos de medicación: al desvincularse, el ex tutor conserva en sus notificaciones el nombre del paciente, la fecha de envío y el `reminderId`, de modo que puede deducir cuándo y con qué frecuencia el paciente omitió tomas; no se guarda el texto del recordatorio ni el medicamento. |

**Notificaciones creadas solo por el sistema.** `POST /notifications/register` se quitó: una notificación es un evento del sistema (CU-05), no algo que el cliente deba poder fabricar a nombre de otro usuario. Las crea el job de push de recordatorios (CU-05; ver [Push de recordatorios](#push-de-recordatorios-rf-06-cu-05)), una por toma y destinatario; la `notification` se guarda al reservar, antes del envío; puede quedar si la aplicación cae justo después, si falla su borrado tras un envío fallido, y con `provider=log` no se entrega nada al dispositivo. `NotificationDTO` no cambia: no expone `doseId`. **Cambio de contrato para el frontend:** ya no puede crear notificaciones; solo listarlas, leerlas y marcarlas como leídas.

**Perfil reducido y listados de citas.** `GET /users/{id}`, `GET /medical-appointments/patient/{patientId}` y `GET /medical-appointments/doctor/{doctorId}` usan una regla asimétrica:

- La dirección se decide por la fila de la cita (quién figura como médico y quién como paciente) y no por roles.
- Paciente que nombra a su médico: basta una cita vigente y no cancelada (`PENDING` o `CONFIRMED`); `GET /users/{medicoId}` y `GET /medical-appointments/doctor/{medicoId}` dan 200.
- Médico que nombra a su paciente: hace falta una cita vigente y `CONFIRMED`; con una cita solo `PENDING`, `GET /users/{pacienteId}` da 404 y `GET /medical-appointments/patient/{pacienteId}` da 403.
- Con una cita cancelada o dada de baja, ninguno de los dos ve al otro (404 y 403 respectivamente).
- Lo mismo ocurre si el paciente o el médico de la cita están dados de baja.
- El médico sigue viendo sus propias citas, también las `PENDING`, con `GET /medical-appointments` y `GET /medical-appointments/{id}`; el cuerpo de la cita trae los ids del paciente y del médico, la fecha, el motivo y el estado, pero no el nombre ni el email del paciente; el médico no los obtiene hasta que el paciente confirma la cita.
- `GET /medical-appointments` sigue mostrando las citas propias también si están canceladas.
- El paciente confirma sin depender de esta regla.
- Los listados devuelven solo las citas en las que el usuario participa.

**Pedido de médico y datos de matrícula.** Solo un `PATIENT` puede pedir ser médico, y solo para sí mismo: el usuario sale del token y el rol se lee de la base, no del token (un `CAREGIVER` o un `DOCTOR` reciben 403). La especialidad y la matrícula de un médico con pedido `APPROVED` las ve cualquier usuario autenticado en el listado de médicos, y quien puede ver su perfil reducido. El estado, la fecha y el motivo del rechazo solo los ve su dueño. Detalle en [Alta de médicos](#alta-de-médicos).

**Limitaciones conocidas del historial médico.**

- *Autor de las entradas.* Quien puede leer una entrada ve su autor, así que un médico puede enterarse de qué otro médico atendió a ese paciente. Las entradas anteriores al registro del autor no lo tienen.
- *Cita agendada por el médico y sin vencimiento.* Un médico ya no puede darse acceso al historial de un paciente agendando una cita por su cuenta ni confirmándola: la cita que agenda el médico nace `PENDING`, solo el paciente puede dejarla `CONFIRMED` y el historial exige `CONFIRMED`. El médico necesita una cita `CONFIRMED` para `GET /users/{pacienteId}` y para `GET /medical-appointments/patient/{pacienteId}`. Límites que se aceptan: no hay vencimiento, así que una cita `CONFIRMED` da acceso hasta que el paciente la cancele o la pase a `PENDING`, o hasta que alguno de los dos se dé de baja; el médico necesita conocer el `id` del paciente (no hay un listado de pacientes para médicos); el paciente ve el perfil reducido del médico (`id`, `name`, `email`, `role` y, si su pedido está `APPROVED`, la especialidad y la matrícula) con una cita `PENDING` o `CONFIRMED`; si el paciente retira el consentimiento pasando la cita a `PENDING`, el médico sigue leyendo la fecha, el motivo y el estado de esa cita con `GET /medical-appointments` y `GET /medical-appointments/{id}`, porque sigue siendo participante de la cita; y el 400 del alta de citas (usuario inexistente o con rol incorrecto) frente al 201 permite enumerar UUID, como ya ocurría.

**Citas y acceso al historial médico.** La cita que agenda el paciente nace `CONFIRMED` y la que agenda el médico nace `PENDING`; el cliente no puede mandar el estado. Al agendar una cita, el paciente autoriza al médico a ver y crear su historial médico mientras la cita esté `CONFIRMED`; lo retira pasándola a `PENDING` o cancelándola. El paciente confirma, retira (pasándola a `PENDING`) o cancela; el médico solo puede cancelar. **Cambio de contrato para el frontend:** el médico ya no puede confirmar ni reabrir una cita (403); las citas del paciente nacen `CONFIRMED`; el paciente confirma las que agendó el médico con `PUT /medical-appointments/{id}/status?status=CONFIRMED`; y el médico necesita una cita `CONFIRMED` para ver o crear el historial médico de un paciente. Además, un médico con una cita solo `PENDING` recibe 404 en `GET /users/{pacienteId}` y 403 en `GET /medical-appointments/patient/{pacienteId}` hasta que el paciente la confirma; sigue viendo sus citas con `GET /medical-appointments` y `GET /medical-appointments/{id}`.

**Autor de cada entrada del historial médico.** Cada entrada guarda quién la cargó. El autor sale siempre del token: un `authorId`, `authorName`, `authorRole` o un objeto `author` en el body se **ignoran** sin error. Las respuestas de `GET /medical-histories`, `GET /medical-histories/{id}`, `GET /medical-histories/patient/{id}` y `POST /medical-histories/register` suman a `id`, `patientId`, `diagnosis`, `notes` y `recordDate` tres campos:

- `authorId` (UUID): usuario que cargó la entrada.
- `authorName` (texto): su nombre. Se sigue mostrando aunque el autor se dé de baja o pierda el rol de médico.
- `authorRole` (`PATIENT` / `DOCTOR`): no es el rol actual del usuario ni se guarda. Es `PATIENT` si el autor es el propio paciente de la entrada (`authorId` igual a `patientId`) y `DOCTOR` si no; no cambia si después aprueban o revocan al usuario.

Los tres son `null` en las entradas anteriores a este cambio, que no se rellenan. Quien puede leer una entrada ve su autor (el paciente dueño y un médico con cita `CONFIRMED`); límite que se acepta: un médico que lee el historial puede enterarse de qué otro médico atendió a ese paciente. El request y los permisos de lectura y escritura no cambian. **Cambio de contrato para el frontend:** solo se agregan campos, que pueden venir en `null`, a las respuestas del historial; nada se rompe.

**Superposición de citas del médico.** Toda cita dura 30 minutos (duración fija, sin columna de fin). `POST /medical-appointments/register` responde 409 "El médico ya tiene una cita en ese horario; las citas duran 30 minutos", sin guardar nada, si el médico tiene otra cita cuyo `date_time` dista menos de 30 minutos del pedido: con 29 minutos de diferencia chocan y con 30 exactos no. Bloquean las citas vigentes (`deleted_at` nulo) `PENDING` y `CONFIRMED`; no bloquean las `CANCELLED` ni las de un paciente dado de baja. La regla es igual agende quien agende. El chequeo corre dentro de una transacción y con un candado pesimista sobre la fila del médico, así que las altas de un mismo médico se serializan (también con varias instancias de la aplicación, porque el candado es de la base): de dos simultáneas que se superponen, la segunda recibe 409.

**Cambio de contrato para el frontend:** el alta de citas puede responder ahora 409 con ese mensaje en `message`.

**Limitaciones conocidas de la superposición de citas.**

- La regla es solo del médico: un paciente puede tener dos citas a la misma hora con médicos distintos.
- No hay agenda ni disponibilidad del médico; queda como mejora futura.
- La regla no corrige las superposiciones que ya existan en la base.
- Los tests automáticos usan repositorios mockeados: la consulta JPQL y el candado se verifican contra la base en el hot-test.
- Una sola cuenta de paciente puede ocupar toda la agenda de un médico, no hay límite, y el 409 deja deducir qué franjas están ocupadas; la disponibilidad del médico queda como mejora futura.
- El candado sobre la fila del médico no tiene tiempo de espera: si una alta tarda, las demás altas del mismo médico esperan.

**Pendientes.**

- La generación automática de dosis (alta y edición de un recordatorio, reapertura de un tratamiento, arranque, medianoche y `generate-daily`) no crea ni mueve dosis de hoy cuya hora pasó hace más de 5 minutos; un arranque tardío no las recrea. El job (arranque, medianoche) y `generate-daily` solo generan dosis de tratamientos cuyo dueño es `PATIENT`; la generación puntual al registrar o editar un recordatorio y al reabrir un tratamiento no mira el rol. Un recordatorio genera como máximo una dosis por día: si ya tiene una de hoy en cualquier estado, ni la edición ni la generación automática crean otra. `POST /doses/register` aplica la misma regla: responde 409 si el recordatorio ya tiene una toma vigente ese día. Registrar o editar un tratamiento no genera ni ajusta tomas: tras cambiar sus fechas u horas, las de hoy no se generan en ese momento, sino en la corrida del job al arranque o, desde el día siguiente, en la de medianoche.
- No existe un endpoint para dar de baja ni editar medicamentos: la baja lógica (`deleted_at`) solo se aplica por base de datos.
- Al editar un recordatorio, la dosis `PENDING` de hoy no se elimina: se mueve al nuevo horario solo si este no pasó (margen de 5 minutos) y, si pasó o el nuevo patrón ya no incluye hoy, queda `PENDING` en su horario anterior.

#### Formato de errores

Toda respuesta de error (incluidos el 401 y el 403 de la cadena de seguridad) tiene el mismo JSON: `timestamp`, `status`, `error`, `message`, `path`. Lo arma `GlobalExceptionHandler`; los mensajes que escriben los services (`ResponseStatusException`) se devuelven tal cual y el resto sale con un texto genérico en español, sin SQL, nombres de constraints, tablas, columnas ni clases Java. El detalle completo queda solo en el log del servidor.

| Situación | Status | `message` |
|---|---|---|
| `ResponseStatusException` de un service | el suyo | el mensaje del service |
| JSON ilegible, o enum inválido en el body | 400 | El cuerpo de la solicitud no es válido |
| Tipo inválido en path o query (UUID, enum, fecha) | 400 | El valor del parámetro 'X' no es válido |
| Parámetro obligatorio faltante | 400 | Falta el parámetro obligatorio 'X' |
| Falla de `@Valid` | 400 | Campos inválidos: a, b (solo los nombres de los campos, nunca los valores) |
| Método no soportado / tipo de contenido no soportado / ruta inexistente | 405 / 415 / 404 | mensaje genérico |
| Unique (SQLState 23505) | 409 | Ya existe un registro con esos datos |
| FK inexistente (23503) o referencia sin `id` (ej. `"medication": {}`) | 400 | Una de las referencias indicadas no existe |
| NOT NULL (23502) | 400 | Faltan datos obligatorios |
| Valor demasiado largo (22001) | 400 | Alguno de los valores supera el largo permitido |
| CHECK (23514) u otro error de dato (22xxx) | 400 | Alguno de los valores no es válido |
| Cualquier otra excepción | 500 | Ocurrió un error interno |

El SQL por consola (`spring.jpa.show-sql`) está apagado; se activa con la variable `JPA_SHOW_SQL=true`.

`DoseService.changeStatus` recibe el estado como `Dose.DoseStatus` (solo `CONFIRMED` o `SKIPPED`; `PENDING` responde 400) y ya no atrapa excepciones: un fallo real del `save` sale como 500 genérico en vez de disfrazarse de 404.

#### Alta de médicos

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

**3. Verificación y aprobación.** Un operador (Agustin o MarEluneyGomez) verifica en el registro público que la matrícula sea válida, que esté a nombre de la persona (comparando con el nombre de la cuenta) y que la especialidad coincida. Si los datos coinciden, aprueba. Si la matrícula, el nombre o la especialidad no coinciden o dejan dudas, puede escribir a la persona al email con el que se registró para pedir una aclaración antes de decidir (aprobar o rechazar); no es un paso obligatorio de cada aprobación. Si quien pide tiene tratamientos activos (columna `active_treatments_count` de la bandeja), hay que resolverlos o hablar con la persona antes de aprobar. Al rechazar o revocar, el operador puede dejar un motivo, que la persona ve en `doctorRequest.rejectionReason`. No hay endpoint ni rol de administrador para esto (mejora futura). La decisión se puede avisar por push (ver [Aviso de la decisión sobre el pedido de médico](#aviso-de-la-decisión-sobre-el-pedido-de-médico); apagado por defecto). El SQL está en [`database/operator-queries.sql`](database/operator-queries.sql):

- **a)** bandeja de pedidos pendientes, con la cantidad de otros usuarios vigentes (`same_license_count`) y de cuentas dadas de baja (`same_license_deleted_count`) que declararon la misma matrícula, los tratamientos activos de quien pide (`active_treatments_count`) y lo que aprobar le va a cancelar o dar de baja como paciente (`patient_appointments_count`, `caregiver_links_count` y `caregiver_requests_count`);
- **b)** aprobar, en una transacción: cambia el rol a `DOCTOR` y el estado a `APPROVED`, cancela todas sus citas `PENDING` y `CONFIRMED` como paciente (también las pasadas, porque una `CONFIRMED` da acceso al historial) y da de baja sus solicitudes y vínculos de tutor como paciente. Las filas de esos tres cambios tienen que coincidir con los tres contadores de la bandeja (si no, `ROLLBACK` antes del `COMMIT`). Termina con una consulta de verificación que debe devolver 0 citas, 0 vínculos y 0 solicitudes activas como paciente;
- **c)** rechazar: cambia el estado a `REJECTED` sin tocar el rol y guarda el motivo;
- **d)** cargar la matrícula de médicos que ya existían. No avisa por push: el mismo `UPDATE` completa `doctor_request_notified_status` y `doctor_request_notified_for` (los bloques b, c y e no necesitan tocarlas);
- **e)** revocar una aprobación, en una transacción: vuelve el rol a `PATIENT`, deja el pedido `REJECTED` (con motivo o sin él), revoca los refresh tokens y cancela las citas `PENDING` y `CONFIRMED` donde figura como médico. No borra los historiales que ya cargó. La matrícula queda libre, porque el índice solo cubre los `APPROVED`;
- **f)** consulta de solo lectura: médicos que todavía tienen citas `PENDING` o `CONFIRMED`, vínculos o solicitudes como paciente (ids y cantidades);
- **g)** limpiar eso en un médico con pedido `APPROVED`, en una transacción, con la misma comparación de filas y la misma verificación que el bloque b.

Se ejecuta un bloque a la vez, reemplazando antes los valores entre `< >` (no ejecutar el archivo completo). Los bloques c y d deben devolver exactamente una fila. Los bloques b, e y g son transacciones: se ejecutan en `psql`, en una sola sesión, revisando cada resultado antes del `COMMIT`. **No** se corren sentencia por sentencia en el SQL Editor de Neon: allí no hay transacción ni bloqueo y un error a mitad dejaría cambios sueltos. No hay que dejar la transacción abierta, porque bloquea el login y el refresh de esa persona (a los 120 segundos sin actividad el servidor corta la sesión). El primer `SELECT` de los tres y el último `UPDATE` de b y e deben devolver exactamente una fila. Si b o c no encuentran el pedido, cambió y hay que volver a mirar la bandeja (en b, con `ROLLBACK`). El motivo es texto libre: se duplican las comillas simples y admite hasta 255 caracteres. Lo lee la persona, así que no lleva datos de terceros ni notas internas, y no se carga ninguno hasta que esta versión esté desplegada. Las fechas usan la zona `America/Argentina/Buenos_Aires`: con otra `MEDTRACKER_TIMEZONE` hay que cambiarla en los bloques.

**Matrículas repetidas.** El índice único parcial `user_doctor_license_approved_key` cubre solo los pedidos `APPROVED` de usuarios no dados de baja, y compara tipo, número en forma canónica (mayúsculas, solo letras y dígitos, sin ceros iniciales: `012-345` y `12345` son la misma) y provincia en minúsculas. Dos pedidos `PENDING` con la misma matrícula se aceptan: el operador lo ve en el contador de la bandeja, y la segunda aprobación falla por el índice. Dar de baja a un médico (a mano, porque la API no lo permite) libera su matrícula. El índice distingue tildes: por la API la provincia se guarda siempre con su nombre canónico, pero en el bloque d hay que escribirla así a mano ("Córdoba", no "Cordoba"), porque la base no valida la lista de provincias ni el formato del número.

**Qué cambia para el médico aprobado.** Cada usuario tiene un solo rol, así que deja de usar la aplicación como paciente. Al aprobar se cancelan sus citas `PENDING` y `CONFIRMED` como paciente y se dan de baja sus solicitudes y vínculos de tutor como paciente. Conserva el resto (tratamientos incluidos), pero el job de generación de dosis, la omisión automática y el push dejan de procesarlo: sus tomas `PENDING` quedan como están. Crear o editar un recordatorio, reabrir un tratamiento y `POST /doses/register` todavía pueden generar tomas para un médico; esas tomas no reciben push ni se omiten solas. Además, no se le pueden crear tratamientos, citas ni historial como paciente (400 de usuario con otro rol), tampoco puede buscar tutores ni enviarles solicitudes de vínculo (403), no puede dar de alta medicamentos (403) y no puede darse de baja con `POST /users/me/deactivate` (403; decisión de producto pendiente).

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

- Hay un endpoint nuevo, `PUT /users/me/doctor-request`, y falta la pantalla "Quiero ser médico".
- Antes de enviar, la pantalla debe avisar que ser médico implica dejar de usar la aplicación como paciente.
- Tras la aprobación no hace falta cerrar sesión: la app renueva la sesión al detectar el cambio de rol (`AuthContext.reloadUser`).
- El propio usuario trae `doctorRequest`, con `status`, `specialty`, `licenseType`, `licenseNumber`, `licenseProvince`, `requestedAt` y `rejectionReason` (el motivo cargado por el operador; `null` si el estado no es `REJECTED` o no se cargó ninguno).
- Los listados de usuarios y de médicos y el perfil reducido traen cuatro campos nuevos; agregar campos no rompe al frontend actual.
- Al aprobar a alguien como médico, sus solicitudes de vínculo pendientes se dan de baja: si el tutor intenta aceptar una que tenía en pantalla, recibe 404 y no 409.
- El selector de rol del registro todavía ofrece "Médico", que la API rechaza con 400.
- Cuando cambia el rol hay que cancelar los avisos locales de tomas ya programados.
- Las pantallas de médico y de citas deberían decidir por la posición en la cita (`doctorId === user.id`) y no por el rol: quien pasa a ser médico sigue viendo las citas que tuvo como paciente (las que estaban activas, ya `CANCELLED`).

**Limitaciones conocidas del alta de médicos.**

- No hay administrador.
- El aviso por push al aprobar, rechazar o revocar está apagado por defecto y exige un `fcm_token`; no queda en `GET /notifications`. Sin push, la persona lo ve cuando la app vuelve a leer su usuario.
- Quien fue aprobado antes de que el bloque b cancelara y diera de baja puede conservar citas, solicitudes y vínculos como paciente. Se detecta con la consulta f de [`database/operator-queries.sql`](database/operator-queries.sql) y, si el pedido está `APPROVED`, se limpia con el bloque g.
- Un alta a nombre de la persona (cita, vínculo o solicitud) simultánea con el bloque b, entre sus sentencias o alrededor del `COMMIT`, podría quedar activa. La verificación final solo ve lo ya guardado cuando se corre; conviene repasar después con la consulta f.
- Las consultas de acceso no miran el rol de quien figura como paciente: una cita o un vínculo que quede activo sigue dando acceso a sus datos aunque ya sea médico.
- La verificación de la matrícula es manual: la aplicación no la contrasta con ningún registro.
- El nombre de la cuenta lo escribe quien se registra, así que no prueba su identidad: la verificación depende del criterio del operador.
- Aprobar no toca los tratamientos activos: la bandeja los cuenta (`active_treatments_count`) y el operador tiene que resolverlos antes.
- Una aprobación se revoca a mano (bloque e); la revocación no borra los historiales que el médico ya cargó.
- El formato del número de matrícula está sin verificar.
- El límite de envíos vive en memoria.
- Un pedido `APPROVED` conserva en `doctor_requested_at` la fecha del pedido; no hay un campo con la fecha de aprobación. `doctor_request_notified_for` tampoco lo es: copia la fecha del pedido avisado.
- Qué hacer con la baja de un médico está pendiente de decisión.
- Cualquier usuario autenticado ve el nombre, la especialidad y la matrícula de los médicos aprobados.
- Los tests usan repositorios mockeados: las migraciones, el SQL de operadores, el `UPDATE` del pedido y los filtros por rol de las consultas están sin verificar contra una base real.

La zona horaria que define "hoy" y la hora del job diario se configura con `medtracker.timezone` (variable `MEDTRACKER_TIMEZONE`, por defecto `America/Argentina/Buenos_Aires`). Para que la generación sea idempotente también a nivel base, `database/schema.sql` incluye el índice único `dose_reminder_scheduled_key`; en una base ya creada hay que aplicarlo a mano:

```sql
-- Antes: si devuelve filas, hay dosis duplicadas que depurar o el índice falla
SELECT reminder_id, scheduled_at, count(*) FROM dose GROUP BY 1, 2 HAVING count(*) > 1;

CREATE UNIQUE INDEX dose_reminder_scheduled_key ON dose (reminder_id, scheduled_at);
```

#### Omisión automática de tomas (RN-04)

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
- **Tomas con un `scheduledAt` ya vencido al crearse:** ni `POST /doses/register` (rechaza las anteriores a ahora - 5 minutos; ver [Reglas y errores de `POST /doses/register`](#reglas-y-errores-de-post-dosesregister)) ni la generación automática las crean. Una toma creada dentro de ese margen se trata como cualquier otra: si no se confirma, el job la pasa a `SKIPPED` cuando se cumple la ventana de omisión (2 horas desde su horario, por defecto).
- **Cambio para el frontend:** `PUT /doses/{id}/confirm` ahora acepta una toma `SKIPPED` de hoy o ayer. Con el job activo, una toma `PENDING` anterior a ayer ya no se puede confirmar: el job la pasa a `SKIPPED` y, fuera de la ventana, el `confirm` da 409. Y deshacer una toma que sigue vencida no sirve: el job la vuelve a omitir (ver `PUT /doses/{id}/undo`).

#### Push de recordatorios (RF-06, CU-05)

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
  - Falta migrar de `setToken` a `setFid` (deprecado en firebase-admin 9.10.0; sigue funcionando).
- **Tomas cargadas con `POST /doses/register`:** reciben push igual que las generadas automáticamente, cuando pasa la demora, la toma sigue `PENDING` y está dentro de la ventana de recuperación.
- **Un solo token por usuario:** hay un único `fcm_token` por usuario. Si alguien tiene la sesión abierta en dos celulares y cierra sesión en uno, pierde el push hasta que el otro vuelva a mandar el token con `PUT /users/me/fcm-token`. Vale igual para pacientes y tutores.
- **Frontend:** en Android, la app registra el token de push con `PUT /users/me/fcm-token` para `PATIENT` y `CAREGIVER` (en iOS todavía no), pide el permiso de notificaciones y crea el canal de Android; el tutor, al tocar el aviso, navega al paciente usando `data.patientId` (el `data.type` es `DOSE_REMINDER_CAREGIVER`). El teléfono del tutor necesita una build con EAS que incluya estos cambios. El médico todavía no registra el token.
- **Operación:** se enciende con `MEDTRACKER_PUSH_ENABLED=true`. Para corridas locales o pruebas contra la base compartida, dejarlo apagado o limitarlo con `MEDTRACKER_PUSH_ALLOWED_USER_IDS`. El job consulta la base en cada intervalo y puede impedir que Neon se suspenda por inactividad.

#### Aviso de la decisión sobre el pedido de médico

Un segundo job (`DoctorRequestPushScheduler`) avisa por push a la persona cuando su pedido de médico queda `APPROVED` o `REJECTED`. El operador decide por SQL, así que no hay gancho en la API: el job recorre `user`. **Está apagado por defecto** y es independiente de `medtracker.push.enabled`.

| Propiedad | Variable de entorno | Por defecto | Qué hace |
|---|---|---|---|
| `medtracker.push.doctor-request.enabled` | `MEDTRACKER_PUSH_DOCTOR_REQUEST_ENABLED` | `false` | Con `true` se registra el job; sin la propiedad o con `false` no existe. |
| `medtracker.push.doctor-request.interval` | `MEDTRACKER_PUSH_DOCTOR_REQUEST_INTERVAL` | `PT5M` | Intervalo entre ejecuciones, como duración ISO-8601. |

Usa además `medtracker.push.provider`, las propiedades de FCM y `medtracker.push.allowed-user-ids` (vacío = todos).

> **PELIGRO: avisos reales.** Con `provider=fcm`, el job encendido y `allowed-user-ids` vacío se envían avisos REALES. Con `provider=log` las decisiones quedan marcadas como avisadas sin entregar nada y no se reintentan al cambiar a `fcm`.

- **Qué está pendiente:** el par (`doctor_request_status`, `doctor_requested_at`) distinto del par ya avisado (`doctor_request_notified_status`, `doctor_request_notified_for`). Así un reenvío vuelto a rechazar y una revocación se avisan sin que la API ni los bloques b, c y e toquen las marcas. El bloque d las completa para no avisar.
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
  - El logout borra el `fcm_token` y solo las pantallas del paciente y del tutor lo vuelven a registrar: una revocación posterior no llega a un médico que cerró sesión (el frontend debería registrar el token también como `DOCTOR`).
  - La decisión puede cambiar entre la reserva y el envío: puede salir un aviso desactualizado, que el ciclo siguiente corrige.
  - La reserva, la restauración y la limpieza del token esperan el `FOR UPDATE` de un operador que tenga una transacción abierta.
  - Si la app se apaga entre la reserva y el envío, el aviso se pierde, y un ciclo puede superar la espera de apagado.
  - Un `Error` en el envío restaura las marcas pero corta el ciclo (igual que el job de tomas).
  - El job consulta la base en cada intervalo y puede impedir que Neon se suspenda por inactividad.
  - Las decisiones tomadas entre la migración y el encendido se avisan al encender.
  - Falta que el frontend trate `data.type=DOCTOR_REQUEST` al tocar el aviso.
  - Las consultas nuevas no se probaron contra una base real.

---

### Requerimientos funcionales

| ID | Descripción |
|---|---|
| RF-01 | El sistema debe permitir el registro de un nuevo usuario. |
| RF-02 | El sistema debe permitir el inicio de sesión de un usuario registrado. |
| RF-03 | El sistema debe permitir seleccionar un medicamento del catálogo (o darlo de alta si no existe) con nombre y forma de administración. |
| RF-04 | El sistema debe permitir crear un tratamiento asociando un medicamento a un usuario, con su dosis y frecuencia particular. |
| RF-05 | El sistema debe permitir configurar uno o más horarios de recordatorio por tratamiento. |
| RF-06 | El sistema debe enviar una notificación push al paciente y a sus tutores vinculados cuando una toma sigue pendiente pasada una demora configurable (15 minutos por defecto; 0 = a la hora de la toma); no envía nada si ya fue confirmada u omitida. Ver [Push de recordatorios](#push-de-recordatorios-rf-06-cu-05). |
| RF-07 | El sistema debe permitir al usuario confirmar o marcar como omitida una toma de medicamento. |
| RF-08 | El sistema debe registrar el historial de tomas (confirmadas, omitidas, pendientes). |
| RF-09 | El sistema debe mostrar estadísticas o indicadores de adherencia al tratamiento. |
| RF-10 | El sistema debe permitir editar o eliminar un tratamiento existente. |
| RF-11 | El sistema debe permitir editar o eliminar un recordatorio. |
| RF-12 | El sistema debe permitir agendar una cita médica entre un paciente y un médico, con fecha, hora y motivo. Cada cita dura 30 minutos y un médico no puede tener dos superpuestas. |
| RF-13 | El sistema debe permitir a un paciente ver su historial médico (diagnósticos y observaciones registradas). |
| RF-14 | El sistema debe permitir a un paciente buscar a un tutor por su email exacto y enviarle una solicitud de vínculo, que el tutor acepta o rechaza; el paciente puede cancelarla mientras está pendiente y cualquiera de los dos puede cortar el vínculo en cualquier momento. Ver [Solicitudes de vínculo](#solicitudes-de-vínculo-tutor-paciente). |

### Requerimientos no funcionales

| ID | Descripción |
|---|---|
| RNF-01 | La aplicación debe funcionar en dispositivos Android e iOS. |
| RNF-02 | El tiempo máximo hasta que el servidor despacha el push, respecto del horario de la toma, es la demora configurada más el intervalo del job (con los valores por defecto, 15 + 1 = 16 minutos), más lo que tarde el propio ciclo (depende de la cantidad de tomas del lote y de la latencia del proveedor). No incluye la entrega del proveedor al dispositivo. Ese máximo no vale si hay más de 200 candidatos o si el ciclo se corta a los 45 s: el resto espera ciclos siguientes. El aviso al tutor sale en el mismo ciclo, después de los de los pacientes; si el ciclo corta por su tope de tiempo, se reintenta en el siguiente mientras la toma siga `PENDING` dentro de la ventana, y si la ventana pasa, se pierde. |
| RNF-03 | La comunicación entre app y backend debe realizarse mediante HTTPS. |
| RNF-04 | Los datos sensibles del usuario deben almacenarse de forma segura (contraseñas hasheadas, no texto plano). |
| RNF-05 | El sistema debe soportar operación offline parcial: ver los datos ya cargados y registrar tomas sin conexión, que se envían al servidor (con la hora real) cuando vuelve la conexión. |

---

## Reglas de negocio

- **RN-01:** Un usuario solo puede ver y gestionar sus propios tratamientos y recordatorios. Además, un tutor vinculado gestiona los de su paciente (ver RF-14).
- **RN-02:** Un tratamiento debe tener al menos un horario de recordatorio asociado para estar activo.
- **RN-03:** Una toma no puede confirmarse más de una vez para el mismo horario programado. *(implementado: `DoseService.changeStatus` solo permite el cambio de estado si la dosis sigue en `PENDING`; la única excepción es confirmar una `SKIPPED` de hoy o ayer, ver `PUT /doses/{id}/confirm`)*
- **RN-04:** Si una toma no se confirma ni se marca como omitida dentro de una ventana de tiempo determinada (ej. 2 horas después del horario), se marca automáticamente como **omitida**. *(implementado: job `DoseAutoSkipScheduler`; ver la sección "Omisión automática de tomas (RN-04)")*
- **RN-05:** El porcentaje de adherencia de un tratamiento se calcula como `(dosis en estado confirmed / dosis totales generadas en el período) × 100`, sobre el período que el usuario seleccione en el historial. *(implementado en `GET /doses/user/{userId}/adherence`; el denominador cuenta las confirmadas, las omitidas y las pendientes ya vencidas; las pendientes futuras se informan aparte)*
- **RN-06:** Un tratamiento eliminado lógicamente (`deleted_at` distinto de NULL) no genera nuevas notificaciones, pero conserva su historial.
- **RN-07:** No se pueden configurar dos recordatorios duplicados para el mismo tratamiento (mismo `treatment_id`, mismo `time` y mismo patrón: los mismos `days_of_week`, o el mismo `interval_days` con la misma `start_date`). Dos recordatorios "todos los días" (`days_of_week` e `interval_days` NULL) a la misma hora también cuentan como duplicados, y los recordatorios eliminados lógicamente no se consideran. *(implementado en `ReminderService` y reforzado en la base con un índice único parcial)*
- **RN-08:** El alta de medicamentos y tratamientos la realiza el propio paciente o su tutor/responsable (`role = PATIENT` o `CAREGIVER`); el sistema no contempla intervención directa del médico, salvo para agendar/gestionar sus propias citas (RN-09).
- **RN-09:** Una cita médica (`medical_appointment`) solo puede ser creada o modificada por el paciente involucrado o por el médico (`doctor_id`) asignado a esa cita. La cita nace `CONFIRMED` si la agenda el paciente y `PENDING` si la agenda el médico. El paciente puede dejarla en cualquier estado; el médico solo puede cancelarla (la confirma el paciente) y una cita cancelada no vuelve a cambiar. El médico accede al historial médico del paciente solo con una cita vigente `CONFIRMED` con él. Las citas duran 30 minutos y un médico no puede tener dos superpuestas (cuentan las vigentes y no canceladas de pacientes que no estén dados de baja).



---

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

El motor de base de datos es PostgreSQL, hosteado en [Neon](#tecnologías). El esquema (`database/schema.sql`) se genera a partir del [diccionario de datos](#diccionario-de-datos) y puede aplicarse sobre una instancia de Neon por dos vías:

- **SQL Editor de Neon:** el contenido de `database/schema.sql` se copia y ejecuta directamente desde la consola web del proyecto, sin requerir herramientas adicionales.
- **`psql` local:** utilizando el connection string del proyecto, definido como variable `DATABASE_URL` en un archivo `database/.env.local` no versionado, el esquema se aplica con:
  ```bash
  set -a && source database/.env.local && set +a
  psql "$DATABASE_URL" -f database/schema.sql
  ```
  El valor de `DATABASE_URL` debe declararse entre comillas, ya que el parámetro `channel_binding` de la cadena de conexión de Neon incluye un `&` que, sin comillas, bash interpreta como operador de segundo plano.

### Cambios de esquema sobre una base ya creada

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

**3. Índice único de dosis.** `dose_reminder_scheduled_key` sobre `dose (reminder_id, scheduled_at)` hace idempotente la generación de dosis (job de medianoche, arranque de la aplicación y alta de recordatorios). Su SQL y el chequeo previo están en la sección de la API, justo antes de [Omisión automática de tomas (RN-04)](#omisión-automática-de-tomas-rn-04).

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

- **Cómo funciona.** `POST /auth/login` devuelve además `refreshToken` y `refreshExpiresIn` (segundos). `POST /auth/refresh` con `{refreshToken}` revoca ese token y devuelve un par nuevo (access + refresh con otra ventana completa): la sesión se cierra tras 48 h sin uso. `POST /auth/logout` revoca el token enviado. Detalle de códigos en la tabla de endpoints.
- **Reuso.** Presentar un refresh token ya rotado se toma como robo: se revocan todos los refresh tokens del usuario (en todos sus dispositivos) y se responde 401. Por eso el cliente debe hacer un solo refresh a la vez; dos simultáneos con el mismo token hacen que uno gane y el otro cierre la sesión. Un token cerrado con logout o revocado por la baja, en cambio, responde 401 sin cerrar las demás sesiones.
- **Revalidación.** Un refresh con un token vigente lee el usuario de la base: si fue dado de baja sin que se revocara ese token (por ejemplo, a mano en la base) responde 401 y se revocan sus tokens. La [baja por la API](#baja-de-la-propia-cuenta) ya los revoca, así que ahí el 401 es el de un token revocado. El rol del access token nuevo sale de la base, no del token viejo.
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

1. Migrar (la entidad mapea las columnas y `ddl-auto=validate` las exige). Desde acá usar el bloque d nuevo.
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

La reversión está en `database/rollback-doctor-request-notified.sql`: primero se vuelve a la versión anterior de la aplicación y del bloque d, y después se corre. Se pierde qué decisiones se avisaron. Antes de correr `rollback-doctor-request.sql` conviene correr este, o las dos columnas quedan sin uso.

---

## Casos de uso

### CU-01: Registrar usuario

- **Actor:** Usuario no registrado
- **Precondición:** El usuario no tiene una cuenta previa.
- **Flujo principal:**
  1. El usuario abre la app y selecciona "Registrarse".
  2. Ingresa nombre, email y contraseña.
  3. El sistema valida que el email no esté registrado previamente.
  4. El sistema crea la cuenta y almacena la contraseña hasheada.
  5. El sistema redirige al usuario a la pantalla principal (o de login).
- **Flujos alternativos:**
  - **3a.** El email ya existe → el sistema muestra un mensaje de error y solicita otro email.
  - **2a.** Algún campo obligatorio falta o tiene formato inválido → el sistema muestra validación en el formulario.
- **Postcondición:** El usuario queda registrado en la base de datos.

---

### CU-02: Iniciar sesión

- **Actor:** Usuario registrado
- **Precondición:** El usuario tiene una cuenta creada.
- **Flujo principal:**
  1. El usuario ingresa email y contraseña.
  2. El sistema valida las credenciales.
  3. El sistema genera un token de sesión (JWT u otro mecanismo).
  4. El usuario accede a la pantalla principal con sus medicamentos.
- **Flujos alternativos:**
  - **2a.** Credenciales incorrectas → el sistema muestra mensaje de error sin especificar si el error es el email o la contraseña (por seguridad).
  - **2b.** Usuario bloqueado tras múltiples intentos fallidos → el sistema informa el bloqueo temporal.
- **Postcondición:** El usuario queda autenticado y puede operar en la app.

---

### CU-03: Agregar tratamiento

- **Actor:** Usuario autenticado
- **Precondición:** El usuario inició sesión.
- **Flujo principal:**
  1. El usuario accede a "Agregar tratamiento".
  2. Busca y selecciona un medicamento existente en el catálogo.
  3. Completa la dosis y frecuencia particular para su caso.
  4. El sistema crea el tratamiento, asociando el medicamento al usuario con esos datos.
  5. El sistema solicita configurar al menos un horario de recordatorio.
- **Flujos alternativos:**
  - **2a.** El medicamento buscado no existe en el catálogo → el usuario puede darlo de alta (nombre y forma de administración) y continuar con el flujo.
  - **3a.** Campos obligatorios incompletos (dosis, frecuencia) → el sistema no permite continuar y marca los errores.
  - **5a.** El usuario cancela la configuración de horario → el tratamiento queda guardado pero inactivo (sin recordatorios) hasta que se configure uno (RN-02).
- **Postcondición:** El tratamiento queda registrado y disponible para configurar recordatorios.

---

### CU-04: Configurar recordatorio

- **Actor:** Usuario autenticado
- **Precondición:** Existe al menos un tratamiento cargado.
- **Flujo principal:**
  1. El usuario selecciona un tratamiento existente.
  2. Selecciona "Agregar recordatorio".
  3. Define una hora del día, opcionalmente los días de la semana en que aplica (o "todos los días"), y un mensaje.
  4. El sistema valida que no exista un recordatorio duplicado para ese tratamiento, misma hora y mismos días (RN-07).
  5. El sistema guarda el `reminder` como patrón recurrente.
- **Flujos alternativos:**
  - **4a.** El recordatorio ya existe para ese tratamiento, esa hora y esos días → el sistema rechaza la creación y muestra un aviso.
- **Postcondición:** El `reminder` queda guardado y, mientras el tratamiento esté vigente, generará una `dose` por cada ocurrencia (ver CU-05).

---

### CU-05: Recibir notificación de recordatorio

- **Actor:** Sistema (proceso automático) / Paciente / Tutor
- **Precondición:** Existe un `reminder` activo cuyo `time` (y `days_of_week`, si aplica) se cumple hoy, dentro del rango vigente del tratamiento.
- **Flujo principal:**
  1. Un proceso automático (ej. un job diario) recorre los `reminder` activos y, para cada uno que corresponda hoy, genera la `dose` de ese día en estado `PENDING`.
  2. Pasada la demora configurada desde `scheduled_at` (15 minutos por defecto), si la `dose` sigue `PENDING`, el backend reserva la `notification` para el paciente dueño del tratamiento y le envía el push mediante FCM. Después, en el mismo ciclo, hace lo mismo con cada tutor con vínculo vigente, con un aviso que solo nombra al paciente.
  3. Cada destinatario recibe la notificación en su dispositivo.
- **Flujos alternativos:**
  - **2a.** Falla el envío del push a un destinatario. Token inválido (FCM lo rechaza): se limpia el `fcm_token` de ese destinatario y no queda su `notification`. Error transitorio (sin conexión, proveedor caído, etc.): no queda su `notification` y el ciclo siguiente reintenta mientras la toma siga dentro de la ventana de recuperación. Los demás destinatarios no se ven afectados.
  - **2b.** Destinatario sin token: no se le envía nada. Que el paciente no tenga token no impide el aviso a sus tutores.
- **Postcondición:** Queda un registro de `dose` pendiente para ese día y, por cada envío exitoso, queda una `notification` de esa toma para ese destinatario y el aviso le llega. *(Nota: las `dose` se generan día a día a partir del patrón del `reminder`, no se insertan todas de una vez al crear el tratamiento.)*

---

### CU-06: Confirmar toma de medicamento

- **Actor:** Usuario autenticado
- **Precondición:** Existe una `dose` en estado `PENDING`.
- **Flujo principal:**
  1. El usuario abre la notificación o accede desde la app a "Tomas pendientes".
  2. Selecciona la toma correspondiente y confirma que la realizó.
  3. El sistema actualiza el estado a `CONFIRMED` y registra la fecha/hora real.
- **Flujos alternativos:**
  - **2a.** El usuario marca la toma como omitida en lugar de confirmarla → el estado pasa a `SKIPPED`.
  - **2b.** El usuario no realiza ninguna acción dentro de la ventana de tiempo definida → el sistema marca automáticamente la toma como `SKIPPED` (RN-04).
- **Postcondición:** La toma queda `CONFIRMED` o `SKIPPED` y pasa a formar parte del historial. El estado no es necesariamente definitivo: en tomas de hoy o ayer, `PUT /doses/{id}/undo` la vuelve a `PENDING` y `PUT /doses/{id}/confirm` acepta una `SKIPPED`.

---

### CU-07: Ver historial y adherencia

- **Actor:** Usuario autenticado
- **Precondición:** Existen tomas registradas (confirmadas y/o omitidas).
- **Flujo principal:**
  1. El usuario accede a la sección "Historial" o "Estadísticas".
  2. El sistema calcula el porcentaje de adherencia según RN-05, sobre el período seleccionado.
  3. El sistema muestra el listado de tomas y el indicador de adherencia.
- **Flujos alternativos:**
  - **1a.** No hay tomas registradas en el período seleccionado → el sistema muestra un estado vacío con mensaje informativo.
- **Postcondición:** El usuario visualiza su nivel de cumplimiento del tratamiento.

---

### CU-08: Editar o eliminar tratamiento

- **Actor:** Usuario autenticado
- **Precondición:** El tratamiento existe y pertenece al usuario.
- **Flujo principal:**
  1. El usuario selecciona un tratamiento existente.
  2. Elige "Editar" y modifica los campos necesarios (dosis, frecuencia, fechas), o elige "Eliminar".
  3. Si edita: el sistema guarda los cambios.
  4. Si elimina: el sistema completa `deleted_at` del tratamiento (eliminación lógica) y desactiva sus horarios asociados (RN-06).
- **Flujos alternativos:**
  - **2a.** El usuario intenta eliminar un tratamiento con tomas históricas → el sistema conserva el historial y solo inactiva el registro (no elimina físicamente, para no perder trazabilidad).
- **Postcondición:** El tratamiento queda actualizado o inactivo, sin afectar el historial ya generado.

---

### CU-09: Agendar cita médica

- **Actor:** Usuario autenticado (paciente)
- **Precondición:** El usuario tiene una cuenta creada.
- **Flujo principal:**
  1. El paciente accede a "Agendar cita" y busca un médico (`user` con `role` correspondiente).
  2. Define fecha, hora y motivo de la cita.
  3. El sistema crea la `medical_appointment` con estado `CONFIRMED`.
- **Flujos alternativos:**
  - **2a.** Campos obligatorios incompletos → el sistema no permite continuar.
  - **3a.** Si la cita la agenda el médico, queda en estado `PENDING` hasta que el paciente la confirme.
  - **3b.** El médico ya tiene una cita a menos de 30 minutos de ese horario → el sistema no la crea e informa "El médico ya tiene una cita en ese horario; las citas duran 30 minutos".
- **Postcondición:** La cita queda registrada y visible tanto para el paciente como para el médico. Solo con la cita `CONFIRMED` el médico accede al historial médico del paciente.

---

### CU-10: Ver historial médico

- **Actor:** Usuario autenticado (paciente)
- **Precondición:** Existen registros de `medical_history` para el paciente.
- **Flujo principal:**
  1. El paciente accede a la sección "Historial médico".
  2. El sistema lista sus registros (`diagnosis`, `notes`, `record_date`) ordenados por fecha.
- **Flujos alternativos:**
  - **1a.** No hay registros → el sistema muestra un estado vacío.
- **Postcondición:** El paciente visualiza su historial médico completo.

---

### CU-11: Pedir ser médico

- **Actor:** Usuario autenticado (paciente)
- **Precondición:** El usuario tiene una cuenta con rol `PATIENT`.
- **Flujo principal:**
  1. El paciente envía su especialidad y su matrícula (nacional o provincial).
  2. El sistema valida los datos y guarda el pedido como `PENDING`.
  3. Un operador verifica la matrícula en el registro público.
  4. El operador aprueba el pedido: el usuario pasa a tener rol `DOCTOR`, se cancelan sus citas activas como paciente y se dan de baja sus solicitudes y vínculos de tutor.
- **Flujos alternativos:**
  - **1a.** El usuario no es paciente → el sistema responde "Solo un paciente puede pedir ser médico".
  - **2a.** Algún dato falta o no es válido → el sistema informa los campos inválidos y no guarda el pedido.
  - **2b.** Demasiados envíos seguidos → el sistema bloquea nuevos envíos durante 15 minutos.
  - **4a.** El operador no puede verificar la matrícula → rechaza el pedido (`REJECTED`) indicando el motivo; el usuario sigue siendo paciente, ve el motivo y puede volver a enviarlo.
  - **4b.** Con el aviso encendido y un token registrado, el sistema avisa por push la aprobación, el rechazo o la revocación, sin el motivo.
- **Postcondición:** El usuario queda como médico aprobado, con su especialidad y matrícula visibles en el listado de médicos.

---

### CU-12: Vincular un tutor

- **Actor:** Paciente / Tutor
- **Precondición:** Los dos tienen una cuenta vigente, con rol `PATIENT` y `CAREGIVER`, y no hay un vínculo activo entre ellos.
- **Flujo principal:**
  1. El paciente busca al tutor por su email exacto.
  2. El sistema muestra el nombre del tutor encontrado.
  3. El paciente le envía la solicitud y el sistema la guarda como `PENDING`.
  4. El tutor revisa sus solicitudes recibidas y acepta la del paciente.
  5. El sistema marca la solicitud como `ACCEPTED` y crea el vínculo.
- **Flujos alternativos:**
  - **1a.** El email no existe o no es de un tutor vigente → el sistema no muestra resultados, sin distinguir entre los dos casos.
  - **3a.** Ya hay una solicitud pendiente o un vínculo activo con ese tutor → el sistema la rechaza (409).
  - **3b.** Demasiadas búsquedas o envíos seguidos → el sistema los bloquea temporalmente.
  - **4a.** El tutor rechaza la solicitud → queda `REJECTED`, sin vínculo; el paciente puede volver a enviarla.
  - **4b.** El paciente cancela la solicitud antes de la respuesta → se da de baja y el tutor deja de verla.
  - **5a.** El paciente ya no está vigente o cambió de rol → el sistema no crea el vínculo (404 si la solicitud ya se dio de baja, como al darse de baja la cuenta o al aprobarlo como médico; 409 si sigue pendiente). Si es el tutor el que está dado de baja o cambió de rol, tampoco lo crea (401 o 403).
- **Postcondición:** El tutor puede gestionar los tratamientos, recordatorios y tomas del paciente. Cualquiera de los dos puede cortar el vínculo en cualquier momento; para restablecerlo hace falta una nueva solicitud aceptada.

---
