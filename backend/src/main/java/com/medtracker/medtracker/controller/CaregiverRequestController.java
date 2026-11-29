package com.medtracker.medtracker.controller;

import com.medtracker.medtracker.dto.CaregiverLinkDTO;
import com.medtracker.medtracker.dto.CaregiverRequestCreateRequestDTO;
import com.medtracker.medtracker.dto.CaregiverRequestDTO;
import com.medtracker.medtracker.dto.CaregiverSearchRequestDTO;
import com.medtracker.medtracker.dto.CaregiverSearchResultDTO;
import com.medtracker.medtracker.dto.IncomingCaregiverRequestDTO;
import com.medtracker.medtracker.dto.OutgoingCaregiverRequestDTO;
import com.medtracker.medtracker.security.AuthenticatedUser;
import com.medtracker.medtracker.service.CaregiverRequestService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

// Solicitudes de vínculo tutor-paciente. El usuario propio sale siempre del
// token; la ruta o el body nombran solo a la otra persona.
@RestController
@RequestMapping("/caregiver-requests")
public class CaregiverRequestController {

    private final CaregiverRequestService caregiverRequestService;

    public CaregiverRequestController(CaregiverRequestService caregiverRequestService) {
        this.caregiverRequestService = caregiverRequestService;
    }

    // El paciente busca un tutor por email. Es POST para que el email no quede en la URL.
    @PostMapping("/caregiver-search")
    public ResponseEntity<List<CaregiverSearchResultDTO>> search(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody CaregiverSearchRequestDTO request) {
        return ResponseEntity.ok(caregiverRequestService.search(principal, request.getEmail()));
    }

    // El paciente le manda una solicitud a un tutor
    @PostMapping
    public ResponseEntity<CaregiverRequestDTO> send(@AuthenticationPrincipal AuthenticatedUser principal,
                                                    @Valid @RequestBody CaregiverRequestCreateRequestDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(caregiverRequestService.send(principal, request.getCaregiverId()));
    }

    // Solicitudes pendientes que recibió el tutor
    @GetMapping("/incoming")
    public ResponseEntity<List<IncomingCaregiverRequestDTO>> incoming(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return ResponseEntity.ok(caregiverRequestService.incoming(principal));
    }

    // Solicitudes pendientes o rechazadas que envió el paciente
    @GetMapping("/outgoing")
    public ResponseEntity<List<OutgoingCaregiverRequestDTO>> outgoing(
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return ResponseEntity.ok(caregiverRequestService.outgoing(principal));
    }

    // El tutor acepta la solicitud de ese paciente y queda el vínculo
    @PutMapping("/{patientId}/accept")
    public ResponseEntity<CaregiverLinkDTO> accept(@AuthenticationPrincipal AuthenticatedUser principal,
                                                   @PathVariable UUID patientId) {
        return ResponseEntity.ok(new CaregiverLinkDTO(caregiverRequestService.accept(principal, patientId)));
    }

    // El tutor rechaza la solicitud de ese paciente
    @PutMapping("/{patientId}/reject")
    public ResponseEntity<Void> reject(@AuthenticationPrincipal AuthenticatedUser principal,
                                       @PathVariable UUID patientId) {
        caregiverRequestService.reject(principal, patientId);
        return ResponseEntity.noContent().build();
    }

    // El paciente cancela su solicitud pendiente a ese tutor
    @DeleteMapping("/{caregiverId}")
    public ResponseEntity<Void> cancel(@AuthenticationPrincipal AuthenticatedUser principal,
                                       @PathVariable UUID caregiverId) {
        caregiverRequestService.cancel(principal, caregiverId);
        return ResponseEntity.noContent().build();
    }
}
