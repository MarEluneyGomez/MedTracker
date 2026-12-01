# Diagrama de entidad-relación

Basado en el [diccionario de datos](../README.md#diccionario-de-datos) del README. Notación de Chen: rectángulo = entidad, rombo = relación, óvalo = atributo, subrayado = clave primaria. Rectángulo y rombo de trazo doble marcan la entidad débil `CAREGIVER_LINK` y sus relaciones identificadoras. Línea doble marca participación total.

![Diagrama ER](er-diagram.svg)

## Tabla pendiente de dibujar en el diagrama

La imagen todavía no incluye `CAREGIVER_REQUEST` (solicitud de vínculo); hay que agregarla con draw.io.

- **Entidad:** `CAREGIVER_REQUEST`, entidad débil como `CAREGIVER_LINK`, con clave primaria (`caregiver_id`, `patient_id`).
- **Relaciones identificadoras:** dos con `USER`, una como tutor que recibe y otra como paciente que envía. Cada solicitud tiene exactamente un tutor y un paciente (participación total); un usuario puede tener cero o muchas.
- **Atributos:** `status` (`PENDING`, `ACCEPTED`, `REJECTED`), `requested_at`, `responded_at` (opcional), `created_at`, `updated_at` y `deleted_at` (opcional).

El detalle está en el [diccionario de datos](../README.md#tabla-caregiver_request).

## Atributo pendiente de dibujar en el diagrama

La imagen todavía no incluye el atributo opcional `doctor_request_rejection_reason` de `USER`: el motivo del rechazo o la revocación del pedido de médico, que solo tiene valor con el pedido `REJECTED`. Tampoco incluye los atributos opcionales `doctor_request_notified_status` (`APPROVED` o `REJECTED`) y `doctor_request_notified_for` de `USER`: la decisión del pedido ya avisada por push (o marcada para no avisarla). Ver el [diccionario de datos](../README.md#tabla-user).
