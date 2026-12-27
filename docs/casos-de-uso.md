# Casos de uso

Volver al [README](../README.md).

## CU-01: Registrar usuario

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

## CU-02: Iniciar sesión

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

## CU-03: Agregar tratamiento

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

## CU-04: Configurar recordatorio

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

## CU-05: Recibir notificación de recordatorio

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

## CU-06: Confirmar toma de medicamento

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

## CU-07: Ver historial y adherencia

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

## CU-08: Editar o eliminar tratamiento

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

## CU-09: Agendar cita médica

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

## CU-10: Ver historial médico

- **Actor:** Usuario autenticado (paciente)
- **Precondición:** Existen registros de `medical_history` para el paciente.
- **Flujo principal:**
  1. El paciente accede a la sección "Historial médico".
  2. El sistema lista sus registros (`diagnosis`, `notes`, `record_date`) ordenados por fecha.
- **Flujos alternativos:**
  - **1a.** No hay registros → el sistema muestra un estado vacío.
- **Postcondición:** El paciente visualiza su historial médico completo.

---

## CU-11: Pedir ser médico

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

## CU-12: Vincular un tutor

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
