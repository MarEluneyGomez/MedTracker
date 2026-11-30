package com.medtracker.medtracker.dto;

import com.medtracker.medtracker.model.User;
import com.medtracker.medtracker.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.repository.Query;

import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// Qué datos del pedido de médico sale en cada DTO según el rol y el estado
class DoctorRequestDtoMappingTest {

    private static final LocalDateTime REQUESTED_AT = LocalDateTime.of(2026, 9, 15, 10, 30);

    // Usuario con los datos de matrícula cargados y el rol y estado indicados
    private static User user(User.Role role, User.DoctorRequestStatus status) {
        return User.builder().id(UUID.randomUUID()).name("Ana").email("ana@mail.com").role(role)
                .doctorSpecialty("Cardiología").doctorLicenseType(User.LicenseType.PROVINCIAL)
                .doctorLicenseNumber("MP-1234").doctorLicenseProvince("Córdoba")
                .doctorRequestStatus(status).doctorRequestedAt(REQUESTED_AT).build();
    }

    // Médico dado de alta antes del cambio: sin ningún dato del pedido
    private static User oldDoctor() {
        return User.builder().id(UUID.randomUUID()).name("Ana").email("ana@mail.com").role(User.Role.DOCTOR).build();
    }

    @Test
    void userDtoHasNoDoctorRequestWhenTheStatusIsNull() {
        User never = User.builder().id(UUID.randomUUID()).role(User.Role.PATIENT).build();

        assertThat(new UserDTO(never).getDoctorRequest()).isNull();
        assertThat(new UserDTO(oldDoctor()).getDoctorRequest()).isNull();
    }

    @Test
    void userDtoCarriesTheSixFieldsForEveryStatus() {
        for (User.DoctorRequestStatus status : User.DoctorRequestStatus.values()) {
            DoctorRequestDTO request = new UserDTO(user(User.Role.PATIENT, status)).getDoctorRequest();

            assertThat(request.getStatus()).isEqualTo(status);
            assertThat(request.getSpecialty()).isEqualTo("Cardiología");
            assertThat(request.getLicenseType()).isEqualTo(User.LicenseType.PROVINCIAL);
            assertThat(request.getLicenseNumber()).isEqualTo("MP-1234");
            assertThat(request.getLicenseProvince()).isEqualTo("Córdoba");
            assertThat(request.getRequestedAt()).isEqualTo(REQUESTED_AT);
        }
    }

    @Test
    void userDtoShowsTheRejectionReasonOnlyWhenRejected() {
        for (User.DoctorRequestStatus status : User.DoctorRequestStatus.values()) {
            User user = user(User.Role.PATIENT, status);
            user.setDoctorRequestRejectionReason("Matrícula no encontrada");

            String reason = new UserDTO(user).getDoctorRequest().getRejectionReason();

            assertThat(reason).isEqualTo(
                    status == User.DoctorRequestStatus.REJECTED ? "Matrícula no encontrada" : null);
        }
    }

    // Sin base no se ejecuta el UPDATE: solo comprueba que el texto de la
    // consulta del reenvío borre el motivo
    @Test
    void resendingTheRequestClearsTheRejectionReason() {
        Method resend = Arrays.stream(UserRepository.class.getMethods())
                .filter(method -> method.getName().equals("updateDoctorRequestIfPatient"))
                .findFirst().orElseThrow();

        assertThat(resend.getAnnotation(Query.class).value())
                .contains("u.doctorRequestRejectionReason = null");
    }

    @Test
    void doctorSummaryShowsTheLicenseOnlyWhenApproved() {
        DoctorSummaryDTO approved = new DoctorSummaryDTO(
                user(User.Role.DOCTOR, User.DoctorRequestStatus.APPROVED));

        assertThat(approved.getSpecialty()).isEqualTo("Cardiología");
        assertThat(approved.getLicenseType()).isEqualTo(User.LicenseType.PROVINCIAL);
        assertThat(approved.getLicenseNumber()).isEqualTo("MP-1234");
        assertThat(approved.getLicenseProvince()).isEqualTo("Córdoba");
    }

    @Test
    void doctorSummaryHidesTheLicenseWhenPendingRejectedOrWithoutData() {
        for (User doctor : new User[] {user(User.Role.DOCTOR, User.DoctorRequestStatus.PENDING),
                user(User.Role.DOCTOR, User.DoctorRequestStatus.REJECTED), user(User.Role.DOCTOR, null),
                oldDoctor()}) {
            DoctorSummaryDTO summary = new DoctorSummaryDTO(doctor);

            assertThat(summary.getId()).isEqualTo(doctor.getId());
            assertThat(summary.getName()).isEqualTo("Ana");
            assertThat(summary.getSpecialty()).isNull();
            assertThat(summary.getLicenseType()).isNull();
            assertThat(summary.getLicenseNumber()).isNull();
            assertThat(summary.getLicenseProvince()).isNull();
        }
    }

    @Test
    void userSummaryShowsTheLicenseOnlyForAnApprovedDoctor() {
        UserSummaryDTO approved = new UserSummaryDTO(user(User.Role.DOCTOR, User.DoctorRequestStatus.APPROVED));

        assertThat(approved.getSpecialty()).isEqualTo("Cardiología");
        assertThat(approved.getLicenseType()).isEqualTo(User.LicenseType.PROVINCIAL);
        assertThat(approved.getLicenseNumber()).isEqualTo("MP-1234");
        assertThat(approved.getLicenseProvince()).isEqualTo("Córdoba");
    }

    @Test
    void userSummaryHidesTheLicenseOfNonApprovedDoctorsAndOfAnyNonDoctor() {
        for (User other : new User[] {user(User.Role.DOCTOR, User.DoctorRequestStatus.PENDING),
                user(User.Role.DOCTOR, User.DoctorRequestStatus.REJECTED), oldDoctor(),
                user(User.Role.PATIENT, User.DoctorRequestStatus.APPROVED),
                user(User.Role.CAREGIVER, User.DoctorRequestStatus.APPROVED),
                user(User.Role.PATIENT, User.DoctorRequestStatus.PENDING)}) {
            UserSummaryDTO summary = new UserSummaryDTO(other);

            assertThat(summary.getSpecialty()).isNull();
            assertThat(summary.getLicenseType()).isNull();
            assertThat(summary.getLicenseNumber()).isNull();
            assertThat(summary.getLicenseProvince()).isNull();
        }
    }
}
