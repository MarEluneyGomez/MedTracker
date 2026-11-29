package com.medtracker.medtracker.repository;

import com.medtracker.medtracker.model.CaregiverLinkId;
import com.medtracker.medtracker.model.CaregiverRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

// La solicitud de un par se lee con findById(new CaregiverLinkId(caregiverId, patientId)),
// en cualquier estado e incluso dada de baja.
//
// Los UPDATE condicionales devuelven las filas afectadas (0 = la solicitud no estaba en el
// estado esperado). No autorizan ni miran si los usuarios están dados de baja: eso es de
// quien llama. Un UPDATE masivo no dispara @UpdateTimestamp, por eso se asigna updatedAt.
public interface CaregiverRequestRepository extends JpaRepository<CaregiverRequest, CaregiverLinkId> {

    // Solicitudes pendientes recibidas por un tutor, con el paciente cargado
    @Query("""
            select r from CaregiverRequest r join fetch r.patient p
            where r.caregiver.id = :caregiverId
              and r.status = com.medtracker.medtracker.model.CaregiverRequest.CaregiverRequestStatus.PENDING
              and r.deletedAt is null and p.deletedAt is null
            order by r.requestedAt desc
            """)
    List<CaregiverRequest> findPendingReceivedByCaregiver(@Param("caregiverId") UUID caregiverId);

    // Solicitudes de un paciente todavía pendientes o rechazadas, con el tutor cargado
    @Query("""
            select r from CaregiverRequest r join fetch r.caregiver c
            where r.patient.id = :patientId
              and r.status in (com.medtracker.medtracker.model.CaregiverRequest.CaregiverRequestStatus.PENDING,
                               com.medtracker.medtracker.model.CaregiverRequest.CaregiverRequestStatus.REJECTED)
              and r.deletedAt is null and c.deletedAt is null
            order by r.requestedAt desc
            """)
    List<CaregiverRequest> findPendingOrRejectedSentByPatient(@Param("patientId") UUID patientId);

    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update CaregiverRequest r
            set r.status = com.medtracker.medtracker.model.CaregiverRequest.CaregiverRequestStatus.ACCEPTED,
                r.respondedAt = :now, r.updatedAt = :now
            where r.caregiver.id = :caregiverId and r.patient.id = :patientId and r.deletedAt is null
              and r.status = com.medtracker.medtracker.model.CaregiverRequest.CaregiverRequestStatus.PENDING
            """)
    int acceptIfPending(@Param("caregiverId") UUID caregiverId, @Param("patientId") UUID patientId,
                        @Param("now") LocalDateTime now);

    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update CaregiverRequest r
            set r.status = com.medtracker.medtracker.model.CaregiverRequest.CaregiverRequestStatus.REJECTED,
                r.respondedAt = :now, r.updatedAt = :now
            where r.caregiver.id = :caregiverId and r.patient.id = :patientId and r.deletedAt is null
              and r.status = com.medtracker.medtracker.model.CaregiverRequest.CaregiverRequestStatus.PENDING
            """)
    int rejectIfPending(@Param("caregiverId") UUID caregiverId, @Param("patientId") UUID patientId,
                        @Param("now") LocalDateTime now);

    // Cancelar es una baja lógica de la pendiente: el estado queda en PENDING
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update CaregiverRequest r set r.deletedAt = :now, r.updatedAt = :now
            where r.caregiver.id = :caregiverId and r.patient.id = :patientId and r.deletedAt is null
              and r.status = com.medtracker.medtracker.model.CaregiverRequest.CaregiverRequestStatus.PENDING
            """)
    int cancelIfPending(@Param("caregiverId") UUID caregiverId, @Param("patientId") UUID patientId,
                        @Param("now") LocalDateTime now);

    // Reenviar: vuelve a PENDING la fila del par que esté respondida o dada de baja.
    // 0 filas = no existe o ya hay una pendiente vigente.
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update CaregiverRequest r
            set r.status = com.medtracker.medtracker.model.CaregiverRequest.CaregiverRequestStatus.PENDING,
                r.requestedAt = :now, r.respondedAt = null, r.deletedAt = null, r.updatedAt = :now
            where r.caregiver.id = :caregiverId and r.patient.id = :patientId
              and (r.status <> com.medtracker.medtracker.model.CaregiverRequest.CaregiverRequestStatus.PENDING
                   or r.deletedAt is not null)
            """)
    int reopenIfNotPending(@Param("caregiverId") UUID caregiverId, @Param("patientId") UUID patientId,
                           @Param("now") LocalDateTime now);

    // Baja de usuario: da de baja sus solicitudes vigentes, en cualquier estado, como
    // tutor o como paciente. Devuelve las filas afectadas.
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update CaregiverRequest r set r.deletedAt = :now, r.updatedAt = :now
            where r.deletedAt is null and (r.id.caregiverId = :userId or r.id.patientId = :userId)
            """)
    int softDeleteAllByUser(@Param("userId") UUID userId, @Param("now") LocalDateTime now);
}
