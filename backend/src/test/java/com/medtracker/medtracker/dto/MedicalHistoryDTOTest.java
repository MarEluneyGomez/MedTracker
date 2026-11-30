package com.medtracker.medtracker.dto;

import com.medtracker.medtracker.model.MedicalHistory;
import com.medtracker.medtracker.model.User;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class MedicalHistoryDTOTest {

    private final User patient = User.builder().id(UUID.randomUUID()).name("Paciente")
            .role(User.Role.PATIENT).build();

    private MedicalHistory historyBy(User author) {
        return MedicalHistory.builder().id(UUID.randomUUID()).patient(patient).author(author)
                .diagnosis("Hipertension").notes("control").recordDate(LocalDateTime.of(2026, 10, 1, 9, 0))
                .build();
    }

    @Test
    void withoutAuthorTheThreeFieldsAreNullAndTheRestIsKept() {
        MedicalHistory history = historyBy(null);

        MedicalHistoryDTO dto = new MedicalHistoryDTO(history);

        assertThat(dto.getAuthorId()).isNull();
        assertThat(dto.getAuthorName()).isNull();
        assertThat(dto.getAuthorRole()).isNull();
        assertThat(dto.getId()).isEqualTo(history.getId());
        assertThat(dto.getPatientId()).isEqualTo(patient.getId());
        assertThat(dto.getDiagnosis()).isEqualTo("Hipertension");
        assertThat(dto.getNotes()).isEqualTo("control");
        assertThat(dto.getRecordDate()).isEqualTo(LocalDateTime.of(2026, 10, 1, 9, 0));
    }

    @Test
    void anAuthorWithThePatientsIdIsReportedAsPatient() {
        // Otra instancia y otro rol actual: solo cuenta que el id sea el del paciente
        User author = User.builder().id(patient.getId()).name("Paciente").role(User.Role.DOCTOR).build();

        MedicalHistoryDTO dto = new MedicalHistoryDTO(historyBy(author));

        assertThat(dto.getAuthorId()).isEqualTo(patient.getId());
        assertThat(dto.getAuthorName()).isEqualTo("Paciente");
        assertThat(dto.getAuthorRole()).isEqualTo(User.Role.PATIENT);
    }

    @Test
    void anAuthorWithAnotherIdIsReportedAsDoctor() {
        // Un medico revocado hoy es PATIENT: la entrada la sigue mostrando como de un medico
        User author = User.builder().id(UUID.randomUUID()).name("Medica").role(User.Role.PATIENT).build();

        MedicalHistoryDTO dto = new MedicalHistoryDTO(historyBy(author));

        assertThat(dto.getAuthorId()).isEqualTo(author.getId());
        assertThat(dto.getAuthorName()).isEqualTo("Medica");
        assertThat(dto.getAuthorRole()).isEqualTo(User.Role.DOCTOR);
    }

    @Test
    void aDeactivatedAuthorStillShowsTheirName() {
        User author = User.builder().id(UUID.randomUUID()).name("Medico de baja").role(User.Role.DOCTOR)
                .deletedAt(LocalDateTime.of(2026, 10, 3, 9, 0)).build();

        MedicalHistoryDTO dto = new MedicalHistoryDTO(historyBy(author));

        assertThat(dto.getAuthorId()).isEqualTo(author.getId());
        assertThat(dto.getAuthorName()).isEqualTo("Medico de baja");
        assertThat(dto.getAuthorRole()).isEqualTo(User.Role.DOCTOR);
    }
}
