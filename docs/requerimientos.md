# Requerimientos

Volver al [README](../README.md).

## Requerimientos funcionales

| ID | Descripción |
|---|---|
| RF-01 | El sistema debe permitir el registro de un nuevo usuario. |
| RF-02 | El sistema debe permitir el inicio de sesión de un usuario registrado. |
| RF-03 | El sistema debe permitir seleccionar un medicamento del catálogo (o darlo de alta si no existe) con nombre y forma de administración. |
| RF-04 | El sistema debe permitir crear un tratamiento asociando un medicamento a un usuario, con su dosis y frecuencia particular. |
| RF-05 | El sistema debe permitir configurar uno o más horarios de recordatorio por tratamiento. |
| RF-06 | El sistema debe enviar una notificación push al paciente y a sus tutores vinculados cuando una toma sigue pendiente pasada una demora configurable (15 minutos por defecto; 0 = a la hora de la toma); no envía nada si ya fue confirmada u omitida. Ver [Push de recordatorios](procesos-automaticos.md#push-de-recordatorios-rf-06-cu-05). |
| RF-07 | El sistema debe permitir al usuario confirmar o marcar como omitida una toma de medicamento. |
| RF-08 | El sistema debe registrar el historial de tomas (confirmadas, omitidas, pendientes). |
| RF-09 | El sistema debe mostrar estadísticas o indicadores de adherencia al tratamiento. |
| RF-10 | El sistema debe permitir editar o eliminar un tratamiento existente. |
| RF-11 | El sistema debe permitir editar o eliminar un recordatorio. |
| RF-12 | El sistema debe permitir agendar una cita médica entre un paciente y un médico, con fecha, hora y motivo. Cada cita dura 30 minutos y un médico no puede tener dos superpuestas. |
| RF-13 | El sistema debe permitir a un paciente ver su historial médico (diagnósticos y observaciones registradas). |
| RF-14 | El sistema debe permitir a un paciente buscar a un tutor por su email exacto y enviarle una solicitud de vínculo, que el tutor acepta o rechaza; el paciente puede cancelarla mientras está pendiente y cualquiera de los dos puede cortar el vínculo en cualquier momento. Ver [Solicitudes de vínculo](flujos-especiales.md#solicitudes-de-vínculo-tutor-paciente). |

## Requerimientos no funcionales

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
- **RN-03:** Una toma no puede confirmarse más de una vez para el mismo horario programado. *(implementado: `DoseService.changeStatus` solo permite el cambio de estado si la dosis sigue en `PENDING`; la única excepción es confirmar una `SKIPPED` de hoy o ayer, ver [`PUT /doses/{id}/confirm`](api.md#endpoints-de-consulta-edición-y-procesos))*
- **RN-04:** Si una toma no se confirma ni se marca como omitida dentro de una ventana de tiempo determinada (ej. 2 horas después del horario), se marca automáticamente como **omitida**. *(implementado: job `DoseAutoSkipScheduler`; ver la sección "[Omisión automática de tomas (RN-04)](procesos-automaticos.md#omisión-automática-de-tomas-rn-04)")*
- **RN-05:** El porcentaje de adherencia de un tratamiento se calcula como `(dosis en estado confirmed / dosis totales generadas en el período) × 100`, sobre el período que el usuario seleccione en el historial. *(implementado en `GET /doses/user/{userId}/adherence`; el denominador cuenta las confirmadas, las omitidas y las pendientes ya vencidas; las pendientes futuras se informan aparte)*
- **RN-06:** Un tratamiento eliminado lógicamente (`deleted_at` distinto de NULL) no genera nuevas notificaciones, pero conserva su historial.
- **RN-07:** No se pueden configurar dos recordatorios duplicados para el mismo tratamiento (mismo `treatment_id`, mismo `time` y mismo patrón: los mismos `days_of_week`, o el mismo `interval_days` con la misma `start_date`). Dos recordatorios "todos los días" (`days_of_week` e `interval_days` NULL) a la misma hora también cuentan como duplicados, y los recordatorios eliminados lógicamente no se consideran. *(implementado en `ReminderService` y reforzado en la base con un índice único parcial)*
- **RN-08:** El alta de medicamentos y tratamientos la realiza el propio paciente o su tutor/responsable (`role = PATIENT` o `CAREGIVER`); el sistema no contempla intervención directa del médico, salvo para agendar/gestionar sus propias citas (RN-09).
- **RN-09:** Una cita médica (`medical_appointment`) solo puede ser creada o modificada por el paciente involucrado o por el médico (`doctor_id`) asignado a esa cita. La cita nace `CONFIRMED` si la agenda el paciente y `PENDING` si la agenda el médico. El paciente puede dejarla en cualquier estado; el médico solo puede cancelarla (la confirma el paciente) y una cita cancelada no vuelve a cambiar. El médico accede al historial médico del paciente solo con una cita vigente `CONFIRMED` con él. Las citas duran 30 minutos y un médico no puede tener dos superpuestas (cuentan las vigentes y no canceladas de pacientes que no estén dados de baja).



---

