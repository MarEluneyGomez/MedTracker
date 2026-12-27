# Diagrama de entidad-relación

El modelo está en notación de Chen y refleja [schema.sql](schema.sql). La vista general tiene el modelo completo; los cinco diagramas por área repiten cada parte más grande, para leerla con comodidad. El significado de cada campo está en el [diccionario de datos](../docs/base-de-datos.md#diccionario-de-datos).

## Notación

- **Rectángulo:** entidad. Con trazo doble, entidad débil (`CAREGIVER_LINK` y `CAREGIVER_REQUEST`, que se identifican por el tutor y el paciente).
- **Rombo:** relación. Con trazo doble, relación identificadora de una entidad débil.
- **Óvalo:** atributo. Subrayado, clave primaria; con trazo doble, multivaluado (`days_of_week`); con óvalos propios colgando, compuesto (`doctor_request`).
- **Línea doble:** participación total (por ejemplo, todo tratamiento pertenece a un usuario). Línea simple: participación parcial.
- **1 y N:** cardinalidad de cada lado de la relación.
- **Texto en cursiva entre paréntesis:** rol que cumple la entidad cuando la relación une a una entidad consigo misma: quién pide la solicitud y quién la recibe (`USER`), y qué sesión reemplaza a cuál (`REFRESH_TOKEN`).

Las claves foráneas no aparecen como atributos: las representan las relaciones. En los diagramas por área, una entidad que se detalla en otro se muestra solo con su clave.

**Por qué los vínculos son entidades débiles.** `CAREGIVER_LINK` y `CAREGIVER_REQUEST` no tienen identificador propio: su clave primaria es el par (`caregiver_id`, `patient_id`), así que existen solo a partir del tutor y del paciente. Hay una sola fila por par, que se reutiliza: cortar y volver a vincularse reactiva el mismo vínculo, y una solicitud rechazada o cancelada se vuelve a abrir. Por eso no hay un discriminador que distinga varias solicitudes del mismo par. Se modelan como entidades y no como una relación N:M entre usuarios porque tienen atributos y una vida propia (estado, fechas de pedido y respuesta, baja lógica).

## Vista general

Las 11 entidades con todos sus atributos y las 17 relaciones.

![Vista general del modelo](diagrama-er/general.drawio.svg)

## Usuario y sesiones

`USER` con todos sus atributos, incluido el pedido para ser médico como atributo compuesto, y `REFRESH_TOKEN`, con la relación recursiva `reemplaza` de la renovación de sesión.

![Usuario y sesiones](diagrama-er/usuario.drawio.svg)

## Vínculos entre tutor y paciente

El vínculo aceptado (`CAREGIVER_LINK`) y la solicitud (`CAREGIVER_REQUEST`), las dos entidades débiles que dependen de un tutor y un paciente.

![Vínculos entre tutor y paciente](diagrama-er/vinculos.drawio.svg)

## Tratamientos y medicamentos

![Tratamientos y medicamentos](diagrama-er/tratamientos.drawio.svg)

## Recordatorios, tomas y notificaciones

![Recordatorios, tomas y notificaciones](diagrama-er/tomas.drawio.svg)

## Citas e historial médico

![Citas e historial médico](diagrama-er/citas.drawio.svg)

## Editar los diagramas

Cada SVG lleva adentro su diagrama de draw.io, así que se abre y se edita con [draw.io](https://app.diagrams.net) o con su extensión de VS Code. Al exportar, conviene guardarlo otra vez como SVG editable con el mismo nombre.

## Restricciones que el diagrama no muestra

La notación de Chen no expresa estas reglas, que están en [schema.sql](schema.sql):

- **Únicos:** el `email` de cada usuario, el `token_hash` de cada sesión y la matrícula de un médico aprobado (no puede haber dos médicos aprobados con la misma).
- **Una toma por recordatorio y horario:** (`reminder_id`, `scheduled_at`) es único en `dose`.
- **Un aviso por toma y destinatario:** (`dose_id`, `user_id`) es único en `notification`.
- **Recordatorios:** `days_of_week` e `interval_days` se excluyen, y `start_date` existe solo si hay `interval_days`.
- **Solicitudes:** el tutor y el paciente de una solicitud son personas distintas.
- **Pedido de médico:** los campos de la matrícula se cargan todos juntos o ninguno, la provincia solo va con una matrícula provincial y el motivo solo con un pedido rechazado.
- **Valores posibles** de `role`, de los estados (`status`) y del tipo de matrícula, y los valores por defecto de cada columna.
