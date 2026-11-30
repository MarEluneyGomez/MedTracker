package com.medtracker.medtracker.dto;

import com.medtracker.medtracker.model.MedicalHistory;
import com.medtracker.medtracker.model.User;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import lombok.Builder;

import java.time.LocalDateTime;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MedicalHistoryDTO {

    private UUID id;
    private UUID patientId;
    private String diagnosis;
    private String notes;
    private LocalDateTime recordDate;
    // Los tres van null si la entrada no tiene autor
    private UUID authorId;
    private String authorName;
    private User.Role authorRole;

    // Constructor auxiliar para mapear desde la entidad
    public MedicalHistoryDTO(MedicalHistory history) {
        this.id = history.getId();
        this.patientId = history.getPatient().getId();
        this.diagnosis = history.getDiagnosis();
        this.notes = history.getNotes();
        this.recordDate = history.getRecordDate();
        User author = history.getAuthor();
        if (author != null) {
            this.authorId = author.getId();
            this.authorName = author.getName();
            // No es el rol actual del usuario: dice si escribió el propio paciente o un médico
            this.authorRole = author.getId().equals(this.patientId) ? User.Role.PATIENT : User.Role.DOCTOR;
        }
    }
}
