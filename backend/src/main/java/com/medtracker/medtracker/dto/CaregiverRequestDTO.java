package com.medtracker.medtracker.dto;

import com.medtracker.medtracker.model.CaregiverRequest.CaregiverRequestStatus;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

// Respuesta al enviar una solicitud
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class CaregiverRequestDTO {

    private UUID caregiverId;
    private UUID patientId;
    private CaregiverRequestStatus status;
    private LocalDateTime requestedAt;
}
