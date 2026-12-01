# Listado de módulos

Módulos funcionales del sistema, derivados de los [requerimientos funcionales](../README.md#requerimientos-funcionales) y [casos de uso](../README.md#casos-de-uso) del README.

| Módulo | Descripción | Prioridad |
|---|---|---|
| Autenticación y gestión de usuarios | Registro e inicio de sesión de usuarios con roles `PATIENT`, `CAREGIVER` y `DOCTOR`. El auto-registro solo admite `PATIENT` o `CAREGIVER`; un paciente pide ser médico enviando su especialidad y matrícula, y un operador la verifica y la aprueba o rechaza (con motivo) por SQL; al aprobar se cancelan sus citas activas como paciente y se dan de baja sus solicitudes y vínculos de tutor; la decisión se puede avisar por push (apagado por defecto; el bloque d completa las marcas de ya avisado y los bloques b, c y e no necesitan tocarlas) (ver [Alta de médicos](../README.md#alta-de-médicos)). | Alta |
| Catálogo de medicamentos | Alta y búsqueda de medicamentos (nombre, forma de administración) disponibles para asociar a un tratamiento. | Alta |
| Gestión de tratamientos | ABM de tratamientos: asociación de un medicamento a un usuario con dosis, frecuencia y vigencia. | Alta |
| Recordatorios | Configuración de uno o más horarios de recordatorio por tratamiento. | Alta |
| Notificaciones y recordatorios | Aviso local de la app a la hora de cada toma y push de respaldo (FCM) desde el backend unos 15 minutos después (por defecto; configurable con `medtracker.push.delay-minutes`), solo si la toma sigue pendiente y su dueño es `PATIENT` (lo mismo vale para el job que genera las dosis y la omisión automática); ese push llega también a los tutores con vínculo vigente, con un aviso que nombra al paciente pero no el medicamento, y nunca a médicos; el push está apagado por defecto (`medtracker.push.enabled=false`). | Alta |
| Registro y seguimiento de tomas | Confirmación u omisión de cada toma programada, con marcado automático de tomas vencidas. | Alta |
| Historial y adherencia | Visualización del historial de tomas y cálculo de indicadores de adherencia al tratamiento. | Media |
| Vínculo caregiver-paciente | Gestión de la relación entre un tutor/responsable y los pacientes que administra: el paciente busca al tutor por email exacto y le envía una solicitud, el tutor la acepta o la rechaza, y cualquiera de los dos puede cortar el vínculo (ver [Solicitudes de vínculo](../README.md#solicitudes-de-vínculo-tutor-paciente)). | Media |
| Cita médica | Agendamiento de una cita médica entre un paciente y un médico, con fecha, hora y motivo; el paciente confirma las citas que agenda el médico. Cada cita dura 30 minutos y un médico no puede tener dos superpuestas. | Media |
| Historial médico | Carga y consulta del historial médico del paciente (diagnósticos y observaciones registradas); las entradas nuevas guardan su autor, y el médico accede solo con una cita confirmada por el paciente. | Media |
