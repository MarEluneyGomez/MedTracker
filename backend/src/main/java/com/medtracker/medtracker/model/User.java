package com.medtracker.medtracker.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import lombok.Builder;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "\"user\"")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String name;

    @Column(unique = true, nullable = false)
    private String email;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    // Mapea al tipo enum nativo "user_role" de Postgres (sus valores
    // coinciden con los nombres de las constantes de Role)
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(nullable = false, columnDefinition = "user_role")
    private Role role;

    @Column(name = "fcm_token")
    private String fcmToken;

    // Pedido de alta como médico: todo null si el usuario nunca lo hizo. Estas
    // columnas son VARCHAR, no enums nativos como "role".
    @Column(name = "doctor_specialty", length = 100)
    private String doctorSpecialty;

    @Enumerated(EnumType.STRING)
    @Column(name = "doctor_license_type", length = 20)
    private LicenseType doctorLicenseType;

    @Column(name = "doctor_license_number", length = 20)
    private String doctorLicenseNumber;

    // Solo para matrículas provinciales
    @Column(name = "doctor_license_province", length = 100)
    private String doctorLicenseProvince;

    @Enumerated(EnumType.STRING)
    @Column(name = "doctor_request_status", length = 20)
    private DoctorRequestStatus doctorRequestStatus;

    @Column(name = "doctor_requested_at")
    private LocalDateTime doctorRequestedAt;

    // Lo carga el operador al rechazar o revocar; la base solo admite un valor
    // con el pedido REJECTED
    @Column(name = "doctor_request_rejection_reason", length = 255)
    private String doctorRequestRejectionReason;

    // Par (estado, fecha del pedido) del último aviso push de la decisión. Solo
    // los escriben los UPDATE del aviso (y el SQL de operadores): con
    // insertable y updatable en false, guardar la entidad nunca los pisa
    @Enumerated(EnumType.STRING)
    @Column(name = "doctor_request_notified_status", length = 20, insertable = false, updatable = false)
    private DoctorRequestStatus doctorRequestNotifiedStatus;

    @Column(name = "doctor_request_notified_for", insertable = false, updatable = false)
    private LocalDateTime doctorRequestNotifiedFor;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    public enum Role {
        PATIENT,
        CAREGIVER,
        DOCTOR
    }

    public enum LicenseType {
        NATIONAL,
        PROVINCIAL
    }

    public enum DoctorRequestStatus {
        PENDING,
        APPROVED,
        REJECTED
    }
}
