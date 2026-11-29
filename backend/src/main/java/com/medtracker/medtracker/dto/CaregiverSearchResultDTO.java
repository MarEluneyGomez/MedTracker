package com.medtracker.medtracker.dto;

import com.medtracker.medtracker.model.User;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

// Resultado de buscar un tutor por email: sin el email ni ningún otro dato
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class CaregiverSearchResultDTO {

    private UUID id;
    private String name;

    public CaregiverSearchResultDTO(User caregiver) {
        this.id = caregiver.getId();
        this.name = caregiver.getName();
    }
}
