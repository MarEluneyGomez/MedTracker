package com.medtracker.medtracker.service;

import com.medtracker.medtracker.dto.CaregiverRequestDTO;
import com.medtracker.medtracker.dto.CaregiverSearchResultDTO;
import com.medtracker.medtracker.dto.IncomingCaregiverRequestDTO;
import com.medtracker.medtracker.dto.OutgoingCaregiverRequestDTO;
import com.medtracker.medtracker.model.CaregiverLink;
import com.medtracker.medtracker.model.CaregiverLinkId;
import com.medtracker.medtracker.model.CaregiverRequest;
import com.medtracker.medtracker.model.CaregiverRequest.CaregiverRequestStatus;
import com.medtracker.medtracker.model.User;
import com.medtracker.medtracker.repository.CaregiverLinkRepository;
import com.medtracker.medtracker.repository.CaregiverRequestRepository;
import com.medtracker.medtracker.repository.UserRepository;
import com.medtracker.medtracker.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// Solicitudes de vínculo tutor-paciente (ver docs/flujos-especiales.md). El usuario propio sale del
// token, pero su rol y vigencia se leen de la base: un token viejo no alcanza.
// Una solicitud no da acceso a nada; el vínculo nace solo al aceptarla.
@Service
@RequiredArgsConstructor
public class CaregiverRequestService {

    static final int SEARCH_LIMIT = 10;
    static final int SEND_LIMIT = 5;
    static final Duration LIMIT_WINDOW = Duration.ofMinutes(15);

    private static final String ONLY_PATIENT = "Solo un paciente puede hacer esto";
    private static final String ONLY_CAREGIVER = "Solo un tutor puede hacer esto";
    private static final String SEARCH_LIMIT_MESSAGE = "Hiciste demasiadas búsquedas. Probá de nuevo más tarde";
    private static final String SEND_LIMIT_MESSAGE = "Enviaste demasiadas solicitudes. Probá de nuevo más tarde";
    private static final String INVALID_RECIPIENT = "El destinatario debe ser un tutor existente";
    private static final String ALREADY_LINKED = "Ya tenés un vínculo activo con ese tutor";
    private static final String ALREADY_PENDING = "Ya hay una solicitud pendiente con ese tutor";
    private static final String NO_PENDING = "No hay una solicitud pendiente";
    private static final String PATIENT_UNAVAILABLE = "No se puede aceptar: el paciente ya no está disponible";

    private final CaregiverRequestRepository requestRepository;
    private final CaregiverLinkRepository linkRepository;
    private final UserRepository userRepository;
    private final CaregiverLinkService linkService;
    private final LoginAttemptService loginAttemptService;
    private final Clock clock;

    // Tutor vigente con ese email exacto: 0 o 1 resultado. "No existe" y "no es
    // tutor" responden igual.
    public List<CaregiverSearchResultDTO> search(AuthenticatedUser principal, String email) {
        User patient = requireActive(principal.id(), User.Role.PATIENT, ONLY_PATIENT);
        loginAttemptService.registerRequest("caregiver-search-user:" + patient.getId(), SEARCH_LIMIT,
                LIMIT_WINDOW, SEARCH_LIMIT_MESSAGE);
        return userRepository
                .findByEmailAndRoleAndDeletedAtIsNull(UserService.normalizeEmail(email), User.Role.CAREGIVER)
                .map(CaregiverSearchResultDTO::new)
                .stream()
                .toList();
    }

