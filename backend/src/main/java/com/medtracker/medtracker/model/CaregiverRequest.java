package com.medtracker.medtracker.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import lombok.Builder;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.springframework.data.domain.Persistable;

import java.time.LocalDateTime;

// Solicitud de vínculo tutor-paciente. Una sola fila por par, que se reutiliza
// al reenviar; usa la misma clave compuesta que CaregiverLink. No da acceso a
// nada: el acceso lo da únicamente CaregiverLink.
//
// Es Persistable porque la clave se asigna a mano: sin esto, save haría un
// merge y, si otro envío del mismo par confirma antes, pisaría su fila en vez
// de fallar por clave duplicada.
@Entity
@Table(name = "caregiver_request")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CaregiverRequest implements Persistable<CaregiverLinkId> {

    @EmbeddedId
    private CaregiverLinkId id;

    // true hasta que se carga o se inserta: save usa INSERT mientras sea nueva
    @Transient
    @Builder.Default
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private boolean newEntity = true;

    // User with caregiver role
    @ManyToOne
    @MapsId("caregiverId")
    @JoinColumn(name = "caregiver_id", nullable = false)
    private User caregiver;

    // User with patient role
    @ManyToOne
    @MapsId("patientId")
    @JoinColumn(name = "patient_id", nullable = false)
    private User patient;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CaregiverRequestStatus status;

    @Column(name = "requested_at", nullable = false)
    private LocalDateTime requestedAt;

    @Column(name = "responded_at")
    private LocalDateTime respondedAt;

    // Auditoría
    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    @Override
    public boolean isNew() {
        return newEntity;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        newEntity = false;
    }

    public enum CaregiverRequestStatus {
        PENDING,
        ACCEPTED,
        REJECTED
    }
}
