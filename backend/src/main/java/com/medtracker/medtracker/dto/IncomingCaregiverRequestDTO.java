package com.medtracker.medtracker.dto;

import com.medtracker.medtracker.model.CaregiverRequest;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

// Solicitud recibida, como la ve el tutor: sin el email del paciente
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class IncomingCaregiverRequestDTO {

    private UUID patientId;
    private String patientName;
    private LocalDateTime requestedAt;

    public IncomingCaregiverRequestDTO(CaregiverRequest request) {
        this.patientId = request.getPatient().getId();
        this.patientName = request.getPatient().getName();
        this.requestedAt = request.getRequestedAt();
    }
}
