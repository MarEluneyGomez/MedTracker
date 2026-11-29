package com.medtracker.medtracker.dto;

import com.medtracker.medtracker.model.User;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

// Versión reducida de un usuario para quien puede verlo (uno mismo, un vinculado
// o la contraparte de una cita): sin fcmToken ni fechas. La especialidad y la
// matrícula van solo para un médico con el pedido aprobado.
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class UserSummaryDTO {

    private UUID id;
    private String name;
    private String email;
    private User.Role role;
    private String specialty;
    private User.LicenseType licenseType;
    private String licenseNumber;
    private String licenseProvince;

    public UserSummaryDTO(User user) {
        this.id = user.getId();
        this.name = user.getName();
        this.email = user.getEmail();
        this.role = user.getRole();
        if (user.getRole() == User.Role.DOCTOR
                && user.getDoctorRequestStatus() == User.DoctorRequestStatus.APPROVED) {
            this.specialty = user.getDoctorSpecialty();
            this.licenseType = user.getDoctorLicenseType();
            this.licenseNumber = user.getDoctorLicenseNumber();
            this.licenseProvince = user.getDoctorLicenseProvince();
        }
    }
}
