package com.medtracker.medtracker.dto;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

// Body de POST /caregiver-requests. Solo nombra al tutor: el paciente sale del token.
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class CaregiverRequestCreateRequestDTO {

    @NotNull
    private UUID caregiverId;
}
