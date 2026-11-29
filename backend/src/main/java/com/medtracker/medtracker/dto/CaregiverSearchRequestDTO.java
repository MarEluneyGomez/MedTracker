package com.medtracker.medtracker.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// Body de POST /caregiver-requests/caregiver-search. El tope se mide sobre el
// valor tal como llega: la normalización la hace CaregiverRequestService.
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class CaregiverSearchRequestDTO {

    @NotBlank
    @Size(max = 254)
    private String email;
}
