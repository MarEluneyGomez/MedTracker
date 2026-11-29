package com.medtracker.medtracker.dto;

import com.medtracker.medtracker.model.CaregiverRequest;
import com.medtracker.medtracker.model.CaregiverRequest.CaregiverRequestStatus;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

// Solicitud enviada, como la ve el paciente: sin el email del tutor
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class OutgoingCaregiverRequestDTO {

    private UUID caregiverId;
    private String caregiverName;
    private CaregiverRequestStatus status;
    private LocalDateTime requestedAt;
    // null mientras está pendiente
    private LocalDateTime respondedAt;

    public OutgoingCaregiverRequestDTO(CaregiverRequest request) {
        this.caregiverId = request.getCaregiver().getId();
        this.caregiverName = request.getCaregiver().getName();
        this.status = request.getStatus();
        this.requestedAt = request.getRequestedAt();
        this.respondedAt = request.getRespondedAt();
    }
}