    // Sin @Transactional: cada escritura confirma sola y la clave duplicada se
    // puede atrapar acá
    public CaregiverRequestDTO send(AuthenticatedUser principal, UUID caregiverId) {
        User patient = requireActive(principal.id(), User.Role.PATIENT, ONLY_PATIENT);
        loginAttemptService.registerRequest("caregiver-request-user:" + patient.getId(), SEND_LIMIT,
                LIMIT_WINDOW, SEND_LIMIT_MESSAGE);
        User caregiver = findActive(caregiverId, User.Role.CAREGIVER)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, INVALID_RECIPIENT));
        CaregiverLinkId pair = new CaregiverLinkId(caregiver.getId(), patient.getId());
        if (linkRepository.findById(pair).filter(link -> link.getDeletedAt() == null).isPresent()) {
            throw conflict(ALREADY_LINKED);
        }

        LocalDateTime now = LocalDateTime.now(clock);
        if (requestRepository.reopenIfNotPending(caregiver.getId(), patient.getId(), now) == 0) {
            // Sin filas reabiertas: o ya está pendiente o nunca hubo una
            if (requestRepository.findById(pair).isPresent()) {
                throw conflict(ALREADY_PENDING);
            }
            try {
                requestRepository.saveAndFlush(CaregiverRequest.builder()
                        .id(pair)
                        .caregiver(caregiver)
                        .patient(patient)
                        .status(CaregiverRequestStatus.PENDING)
                        .requestedAt(now)
                        .build());
            } catch (DataIntegrityViolationException e) {
                // Otro envío del mismo par insertó primero
                throw conflict(ALREADY_PENDING);
            }
        }
        return new CaregiverRequestDTO(caregiver.getId(), patient.getId(), CaregiverRequestStatus.PENDING, now);
    }

    public List<IncomingCaregiverRequestDTO> incoming(AuthenticatedUser principal) {
        requireActive(principal.id(), User.Role.CAREGIVER, ONLY_CAREGIVER);
        return requestRepository.findPendingReceivedByCaregiver(principal.id()).stream()
                .map(IncomingCaregiverRequestDTO::new)
                .toList();
    }

    public List<OutgoingCaregiverRequestDTO> outgoing(AuthenticatedUser principal) {
        requireActive(principal.id(), User.Role.PATIENT, ONLY_PATIENT);
        return requestRepository.findPendingOrRejectedSentByPatient(principal.id()).stream()
                .map(OutgoingCaregiverRequestDTO::new)
                .toList();
    }

    // La solicitud y el vínculo se guardan juntos o no se guarda nada
    @Transactional
    public CaregiverLink accept(AuthenticatedUser principal, UUID patientId) {
        User caregiver = requireActive(principal.id(), User.Role.CAREGIVER, ONLY_CAREGIVER);
        requestRepository.findById(new CaregiverLinkId(caregiver.getId(), patientId))
                .filter(request -> request.getStatus() == CaregiverRequestStatus.PENDING
                        && request.getDeletedAt() == null)
                .orElseThrow(CaregiverRequestService::noPendingRequest);
        User patient = findActive(patientId, User.Role.PATIENT)
                .orElseThrow(() -> conflict(PATIENT_UNAVAILABLE));
        if (requestRepository.acceptIfPending(caregiver.getId(), patientId, LocalDateTime.now(clock)) == 0) {
            // La cancelaron o respondieron entre la lectura y el UPDATE
            throw noPendingRequest();
        }
        // El UPDATE vacía el contexto de persistencia: caregiver y patient quedan
        // desprendidos. Es seguro pasarlos igual: createOrReactivate usa sus ids para
        // la clave y los asocia al vínculo por relaciones sin cascada, que no los
        // modifican; sus datos ya están cargados y User no tiene colecciones perezosas.
        return linkService.createOrReactivate(caregiver, patient);
    }

    public void reject(AuthenticatedUser principal, UUID patientId) {
        requireActive(principal.id(), User.Role.CAREGIVER, ONLY_CAREGIVER);
        if (requestRepository.rejectIfPending(principal.id(), patientId, LocalDateTime.now(clock)) == 0) {
            throw noPendingRequest();
        }
    }

    public void cancel(AuthenticatedUser principal, UUID caregiverId) {
        requireActive(principal.id(), User.Role.PATIENT, ONLY_PATIENT);
        if (requestRepository.cancelIfPending(caregiverId, principal.id(), LocalDateTime.now(clock)) == 0) {
            throw noPendingRequest();
        }
    }

    // 403 si el usuario del token no existe, está dado de baja o tiene otro rol
    private User requireActive(UUID userId, User.Role role, String message) {
        return findActive(userId, role)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, message));
    }

    private Optional<User> findActive(UUID userId, User.Role role) {
        return Optional.ofNullable(userId)
                .flatMap(userRepository::findById)
                .filter(user -> user.getDeletedAt() == null && user.getRole() == role);
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    private static ResponseStatusException noPendingRequest() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, NO_PENDING);
    }
}
