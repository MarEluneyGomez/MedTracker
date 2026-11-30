package com.medtracker.medtracker.dto;

import com.medtracker.medtracker.model.User;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

// Pedido de alta como médico, tal como lo ve su propio dueño (va dentro de
// UserDTO). No usar en respuestas sobre otros usuarios.
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class DoctorRequestDTO {

    private User.DoctorRequestStatus status;
    private String specialty;
    private User.LicenseType licenseType;
    private String licenseNumber;
    private String licenseProvince;
    private LocalDateTime requestedAt;
    // null salvo con el pedido REJECTED (y aun así puede no haber motivo)
    private String rejectionReason;

    public DoctorRequestDTO(User user) {
        this.status = user.getDoctorRequestStatus();
        this.specialty = user.getDoctorSpecialty();
        this.licenseType = user.getDoctorLicenseType();
        this.licenseNumber = user.getDoctorLicenseNumber();
        this.licenseProvince = user.getDoctorLicenseProvince();
        this.requestedAt = user.getDoctorRequestedAt();
        this.rejectionReason = this.status == User.DoctorRequestStatus.REJECTED
                ? user.getDoctorRequestRejectionReason() : null;
    }
}
