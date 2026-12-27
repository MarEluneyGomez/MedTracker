# Sistema de Seguimiento de Medicación

Aplicación móvil orientada a facilitar la adherencia a tratamientos médicos mediante recordatorios programados, registro de tomas y seguimiento del cumplimiento a lo largo del tiempo.

> **Nota:** este README resume el proyecto. El detalle del análisis, el diseño y la solución (requerimientos, casos de uso, API, base de datos y procesos automáticos) está en la carpeta [`docs/`](docs/); ver [Documentación](#documentación).

---

## Tabla de contenidos

1. [Descripción general](#descripción-general)
2. [Integrantes](#integrantes)
3. [Entrega final](#entrega-final)
4. [Tecnologías](#tecnologías)
5. [Ejecución](#ejecución)
6. [Estructura del repositorio](#estructura-del-repositorio)
7. [Documentación](#documentación)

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

**Tutor:** Sebastián Bruselario.

---

## Entrega final

| Material | Enlace |
|---|---|
| Informe final (PDF) | [Ver el informe](docs/Informe_Final_MedTracker.pdf) |
| Video de presentación | [Ver en YouTube](https://youtu.be/VY63uQCWPtQ) |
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

1. **Base de datos (PostgreSQL):** aplicar [`database/schema.sql`](database/schema.sql) (ver [Base de datos](docs/base-de-datos.md#base-de-datos)). La conexión va en `database/.env.local`, a partir de [`database/.env.example`](database/.env.example).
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
│   ├── requerimientos.md        # Requerimientos funcionales, no funcionales y reglas de negocio
│   ├── casos-de-uso.md          # Casos de uso CU-01 a CU-12
│   ├── api.md                   # Módulos y endpoints, validación, autorización y errores
│   ├── flujos-especiales.md     # Solicitudes de vínculo, baja de cuenta y alta de médicos
│   ├── procesos-automaticos.md  # Omisión de tomas, push de recordatorios y aviso de la decisión del pedido de médico
│   ├── base-de-datos.md         # Diccionario de datos, esquema y cambios de esquema
│   └── Informe_Final_MedTracker.pdf # Informe final del proyecto
│
├── .vscode/
│   └── settings.json           # Formateo automático al guardar (Prettier)
│
└── README.md
```

---

## Documentación

Todo el detalle del análisis, el diseño y la solución está en la carpeta docs/:

| Documento | Contenido |
|---|---|
| [docs/arquitectura.md](docs/arquitectura.md) | Arquitectura, stack y justificación técnica |
| [docs/modulos.md](docs/modulos.md) | Listado de módulos funcionales y prioridad |
| [docs/requerimientos.md](docs/requerimientos.md) | Requerimientos funcionales, no funcionales y reglas de negocio |
| [docs/casos-de-uso.md](docs/casos-de-uso.md) | Casos de uso CU-01 a CU-12 |
| [docs/api.md](docs/api.md) | Módulos y endpoints de la API, validación de entradas, autorización por dueño y formato de errores |
| [docs/flujos-especiales.md](docs/flujos-especiales.md) | Solicitudes de vínculo tutor-paciente, baja de la propia cuenta y alta de médicos |
| [docs/procesos-automaticos.md](docs/procesos-automaticos.md) | Omisión automática de tomas, push de recordatorios y aviso de la decisión sobre el pedido de médico |
| [docs/base-de-datos.md](docs/base-de-datos.md) | Diccionario de datos, cómo aplicar el esquema y cambios de esquema |
| [database/er-diagram.md](database/er-diagram.md) | Diagrama entidad-relación en notación de Chen |
| [docs/Informe_Final_MedTracker.pdf](docs/Informe_Final_MedTracker.pdf) | Informe final del proyecto |
