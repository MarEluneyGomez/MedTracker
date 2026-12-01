# Diagrama de entidad-relación

El diagrama Mermaid de abajo es el vigente y refleja [schema.sql](schema.sql). El significado de cada campo está en el [diccionario de datos](../README.md#diccionario-de-datos) del README.

```mermaid
erDiagram
    user {
        UUID id PK
        VARCHAR(150) name
        VARCHAR(255) email UK
        VARCHAR(255) password_hash
        user_role role
        VARCHAR(255) fcm_token "nullable"
        VARCHAR(100) doctor_specialty "nullable"
        VARCHAR(20) doctor_license_type "nullable"
        VARCHAR(20) doctor_license_number "nullable"
        VARCHAR(100) doctor_license_province "nullable"
        VARCHAR(20) doctor_request_status "nullable"
        TIMESTAMP doctor_requested_at "nullable"
        VARCHAR(255) doctor_request_rejection_reason "nullable"
        VARCHAR(20) doctor_request_notified_status "nullable"
        TIMESTAMP doctor_request_notified_for "nullable"
        TIMESTAMP created_at
        TIMESTAMP updated_at
        TIMESTAMP deleted_at "nullable"
    }

    medication {
        SERIAL id PK
        VARCHAR(150) name
        VARCHAR(50) administration_form
        TIMESTAMP created_at
        TIMESTAMP updated_at
        TIMESTAMP deleted_at "nullable"
    }

    treatment {
        UUID id PK
        UUID user_id FK
        INTEGER medication_id FK
        VARCHAR(100) dosage
        VARCHAR(100) frequency
        TIMESTAMP start_date
        TIMESTAMP end_date "nullable"
        TIME start_time "nullable"
        TIME end_time "nullable"
        BOOLEAN completed
        TIMESTAMP created_at
        TIMESTAMP updated_at
        TIMESTAMP deleted_at "nullable"
    }

    reminder {
        UUID id PK
        UUID treatment_id FK
        TIME time
        VARCHAR(20)[] days_of_week "nullable"
        INTEGER interval_days "nullable"
        DATE start_date "nullable"
        VARCHAR(255) message
        BOOLEAN active
        TIMESTAMP created_at
        TIMESTAMP updated_at
        TIMESTAMP deleted_at "nullable"
    }

    dose {
        UUID id PK
        UUID reminder_id FK
        TIMESTAMP scheduled_at
        TIMESTAMP confirmed_at "nullable"
        dose_status status
        TIMESTAMP created_at
        TIMESTAMP updated_at
        TIMESTAMP deleted_at "nullable"
    }

    notification {
        UUID id PK
        UUID user_id FK
        UUID reminder_id FK "nullable"
        UUID dose_id FK "nullable"
        VARCHAR(255) message
        BOOLEAN read
        TIMESTAMP sent_at
        TIMESTAMP created_at
        TIMESTAMP updated_at
        TIMESTAMP deleted_at "nullable"
    }

    caregiver_link {
        UUID caregiver_id PK, FK
        UUID patient_id PK, FK
        TIMESTAMP created_at
        TIMESTAMP updated_at
        TIMESTAMP deleted_at "nullable"
    }

    caregiver_request {
        UUID caregiver_id PK, FK
        UUID patient_id PK, FK
        VARCHAR(20) status
        TIMESTAMP requested_at
        TIMESTAMP responded_at "nullable"
        TIMESTAMP created_at
        TIMESTAMP updated_at
        TIMESTAMP deleted_at "nullable"
    }

    medical_appointment {
        UUID id PK
        UUID patient_id FK
        UUID doctor_id FK
        TIMESTAMP date_time
        VARCHAR(255) reason
        VARCHAR(50) status
        TIMESTAMP created_at
        TIMESTAMP updated_at
        TIMESTAMP deleted_at "nullable"
    }

    medical_history {
        UUID id PK
        UUID patient_id FK
        UUID author_id FK "nullable"
        VARCHAR(255) diagnosis
        TEXT notes "nullable"
        TIMESTAMP record_date
        TIMESTAMP created_at
        TIMESTAMP updated_at
        TIMESTAMP deleted_at "nullable"
    }

    refresh_token {
        UUID id PK
        UUID user_id FK
        VARCHAR(64) token_hash UK
        TIMESTAMPTZ expires_at
        TIMESTAMPTZ created_at
        TIMESTAMPTZ revoked_at "nullable"
        UUID replaced_by FK "nullable"
    }

    user ||--o{ treatment : "user_id"
    medication ||--o{ treatment : "medication_id"
    treatment ||--o{ reminder : "treatment_id"
    reminder ||--o{ dose : "reminder_id"
    user ||--o{ notification : "user_id"
    reminder |o--o{ notification : "reminder_id"
    dose |o--o{ notification : "dose_id"
    user ||--o{ caregiver_link : "caregiver_id"
    user ||--o{ caregiver_link : "patient_id"
    user ||--o{ caregiver_request : "caregiver_id"
    user ||--o{ caregiver_request : "patient_id"
    user ||--o{ medical_appointment : "patient_id"
    user ||--o{ medical_appointment : "doctor_id"
    user ||--o{ medical_history : "patient_id"
    user |o--o{ medical_history : "author_id"
    user ||--o{ refresh_token : "user_id"
    refresh_token |o--o{ refresh_token : "replaced_by"
```

El diagrama no muestra valores por defecto, restricciones `CHECK`, los valores de los `enum` ni los índices únicos compuestos o parciales: para eso hay que mirar [schema.sql](schema.sql).

## Diagrama anterior (notación de Chen)

Esta imagen está desactualizada: el vigente es el diagrama Mermaid de arriba.

Notación de Chen: rectángulo = entidad, rombo = relación, óvalo = atributo, subrayado = clave primaria. Rectángulo y rombo de trazo doble marcan la entidad débil `CAREGIVER_LINK` y sus relaciones identificadoras. Línea doble marca participación total.

![Diagrama ER](er-diagram.svg)
