# Backend - MedTracker

API REST del sistema de seguimiento de medicación, construida con **Spring Boot (Java)**.

## Estado actual

Cada módulo del modelo de datos tiene su capa completa (entidad, repositorio, servicio, controller REST y DTO). El listado de módulos y endpoints está en la sección [Módulos del backend](../docs/api.md#módulos-del-backend) de `docs/api.md`. Ver [`/docs/arquitectura.md`](../docs/arquitectura.md) para el detalle de la arquitectura en capas y la justificación del stack.

## Estructura

```
backend/
├── .mvn/wrapper/                # Configuración del Maven Wrapper
├── src/
│   ├── main/
│   │   ├── java/com/medtracker/medtracker/
│   │   │   ├── MedtrackerApplication.java
│   │   │   ├── controller/   # Endpoints REST
│   │   │   ├── service/      # Lógica de negocio
│   │   │   ├── repository/   # Acceso a datos (JPA)
│   │   │   ├── model/        # Entidades
│   │   │   ├── dto/          # Objetos de transferencia de datos
│   │   │   └── config/       # Configuración (seguridad, hash de contraseñas)
│   │   └── resources/
│   │       └── application.properties
│   └── test/
├── mvnw / mvnw.cmd           # Maven Wrapper
└── pom.xml
```

## Ejecución

Requiere Java 21. La conexión a la base se toma de las variables de entorno `DATABASE_URL` (en formato `jdbc:postgresql://...`), `DATABASE_USER` y `DATABASE_PASSWORD`:

```bash
./mvnw spring-boot:run
```

Hibernate corre con `ddl-auto=validate`: no crea ni modifica tablas, solo verifica que las entidades coincidan con el esquema ya aplicado.

El test `MedtrackerApplicationTests` levanta el contexto completo contra la base, así que solo corre si `DATABASE_URL` está definida.

## Autenticación (JWT)

`POST /auth/login` devuelve un token de sesión junto con los datos del usuario:

```json
{
  "accessToken": "<jwt>",
  "tokenType": "Bearer",
  "expiresIn": 86400,
  "user": { "id": "...", "name": "...", "email": "...", "role": "PATIENT", "...": "..." }
}
```

Todos los endpoints, salvo `POST /auth/login` y `POST /users/register`, exigen el header `Authorization: Bearer <accessToken>`. Si el token falta, es inválido o expiró, la API responde `401 Unauthorized` con el mismo formato JSON del resto de los errores (`timestamp`, `status`, `error`, `message`, `path`).

Variables de entorno:

| Variable | Obligatoria | Descripción |
|---|---|---|
| `JWT_SECRET` | Sí | Clave con la que se firman los tokens (HS256). Mínimo 32 caracteres. Si falta o es más corta, la app no arranca. No se commitea. |
| `JWT_EXPIRATION_MINUTES` | No | Duración del token en minutos. Por defecto `1440` (24 horas). Debe ser mayor que 0. |

Para generar un valor seguro para `JWT_SECRET`:

```bash
openssl rand -base64 48
```

Los tests que no levantan el contexto completo (MockMvc) no necesitan la variable.

## Base de datos

El esquema se define en [`/database/schema.sql`](../database/schema.sql) y se aplica sobre PostgreSQL (Neon). Ver la sección [Base de datos](../docs/base-de-datos.md#base-de-datos) de `docs/base-de-datos.md` para el detalle de cómo aplicarlo.

## Referencias

- [README principal](../README.md): resumen del proyecto, con [requerimientos y reglas de negocio](../docs/requerimientos.md), [diccionario de datos](../docs/base-de-datos.md#diccionario-de-datos) y [casos de uso](../docs/casos-de-uso.md) en `docs/`.
- [Arquitectura](../docs/arquitectura.md)
- [Listado de módulos](../docs/modulos.md)
