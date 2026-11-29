package com.medtracker.medtracker.dto;

import com.medtracker.medtracker.model.User;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

// Lo mínimo de un médico para elegirlo al agendar una cita: sin email ni
// datos del dispositivo, porque cualquier usuario autenticado puede listarlos.
// La especialidad y la matrícula van solo si el pedido está aprobado.
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class DoctorSummaryDTO {

    private UUID id;
    private String name;
    private String specialty;
    private User.LicenseType licenseType;
    private String licenseNumber;
    private String licenseProvince;

    public DoctorSummaryDTO(User user) {
        this.id = user.getId();
        this.name = user.getName();
        if (user.getDoctorRequestStatus() == User.DoctorRequestStatus.APPROVED) {
            this.specialty = user.getDoctorSpecialty();
            this.licenseType = user.getDoctorLicenseType();
            this.licenseNumber = user.getDoctorLicenseNumber();
            this.licenseProvince = user.getDoctorLicenseProvince();
        }
    }
}
