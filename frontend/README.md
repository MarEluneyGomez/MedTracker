# Frontend - MedTracker

App móvil del sistema de seguimiento de medicación, construida con **React Native** sobre **Expo** y **TypeScript**.

## Estado actual

App armada con Expo SDK 58: cliente de API con sesión renovable, navegación según el rol, notificaciones locales y push, y las pantallas de los tres roles. El paciente tiene "Hoy" con las tomas del día, tratamientos y horarios, el historial con la adherencia, citas, historial médico, tutores y el pedido para ser médico; el tutor, sus pacientes y las solicitudes de vínculo; el médico, sus citas, sus pacientes y el historial médico de cada uno. Ver [`/docs/arquitectura.md`](../docs/arquitectura.md) para la justificación de por qué se eligió React Native (RNF-01: una misma base de código para Android e iOS).

Al abrir la app sin sesión se ve la pantalla de bienvenida, con las opciones de iniciar sesión (CU-02) o crear una cuenta (CU-01). Al iniciar sesión se ven las pestañas que corresponden al rol:

- **Paciente:** Hoy, Tratamientos, Historial, Citas y Perfil.
- **Tutor:** Pacientes y Perfil.
- **Médico:** Citas, Pacientes y Perfil.

## Registro e inicio de sesión

Las dos pantallas usan el backend real, así que necesitan el backend corriendo (ver [Conexión con el backend](#conexión-con-el-backend)).

- **Registro** (`POST /users/register`): pide nombre, email, contraseña (con su repetición) y rol, y valida los datos antes de enviarlos. La contraseña sigue la misma regla que el backend: entre 8 y 72 caracteres, con al menos una letra y un número. El registro no devuelve token, así que después la app inicia sesión sola con los mismos datos. Quien elige "Médico" completa además su matrícula y la cuenta se crea como paciente con el pedido ya enviado (ver [Pedido para ser médico](#pedido-para-ser-médico)).
- **Inicio de sesión** (`POST /auth/login`): el backend devuelve un token de acceso (JWT, 24 horas) y uno de renovación (48 horas sin uso), junto con el usuario. Después de 5 intentos fallidos con el mismo email, lo bloquea por 15 minutos.
- **Cerrar sesión** (`POST /auth/logout`): el botón de Perfil está en rojo, para distinguirlo de los demás. Además de borrar la sesión del dispositivo, anula el token de renovación en el servidor.

El token de acceso se manda en cada pedido como `Authorization: Bearer <token>` (lo agrega `src/services/api.ts`); sin él, todos los endpoints salvo el login, el registro y la renovación responden 401. Cuando vence, la app pide un par nuevo con `POST /auth/refresh` y reintenta el pedido sin que el usuario se entere. Si fallan varios pedidos a la vez, se renueva una sola vez, porque el backend toma un token de renovación usado dos veces como robado y cierra todas las sesiones. Solo si la renovación es rechazada (por ejemplo, tras 48 horas sin usar la app), la app cierra la sesión, avisa "Tu sesión expiró" y vuelve a la bienvenida. Sin conexión la sesión no se cierra.

Los mensajes de error que se muestran son los que devuelve el backend (por ejemplo "Credenciales incorrectas"), que nunca incluyen detalles internos; si no manda ninguno, se usa un mensaje genérico según el código de respuesta. Si el servidor no responde en 7 segundos, se avisa que no se pudo conectar.

**Usuarios de prueba:** en la base de desarrollo hay un usuario por rol, todos con la contraseña `demo1234`:

- `paciente@demo.com`
- `tutor@demo.com`
- `medico@demo.com`

Mientras la app corre en modo desarrollo, la pantalla de inicio de sesión muestra un botón de acceso rápido para cada uno. En la app compilada para publicar esos botones no aparecen (`__DEV__`).

La sesión (usuario y tokens) se guarda cifrada en el dispositivo (`expo-secure-store`), así que se mantiene al cerrar y volver a abrir la app.

**Eliminar la cuenta** (paciente y tutor): desde Perfil, el enlace "Eliminar mi cuenta" (texto chico al pie, lejos de "Cerrar sesión", para que una persona mayor no lo toque sin querer ni lo confunda con salir de la app) abre una pantalla que explica qué se pierde y pide la contraseña actual, con una última confirmación (`POST /users/me/deactivate`). Es irreversible: el backend cancela las citas (también las pasadas), quita los vínculos con tutores, revoca todas las sesiones y no libera el email; los tratamientos, las tomas y el historial médico se conservan. Si sale bien, la app cierra la sesión local (borra los datos guardados y cancela las notificaciones) y vuelve a la bienvenida. Una contraseña incorrecta (403) o demasiados intentos (429) muestran el mensaje del backend sin cerrar la sesión. El médico no ve la opción: lo da de baja un operador, igual que el alta.

## Pedido para ser médico

El backend no deja registrarse como médico: un paciente pide serlo con su especialidad y matrícula (`PUT /users/me/doctor-request`) y un operador la verifica y aprueba o rechaza por SQL (ver [Alta de médicos](../docs/flujos-especiales.md#alta-de-médicos)). Se puede pedir de dos maneras:

- **En el registro:** al elegir "Médico" aparece el formulario de matrícula. La app crea la cuenta como paciente, inicia sesión y envía el pedido. Si la cuenta se crea pero el pedido no se puede enviar, la persona entra igual y se le avisa que puede reenviarlo desde Perfil.
- **Desde Perfil > "Quiero ser médico"** (solo pacientes).

El formulario pide especialidad, tipo de matrícula (nacional o provincial), la provincia si es provincial (de una lista de 24 con buscador, sin tildes ni mayúsculas) y el número dos veces. Valida lo mismo que el backend antes de enviar y muestra un resumen para confirmar los datos. Un aviso explica que, si lo aprueban, la cuenta pasa a ser solo de médico: se cancelan sus citas como paciente, se quitan sus tutores y deja de ver sus tratamientos y tomas.

La pantalla muestra el estado del pedido, que viene en el perfil propio (`GET /users/{id}`): en revisión (se pueden corregir los datos, y el pedido se vuelve a revisar con los nuevos) o rechazado (muestra el motivo que dejó el operador, si dejó uno, y se puede corregir y reenviar). Cuando un pedido pasa a rechazado aparece un aviso en la pestaña Perfil y en el botón "Quiero ser médico", que se va al abrir la pantalla; el teléfono recuerda qué rechazo ya se vio.

Cuando el operador decide, el backend manda un push ("Tu pedido de médico", `type=DOCTOR_REQUEST`); al tocarlo se abre esta pantalla (ver [Notificaciones](#notificaciones)).

**Cambio de rol:** la app vuelve a pedir el perfil al abrirse, al volver a primer plano, al entrar a la pantalla y cuando llega el push del pedido con la app abierta. Como el rol viaja en el token, si cambió renueva la sesión para obtener uno nuevo, y la app pasa sola a las pestañas de médico. En su Perfil, el médico aprobado ve su especialidad y su matrícula.

## Tratamientos

La pestaña Tratamientos del paciente cubre CU-03 (agregar tratamiento) y CU-08 (editar o eliminar tratamiento):

- **Lista** (`GET /treatments/user/{userId}`): cada tratamiento muestra el medicamento, la dosis y la frecuencia. Al tocarlo se despliega el detalle (forma de administración, fechas y estado) con las acciones. Se actualiza al volver a la pantalla y deslizando hacia abajo.
- **Nuevo tratamiento** (`POST /treatments/register`): el medicamento se busca en el catálogo sin distinguir mayúsculas ni tildes; si no existe, se puede agregar indicando cómo se toma (`POST /medications/register`).
- **Editar** (`PUT /treatments/{id}`): usa el mismo formulario con los datos cargados. El medicamento no se puede cambiar: para otro medicamento se crea otro tratamiento.
- **Marcar como completado** (`PUT /treatments/{id}/complete`) y **Eliminar** (`DELETE /treatments/{id}`, porque también desactiva sus recordatorios), los dos con confirmación.
- **Reabrir tratamiento** (`PUT /treatments/{id}/reopen`): aparece en los completados, por si se marcaron por error. El backend genera en el momento las tomas de hoy.
- **Estado:** "En curso", "Completado" (marcado a mano) o "Finalizado" (pasó su fecha de fin). Un tratamiento finalizado lo indica en la tarjeta ("Terminó el 25/10/2026") y deja de generar tomas; para continuarlo se edita su fecha de fin.
- **Sin horarios:** si un tratamiento en curso no tiene ningún recordatorio activo (`hasActiveReminders`, por ejemplo porque falló el guardado de los horarios), la tarjeta avisa "Sin horarios: no vas a recibir recordatorios" y al tocarlo lleva a Horarios. Se compara contra `false` para que una copia guardada de antes de este campo no muestre el aviso por error.

La dosis y la frecuencia se eligen con opciones (cantidad y unidad; "Cada 8 horas", "Cada 1 día", "Varias veces por día" de 2 a 6, u otra a medida) y se guardan como texto con un formato fijo, por ejemplo "2 comprimidos", "Cada 8 horas" o "3 veces por día". Así se pueden volver a leer al editar y calcular los horarios. Las fechas se eligen con un calendario propio (`react-native-calendars`) que sigue la estética de la app; la fecha de fin es opcional y se guarda al final del día, para que el último día también cuente.

## Horarios (recordatorios)

Cubre CU-04 (configurar recordatorio) y RF-11 (editar o eliminar un recordatorio). En el backend, un recordatorio es una hora del día que se repite todos los días, en ciertos días de la semana o cada N días desde una fecha: "Cada 8 horas" son tres recordatorios. Para que la frecuencia y los horarios no se contradigan, **la frecuencia decide cómo se cargan**:

- **Fija**: se elige solo la primera toma del día (y el día, si es una vez por semana) y la app calcula el resto. Por ejemplo, cada 8 horas desde las 08:00 da 08:00, 16:00 y 00:00. Incluye cada N horas si N divide 24, y las frecuencias de días enteros: cada 1 día, cada 2 días, cada 48 horas, cada 1 semana, cada 2 semanas... Los intervalos de varios días se cuentan desde la fecha de inicio del tratamiento.
- **Libre** ("N veces por día"): se elige la hora de cada toma, con una propuesta repartida entre las 08:00 y las 20:00.
- **A mano** (cada 5 horas, cada 36 horas...): las tomas caen a horas distintas cada día, así que no se calculan automáticamente. Los horarios se agregan, editan y eliminan uno por uno, con sus días.

Los horarios se eligen en el mismo formulario del tratamiento, al crearlo y al editarlo, y también desde la pantalla **Horarios** de cada tratamiento. Ahí se ve si ya está todo guardado y aparece un aviso si los horarios guardados no coinciden con la frecuencia, por ejemplo después de cambiarla. La hora se elige con botones + y − o escribiéndola.

Al guardar no se borra y se crea todo de nuevo: los horarios que no cambian se conservan, los que cambian se editan (el backend mueve la toma pendiente de hoy, si el nuevo horario sigue incluyendo hoy) y recién lo que sobra se elimina y lo que falta se crea. Así se conserva el historial de tomas y el backend nunca rechaza un horario como duplicado (RN-07). El texto del recordatorio lo arma la app, por ejemplo "Tomar 400 mg de Ibuprofeno".

El día de inicio del tratamiento no se generan tomas anteriores a la primera toma, ni anteriores al momento de la carga si empieza hoy: la app lo indica al backend con `startTime`. Así, un tratamiento cargado a la tarde no muestra como atrasadas las tomas de la mañana. Una vez que el tratamiento empezó, `startTime` no se recalcula al editarlo, porque forma parte del historial.

Endpoints: `GET /reminders`, `GET /reminders/treatment/{treatmentId}`, `GET /reminders/{id}`, `POST /reminders/register`, `PUT /reminders/{id}` y `DELETE /reminders/{id}`.

## Hoy (tomas del día)

Cubre CU-06 (confirmar toma) y RF-07. La pestaña Hoy muestra las tomas del día ordenadas por hora (`GET /doses/user/{userId}`, sin fecha: el backend usa el día de hoy de su zona horaria), con un resumen ("Tomaste 2 de 5") y una barra de progreso. Cada toma muestra la hora, el medicamento, la dosis y su estado con ícono y texto:

- **Pendiente** o **Atrasada** (si la hora ya pasó): botones "La tomé" (`PUT /doses/{id}/confirm`) y "No la tomé" (`PUT /doses/{id}/skip`).
- **Tomada a las HH:MM**: botón "Deshacer" (`PUT /doses/{id}/undo`), que el backend permite para las tomas de hoy y de ayer.
- **No tomada**: botón "La tomé". El backend marca como omitidas las tomas pendientes que pasaron hace más de 2 horas (RN-04) y permite confirmar una omitida de hoy o de ayer, así que quien se la tomó tarde la registra con un toque.

Ninguna acción pide confirmación porque todas se pueden revertir. La toma solo trae su recordatorio, así que el medicamento y la dosis se buscan cruzando recordatorios, tratamientos y medicamentos, que se piden en paralelo. Al confirmar, omitir o deshacer se actualiza solo esa toma con la respuesta del backend, sin recargar la pantalla.

## Historial y adherencia

Cubre CU-07, RF-08 y RF-09. La pestaña Historial trae todas las tomas del usuario (`GET /doses`) y permite elegir el período: 7 días (hoy y los 6 anteriores), 30 días o todo. Para el período elegido muestra:

- **Adherencia general** según RN-05 (tomas confirmadas sobre tomas generadas), con el porcentaje, "Tomaste X de Y tomas", una barra y un nivel con ícono y texto: buena desde el 80 %, umbral habitual en salud; regular entre 50 % y 79 %; baja debajo de 50 %.
- **Adherencia por tratamiento**.
- **Detalle por día**, del más reciente al más viejo, con el estado de cada toma.

Cuentan las tomas ya marcadas, aunque se hayan marcado antes de hora, y las pendientes cuya hora ya pasó: una toma que todavía no toca no es un incumplimiento. El backend no devuelve las tomas de tratamientos o recordatorios eliminados, así que no aparecen en el historial; las de tratamientos completados sí. El cálculo se hace en la app (`src/utils/adherence.ts`), así que cambiar de período no vuelve a pedir datos.

## Tutores

El tutor ve en la pestaña **Pacientes** a los pacientes vinculados con él (`GET /caregiver-links/caregiver/{id}`, con el nombre de cada uno del perfil reducido). Al tocar uno se abre, encima, una pantalla con su nombre arriba y sus pestañas **Hoy, Tratamientos e Historial**: las mismas pantallas del paciente, con los datos de ese paciente. Puede hacer lo mismo que el paciente (marcar tomas, crear y editar tratamientos y horarios, ver la adherencia), como permite el backend (RN-08); no ve citas ni historial médico.

- **Paciente activo:** las pantallas no usan el usuario de la sesión sino `useActivePatient()` (`src/context/ActivePatientContext.tsx`): el propio usuario, o el paciente elegido por el tutor, que lo provee `ActivePatientProvider` en sus pestañas.
- **Historial:** para un tutor `GET /doses` trae las tomas de todos sus pacientes, así que se filtran las del paciente elegido a través de sus tratamientos.
- **Notificaciones:** se programan solo para el propio paciente; lo que hace un tutor no programa recordatorios en su celular.
- **Textos:** en tercera persona para el tutor ("Tomó 1 de 3", "La tomó").
- **Vincular a un tutor:** el vínculo nace de una solicitud del paciente que el tutor acepta (`/caregiver-requests`). Mientras está pendiente, el tutor no ve nada del paciente.
  - El paciente, desde Perfil > "Mis tutores" > **Agregar tutor**, escribe el email con el que el tutor creó su cuenta (`POST /caregiver-requests/caregiver-search`, que devuelve solo el nombre, nunca el email) y le envía la solicitud (`POST /caregiver-requests`). Si el email cambia, el resultado anterior desaparece, así no queda el nombre de otra persona con el botón de enviar.
  - En "Mis tutores" ve sus **Solicitudes enviadas** (`GET /caregiver-requests/outgoing`): las pendientes, que puede cancelar con confirmación (`DELETE /caregiver-requests/{caregiverId}`), y las rechazadas, que puede volver a enviar.
  - El tutor ve las **Solicitudes nuevas** arriba de su lista de pacientes (`GET /caregiver-requests/incoming`) y las acepta (`PUT /caregiver-requests/{patientId}/accept`) o las rechaza con confirmación (`PUT /caregiver-requests/{patientId}/reject`). Al aceptar, el paciente pasa a su lista.
  - **Aviso de solicitudes nuevas:** la pestaña Pacientes del tutor muestra cuántas hay. Se actualiza al abrir la app, al volver a primer plano y cada vez que la lista carga, acepta o rechaza.
  - El backend permite 10 búsquedas y 5 envíos cada 15 minutos por paciente; al pasarse, la app muestra su mensaje.
- **Quitar un vínculo:** lo puede hacer cualquiera de los dos (`DELETE /caregiver-links/{caregiverId}/{patientId}`), siempre con confirmación. El paciente, desde Perfil > "Mis tutores", ve a sus tutores (`GET /caregiver-links/patient/{id}`) con lo que pueden y no pueden ver, y puede quitar a cualquiera. El tutor, desde su lista de pacientes, puede "Dejar de cuidar" a uno.

## Citas

Cubre parte de CU-09 del lado del paciente. La pestaña Citas lista las citas propias (`GET /medical-appointments`) con el nombre del médico, que sale de la lista de médicos (`GET /users?role=DOCTOR`), en dos grupos:

- **Próximas:** no canceladas y con fecha futura, de la más cercana a la más lejana. Las que agendó el médico dicen "Esperando tu confirmación" y tienen el botón **Confirmar** (`PUT /medical-appointments/{id}/status?status=CONFIRMED`): hasta que el paciente confirma, el médico no puede ver su historial médico. Todas tienen **Cancelar cita** (`status=CANCELLED`), que pide confirmación porque una cita cancelada no se puede reabrir.
- **Anteriores y canceladas:** de la más reciente a la más vieja, solo de lectura. Una pendiente que ya pasó dice "No se confirmó".

**Aviso de citas por confirmar:** la pestaña Citas del paciente muestra cuántas citas agendadas por el médico esperan su confirmación y todavía no pasaron. La cuenta se actualiza al abrir la app, al volver a primer plano y cada vez que la pantalla de Citas carga, confirma o cancela, así baja en el momento.

El médico ve la misma pestaña con sus citas, solo las que tiene como médico (las que sacó como paciente antes de que lo aprobaran no aparecen): el nombre del paciente aparece recién cuando el paciente confirma (antes, el backend no lo informa y se muestra "Paciente sin confirmar"), las pendientes dicen "Esperando que el paciente confirme" y solo puede cancelarlas, porque confirmar es del paciente.

**Nueva cita** (solo el paciente): busca al médico por nombre, especialidad o número de matrícula (sin tildes ni mayúsculas; la matrícula, sin importar guiones ni espacios y solo si se escribió algún número; hasta 5 resultados y nada con el buscador vacío), ve la especialidad y la matrícula de cada uno si están aprobadas, y lo elige por su id, así dos médicos con el mismo nombre no se confunden; elige la fecha (de hoy en adelante) y la hora entre turnos de 30 minutos de 08:00 a 17:30 (si es hoy, solo los que no pasaron), y escribe el motivo (hasta 255 caracteres). Avisa que agendar le da al médico acceso al historial médico. La cita nace confirmada (`POST /medical-appointments/register`). Si el médico ya tiene otra cita a menos de 30 minutos, el backend responde 409 y se muestra su mensaje. El backend no informa los turnos libres, así que la app no puede ocultar los ocupados.

## Historial médico

Cubre RF-13 y CU-10. Desde Perfil, el paciente abre "Mi historial médico": los diagnósticos y observaciones que cargó su médico (`GET /medical-histories/patient/{id}`), del más reciente al más viejo, con la fecha. Es de solo lectura: el historial lo carga el médico, al que el backend le da acceso solo con una cita confirmada por el paciente. El botón aparece solo para pacientes. El backend también deja que el paciente cargue entradas en su propio historial, pero la app no lo ofrece, para que el historial siga siendo lo que cargaron los médicos.

Cada entrada dice quién la cargó (`authorName` y `authorRole`): "Cargado por" y el nombre del médico, "Cargado por vos" si la cargó quien la está viendo, o "Cargado por el paciente". Las entradas anteriores a que el backend guardara el autor vienen sin él y no muestran esa línea. Un médico ve también las entradas que cargaron otros médicos del paciente, con su nombre.

**Aviso de registros nuevos:** cuando un médico carga una entrada, el paciente ve un número en la pestaña Perfil (sumado al aviso de pedido de médico rechazado, si lo hay), un punto rojo en "Mi historial médico" y la etiqueta **Nuevo** en cada entrada que todavía no vio. El backend no guarda qué leyó cada uno, así que el teléfono recuerda los ids de las entradas ya vistas (`src/services/medicalHistoryNotice.ts`): se revisa al abrir la app y al volver a primer plano, y al abrir el historial se marcan todas como vistas. La primera vez se toman como vistas las que ya había, para no avisar de golpe por registros viejos. Como se guarda en cada teléfono, al entrar desde otro vuelve a avisar, y no hay notificación push.

El médico tiene la pestaña **Pacientes**: los pacientes con al menos una cita confirmada con él (no hay una relación "es mi paciente" aparte de las citas), en orden alfabético, con un buscador arriba que filtra por nombre o email mientras se escribe (sin tildes ni mayúsculas). Al tocar uno se abre su historial, con la misma pantalla, y el botón **Agregar registro** (`POST /medical-histories/register`): fecha (no futura), diagnóstico (obligatorio, hasta 255 caracteres) y observaciones (opcional, hasta 5000).

## Notificaciones

Cubre RF-06 con notificaciones locales: el celular avisa cada toma a su hora ("Recordatorio de medicación: Es hora de tu toma"), sin depender de la conexión ni del servidor. El aviso no nombra el medicamento, igual que el push del backend, porque se ve con el teléfono bloqueado y es un dato de salud.

- **Qué se programa:** la app calcula las tomas que vienen con las mismas reglas con las que el backend las genera (días de la semana, cada N días, fechas e horas de inicio y fin del tratamiento, tratamientos completados) en `src/utils/upcomingDoses.ts`. Cada una es una notificación de un solo disparo, sin repeticiones del sistema, así nunca suena un horario que ya no existe.
- **Tomas ya marcadas:** las de hoy que ya están confirmadas u omitidas no suenan, incluidas las marcadas sin conexión.
- **Límite:** iOS admite hasta 64 notificaciones programadas por app, así que se programan las 60 más próximas. Si hay más, un minuto después de la última llega "Abrí MedTracker para seguir recibiendo los avisos de tus tomas".
- **Cuándo se recalculan:** al iniciar sesión o abrir la app, cada vez que vuelve a primer plano, al volver a la lista de Tratamientos (después de crear, editar o borrar tratamientos y horarios) y después de marcar una toma. Cada recálculo cancela todas y programa la lista nueva, de a uno por vez para que no se mezclen.
- **Al tocar una notificación** se abre Hoy, donde está la toma para marcarla.
- **Botón "La tomé"** en la notificación: abre la app, confirma la toma de ese día (con la cola de acciones sin conexión si hace falta) y muestra Hoy con la toma marcada. Abre la app a propósito: así la persona ve la confirmación y se usa la sesión con su renovación habitual. No hay botón de "recordarme más tarde": si la toma sigue pendiente, el push de respaldo del backend vuelve a avisar a los 15 minutos.
- **Al cerrar sesión** se cancelan todas: son datos de salud y no deben sonar en el celular de otra persona. También se cancelan cuando la cuenta deja de ser de paciente (por ejemplo, al aprobarse como médico), porque las pantallas de médico no tienen tomas para marcar.
- **Permiso:** se pide la primera vez que se programan. Si la persona lo niega, la app funciona igual, sin avisos. En Android las notificaciones van en el canal "Recordatorios de medicación" (`dose-reminders`), con importancia alta para que suenen y aparezcan arriba de la pantalla, y con un sonido propio (`assets/sounds/recordatorio.wav`, de [Mixkit](https://mixkit.co/free-sound-effects/notification/), con licencia de uso libre sin atribución, recortado a 3 segundos). Android no deja cambiar el sonido de un canal ya creado, por eso un sonido nuevo requiere otro id de canal.
- **Ícono:** el de la app es una cápsula sobre el violeta de la app; el de las notificaciones es su silueta, que Android pinta de un solo color.
- **Push de respaldo:** el backend manda un push ("Tenés una toma pendiente") si la toma sigue pendiente 15 minutos después. Para eso la app manda el token del dispositivo con `PUT /users/me/fcm-token` al entrar, al volver a primer plano y cuando Firebase lo cambia (`src/hooks/usePushTokenRegistration.ts`); el backend lo borra al cerrar sesión. Usa el token nativo de Firebase, así que por ahora funciona solo en Android. Los push llegan al mismo canal que las notificaciones locales (`defaultChannel` en `app.json`).
- **Aviso al tutor:** el mismo push de respaldo le llega a cada tutor vinculado, como "A Ana Pérez le falta una toma", sin el medicamento. Por eso el tutor también pide el permiso de notificaciones y manda su token al entrar. Al tocar el aviso (`type=DOSE_REMINDER_CAREGIVER`) se abre ese paciente en su pestaña Hoy; el aviso no trae el nombre, así que se busca con `patientId`, y si falla se abre la lista de pacientes (`src/hooks/useOpenPatientOnCaregiverNotificationTap.ts`).
- **Aviso del pedido de médico:** cuando el operador aprueba o rechaza el pedido, o revoca a un médico, el backend manda un push ("Tu pedido de médico") con `type=DOCTOR_REQUEST`. Al tocarlo se abre "Quiero ser médico", que muestra el estado y el motivo si lo hay; si fue aprobado, la sesión se renueva sola al volver a la app, o en el momento si la app está abierta cuando llega el push, y aparecen las pantallas de médico. Solo los avisos de tomas llevan a Hoy. Para que una revocación le llegue a quien ya es médico, el médico también manda su token al entrar.
- **Configuración de Firebase:** la app necesita el `google-services.json` del proyecto de Firebase. Como el repo es público, no se versiona: en EAS está como archivo secreto (`GOOGLE_SERVICES_JSON`) y `app.config.js` lo toma de ahí, o de `frontend/google-services.json` en la PC.
- **A horario exacto en Android:** sin el permiso de alarmas exactas, Android trata los avisos como aproximados y puede entregarlos hasta una hora tarde, y algunas marcas los demoran más para ahorrar batería. Por eso la app declara `USE_EXACT_ALARM` (Android 13 o superior, se concede al instalar) y `SCHEDULE_EXACT_ALARM` (Android 12) y programa cada aviso como alarma (`delivery: 'alarmClock'`), que el sistema no posterga. Probado en un Xiaomi: llega a horario con la app cerrada y el teléfono bloqueado.

**Limitaciones de Expo Go en Android:** no puede crear el canal (la app sigue igual y Android usa un canal genérico) y se cierra al tocar una notificación. Por eso la app se prueba con un development build (ver "Ejecución").

## Sin conexión

Cubre RNF-05 (ver los datos ya cargados sin conexión). Cada lectura que responde el backend con la sesión iniciada (tratamientos, horarios, tomas, historial) se guarda en el dispositivo con `AsyncStorage`, junto con la fecha y hora. Si después un pedido falla por falta de conexión o porque el servidor no responde en 7 segundos, la app muestra la última copia guardada y un aviso arriba de la pantalla: "Sin conexión. Estás viendo los datos guardados el 18/11 a las 10:15". Si se muestran varias copias, el aviso usa la más vieja. El aviso también aparece cuando falla por falta de conexión cualquier otro pedido con la sesión iniciada (por ejemplo, marcar una toma), con la hora de la última respuesta del servidor, que es lo más reciente que puede tener la pantalla. Apenas el servidor vuelve a responder, el aviso desaparece.

- **Las acciones sobre tomas sí se pueden hacer sin conexión.** "La tomé", "No la tomé" y "Deshacer" se guardan en el dispositivo y la tarjeta cambia en el momento, con el aviso "Se va a guardar cuando vuelva la conexión" en Hoy y en el Historial.
  - Por toma se guarda solo la última acción.
  - Se mandan en orden cada vez que se abre Hoy o el Historial, y antes de cualquier acción nueva.
  - Si la app ya está mostrando el aviso de sin conexión, la acción se guarda directamente, sin esperar a que falle el pedido.
  - Si el servidor rechaza una (por ejemplo, porque otra persona ya marcó esa toma), se descarta y al recargar se ve el estado real.
  - "La tomé" guarda la hora en que se tocó el botón y la manda al sincronizar (`confirmedAt`), así la toma queda registrada con la hora real y no con la de la sincronización. Si el reloj del celular está adelantado y el backend rechaza esa hora, se confirma con la hora del servidor.
- El resto de las acciones (editar un tratamiento, sus horarios, etc.) necesitan conexión y sin ella muestran "No se pudo conectar".
- Una pantalla que no se abrió con conexión no tiene copia, así que sin conexión muestra el error de siempre.
- Al cerrar sesión (o cuando vence) se borran todas las copias y las acciones que no se llegaron a mandar: son datos de salud y no deben quedar en el dispositivo ni mezclarse con los de otra persona.
- Todo pasa en `src/services/api.ts`, así que las pantallas no necesitan cambios para funcionar sin conexión.

## Estructura

```
frontend/
├── assets/                 # Íconos de la app y de las notificaciones
│   └── sounds/             # Sonido de las notificaciones (recordatorio.wav)
├── src/
│   ├── screens/            # Pantallas (bienvenida, login, registro, hoy, tratamientos y su formulario, horarios y su formulario, historial, citas y su formulario, historial médico y su formulario, pacientes del médico y del tutor, tutores del paciente y agregar un tutor, pedido para ser médico, pestañas de cada rol, perfil y baja de la cuenta)
│   ├── components/         # Componentes reutilizables
│   │   ├── AppButton, Screen, TextField, Logo
│   │   ├── EmptyState # Mensaje centrado con ícono cuando una lista está vacía
│   │   ├── Chip, RoleSelector, ChipSelector, DaySelector # Selección entre opciones
│   │   ├── DateField, TimeField # Campos de fecha y hora
│   │   ├── MedicationPicker, DosagePicker, FrequencyPicker # Partes del formulario de tratamiento
│   │   ├── SchedulePicker, ScheduleSaveBar # Horarios según la frecuencia
│   │   ├── DoseCard # Una toma del día con su estado y acciones
│   │   ├── DoseStatusLabel # Estado de una toma con ícono y texto (Hoy e Historial)
│   │   ├── AppointmentCard # Una cita con el médico o el paciente, su estado y acciones
│   │   ├── DoctorPicker # Buscador de médicos para agendar una cita, con su especialidad y matrícula
│   │   ├── DoctorRequestFields, ProvincePicker # Formulario de matrícula y desplegable de provincias con buscador
│   │   ├── SentCaregiverRequestCard, IncomingCaregiverRequestCard # Solicitud de tutor enviada por el paciente y recibida por el tutor
│   │   └── OfflineBanner # Aviso de que se muestran datos guardados (dentro de Screen)
│   ├── navigation/         # RootNavigator, pestañas de cada rol, TreatmentsStack, AppointmentsStack, ProfileStack, DoctorPatientsStack, CaregiverStack y las pestañas del paciente elegido (CaregiverPatientTabs), headerOptions y lista de pantallas (types.ts)
│   ├── context/            # AuthContext (sesión), ActivePatientContext (de qué paciente son los datos), DoctorRequestNoticeContext (aviso de pedido de médico rechazado), MedicalHistoryNoticeContext (cantidad de registros del historial médico sin ver), PendingAppointmentsContext (cantidad de citas por confirmar) e IncomingCaregiverRequestsContext (cantidad de solicitudes de tutor recibidas)
│   ├── hooks/
│   │   ├── useDoseNotificationsSync.ts # Recalcula las notificaciones al entrar y al volver a primer plano
│   │   ├── useFlashScrollIndicators.ts # Muestra la barra de scroll al abrir una lista en iOS
│   │   ├── useOfflineDataSavedAt.ts # Fecha de los datos guardados que se muestran sin conexión
│   │   ├── useOpenTodayOnNotificationTap.ts # Al tocar un aviso de toma abre Hoy (con "La tomé" además marca la toma); al tocar el del pedido de médico abre "Quiero ser médico"
│   │   ├── useOpenPatientOnCaregiverNotificationTap.ts # Al tocar el aviso de toma pendiente, el tutor abre a ese paciente
│   │   └── usePushTokenRegistration.ts # Pide el permiso al entrar y manda el token de push al backend al entrar, al volver a primer plano y si cambia (solo Android)
│   ├── services/
│   │   ├── api.ts          # Cliente HTTP: token en cada pedido, renovación de la sesión, copias sin conexión y errores (ApiError)
│   │   ├── auth.ts         # Login, registro, renovación, cierre y guardado de la sesión, y baja de la cuenta
│   │   ├── cache.ts        # Copias de las lecturas en el dispositivo (AsyncStorage)
│   │   ├── connection.ts   # Si se están mostrando datos guardados y de cuándo
│   │   ├── pendingDoseActions.ts # Acciones sobre tomas hechas sin conexión, en espera de mandarse
│   │   ├── doses.ts        # Tomas: todas, las de hoy, confirmar (también desde la notificación), omitir y deshacer
│   │   ├── doseEvents.ts   # Aviso de que cambió una toma fuera de Hoy, para que se recargue
│   │   ├── notifications.ts # Permiso, canal de Android, botón "La tomé" y programar o cancelar notificaciones
│   │   ├── doseNotifications.ts # Qué notificaciones programar según las tomas que vienen
│   │   ├── pushToken.ts    # Token de push del dispositivo para el backend (solo Android)
│   │   ├── appointments.ts # Citas: listar, agendar, confirmar y cancelar, médicos y pacientes con cita confirmada
│   │   ├── caregiverLinks.ts # Vínculos tutor-paciente: listar de cada lado y quitar
│   │   ├── caregiverRequests.ts # Solicitudes de vínculo con un tutor: buscar por email, enviar, cancelar, aceptar y rechazar
│   │   ├── medicalHistory.ts # Historial médico: ver y cargar registros
│   │   ├── medications.ts  # Catálogo de medicamentos
│   │   ├── users.ts        # Perfil propio, perfil reducido de otro usuario y pedido para ser médico
│   │   ├── doctorRequestNotice.ts # Qué rechazo del pedido de médico ya se vio
│   │   ├── medicalHistoryNotice.ts # Qué registros del historial médico ya se vieron
│   │   ├── reminders.ts    # Recordatorios y sincronización de horarios
│   │   └── treatments.ts   # Tratamientos: alta, edición, completar y baja
│   ├── types/              # Tipos de los DTOs del backend
│   ├── theme/
│   │   ├── colors.ts       # Paleta de colores
│   │   └── typography.ts   # Estilos de texto compartidos (etiquetas y errores de campos)
│   └── utils/
│       ├── adherence.ts    # Período, porcentaje de adherencia (RN-05) y agrupación por día
│       ├── appointments.ts # Citas próximas y anteriores
│       ├── dates.ts        # Conversión y formato de fechas y horas, nombres de días y meses
│       ├── doctorRequest.ts # Provincias, validación y formato de la matrícula
│       ├── doseDetails.ts  # Medicamento y dosis de cada toma, a partir de su recordatorio
│       ├── dosage.ts       # Formato y lectura de la dosis
│       ├── frequency.ts    # Formato y lectura de la frecuencia
│       ├── reminders.ts    # Cálculo de horarios y plan de cambios al guardarlos
│       ├── text.ts         # Mayúscula inicial y búsqueda sin tildes
│       ├── upcomingDoses.ts # Tomas que vienen, con las mismas reglas que el backend
│       └── calendarLocale.ts # Calendario en español
├── App.tsx                 # Componente raíz
├── index.ts                # Punto de entrada
├── app.json                # Configuración de Expo
├── app.config.js           # Ubicación del google-services.json (secreto de EAS o archivo local, no versionado)
├── eas.json                # Perfiles de compilación con EAS Build
├── .prettierrc             # Reglas de formato del código
├── tsconfig.json
└── package.json
```

## Ejecución

Requiere Node.js. La app se prueba con un **development build**: un APK de MedTracker que se instala una vez en el celular y carga el código desde la PC, como Expo Go. Se usa en lugar de Expo Go porque las notificaciones no funcionan bien ahí (ver "Notificaciones").

**Instalar la app en el celular** (una sola vez, y de nuevo solo cuando cambia la parte nativa: librerías con código nativo, permisos o plugins de `app.json`, o la versión de Expo). Se compila en la nube con EAS Build, con una cuenta de Expo:

```bash
npx eas-cli@latest login
npx eas-cli@latest build --profile development --platform android
```

Al terminar, la página del build tiene el link y el QR para descargar el APK. Con la cuenta gratuita, entre la fila y la compilación tarda alrededor de una hora.

**Levantar la app** desde esta carpeta:

```bash
npm install
npx expo start --dev-client
```

Abrir MedTracker en el celular, que tiene que estar en la misma red que la PC, y elegir la PC en la lista de servidores o escanear el QR de la terminal. Los cambios en el código se ven al guardar, sin recompilar.

**APK final** (para instalar la app sin PC). El perfil `preview` de `eas.json` arma un APK que lleva el código adentro y usa el backend desplegado en Render (`https://medtracker-ydtj.onrender.com`), así que funciona sin la PC ni el front prendido:

```bash
npx eas-cli@latest build --profile preview --platform android
```

La configuración de Firebase sale de la variable secreta `GOOGLE_SERVICES_JSON` del entorno `preview` de EAS, así que `google-services.json` no hace falta en el repo. Cada build sube el número de versión y se instala encima del anterior; también reemplaza al development build, porque tienen el mismo paquete y la misma firma. Un cambio en el código llega a este APK solo con un build nuevo.

APK actual (versión 4): [descargar](https://expo.dev/artifacts/eas/GXH9PJ8Jr0bG-dMSkIVS06XszqLDWzxzjMLRYlpsB4I.apk). Antes de usarlo conviene despertar Render abriendo su dirección en el navegador (ver [Conexión con el backend](#conexión-con-el-backend)).

Para agregar dependencias usar `npx expo install <paquete>` en vez de `npm install`, así se instala la versión compatible con el SDK de Expo.

Antes de dar por terminado un cambio:

```bash
npx tsc --noEmit   # chequeo de tipos
npx expo-doctor    # chequeo de dependencias y configuración
```

El formato del código lo aplica **Prettier** al guardar en VS Code (extensión "Prettier - Code formatter", configurada en `/.vscode/settings.json`).

## Conexión con el backend

La app consume la API REST expuesta por `/backend` (ver [`/backend/README.md`](../backend/README.md)) a través de `src/services/api.ts`. La dirección se toma de la variable de entorno `EXPO_PUBLIC_API_URL`; si no está definida, se usa `http://10.0.2.2:8080`, que desde el emulador de Android apunta a la PC donde corre el backend. Se define en un archivo `.env.local` (no versionado). Para usar el backend desplegado en Render, que va por HTTPS y no depende de la PC:

```
EXPO_PUBLIC_API_URL=https://medtracker-ydtj.onrender.com
```

Para usar un backend levantado en la PC, desde un celular real, va la IP de la PC en la red local:

```
EXPO_PUBLIC_API_URL=http://192.168.0.10:8080
```

Después de cambiar la dirección hay que reiniciar el front con `npx expo start --dev-client -c`, porque la variable queda fija en el código que arma. Render está en el plan gratis: si estuvo un rato sin uso, el primer pedido puede tardar un par de minutos y mientras tanto la app muestra "Sin conexión" (ver [Ejecución](../README.md#ejecución)).

## Referencias

- [README principal](../README.md): resumen del proyecto, con [requerimientos y reglas de negocio](../docs/requerimientos.md) y [casos de uso](../docs/casos-de-uso.md) en `docs/` (base para las pantallas a implementar).
- [Arquitectura](../docs/arquitectura.md)
- [Listado de módulos](../docs/modulos.md)
