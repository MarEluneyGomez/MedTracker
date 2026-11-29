package com.medtracker.medtracker.service;

import com.medtracker.medtracker.model.CaregiverLink;
import com.medtracker.medtracker.model.CaregiverLinkId;
import com.medtracker.medtracker.model.User;
import com.medtracker.medtracker.repository.CaregiverLinkRepository;
import com.medtracker.medtracker.repository.CaregiverRequestRepository;
import com.medtracker.medtracker.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CaregiverLinkService {

    private final CaregiverLinkRepository caregiverLinkRepository;
    private final CaregiverRequestRepository caregiverRequestRepository;
    private final AccessPolicy accessPolicy;
    private final Clock clock;

    // Crea el vínculo, o reactiva el que estaba dado de baja; si ya está activo
    // lo devuelve sin tocarlo. No valida roles ni autoriza: eso es de quien llama.
    // La clave compuesta se arma explícitamente: @MapsId copia los ids de
    // caregiver y patient dentro de ella, pero necesita que la instancia exista.
    public CaregiverLink createOrReactivate(User caregiver, User patient) {
        CaregiverLinkId id = new CaregiverLinkId(caregiver.getId(), patient.getId());
        Optional<CaregiverLink> existing = caregiverLinkRepository.findById(id);
        if (existing.isPresent()) {
            CaregiverLink current = existing.get();
            if (current.getDeletedAt() == null) {
                return current;
            }
            // Vínculo dado de baja: se reactiva en vez de insertar uno nuevo
            current.setDeletedAt(null);
            return caregiverLinkRepository.save(current);
        }
        return caregiverLinkRepository.save(CaregiverLink.builder()
                .id(id)
                .caregiver(caregiver)
                .patient(patient)
                .build());
    }

    // Buscar enlace por su clave compuesta (404 si no existe, está dado de
    // baja o el usuario no forma parte de él)
    public CaregiverLink findById(AuthenticatedUser principal, UUID caregiverId, UUID patientId) {
        return accessPolicy.requireLink(principal, caregiverId, patientId);
    }

    // Listar los vínculos vigentes en los que el usuario es cuidador o paciente
    public List<CaregiverLink> findAll(AuthenticatedUser principal) {
        List<CaregiverLink> links = new java.util.ArrayList<>(
                caregiverLinkRepository.findByCaregiver_IdAndDeletedAtIsNull(principal.id()));
        links.addAll(caregiverLinkRepository.findByPatient_IdAndDeletedAtIsNull(principal.id()));
        return links;
    }

    // Listar pacientes de un caregiver: 403 si el usuario no es ese cuidador ni está
    // vinculado con él, y solo los vínculos en los que participa
    public List<CaregiverLink> findByCaregiver(AuthenticatedUser principal, UUID caregiverId) {
        accessPolicy.requireSelfOrLinked(principal, caregiverId);
        return caregiverLinkRepository.findByCaregiverBetweenActiveUsers(caregiverId).stream()
                .filter(link -> isParticipant(principal, link))
                .toList();
    }

    // Listar caregivers de un paciente: 403 si el usuario no es ese paciente ni está
    // vinculado con él, y solo los vínculos en los que participa
    public List<CaregiverLink> findByPatient(AuthenticatedUser principal, UUID patientId) {
        accessPolicy.requireSelfOrLinked(principal, patientId);
        return caregiverLinkRepository.findByPatientBetweenActiveUsers(patientId).stream()
                .filter(link -> isParticipant(principal, link))
                .toList();
    }

    // Baja lógica del vínculo: la puede pedir el paciente o el cuidador involucrado.
    // En la misma transacción da de baja la solicitud pendiente del par, para que no
    // quede una que permita volver a vincularse sin un envío nuevo. Primero la
    // solicitud y después el vínculo: el mismo orden de bloqueo que al aceptar.
    @Transactional
    public void delete(AuthenticatedUser principal, UUID caregiverId, UUID patientId) {
        CaregiverLink link = accessPolicy.requireLink(principal, caregiverId, patientId);
        LocalDateTime now = LocalDateTime.now(clock);
        caregiverRequestRepository.cancelIfPending(caregiverId, patientId, now);
        // El UPDATE vacía el contexto de persistencia: link queda desprendido y save lo
        // fusiona. Se modifica recién acá para que no se escriba antes que la solicitud.
        link.setDeletedAt(now);
        caregiverLinkRepository.save(link);
    }

    private boolean isParticipant(AuthenticatedUser principal, CaregiverLink link) {
        return principal.id().equals(link.getCaregiver().getId())
                || principal.id().equals(link.getPatient().getId());
    }
}
