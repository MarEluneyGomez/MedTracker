package com.medtracker.medtracker.dto;

import com.medtracker.medtracker.model.User;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

// Body de PUT /users/me/doctor-request. El usuario sale del JWT y cualquier
// otro campo del body (id, estado, fecha) se ignora. La provincia es solo para
// matrículas provinciales: UserService normaliza y valida el resto.
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class DoctorApplicationRequestDTO {

    @NotBlank
    @Size(max = 100)
    private String specialty;

    @NotNull
    @JsonDeserialize(using = LicenseTypeByName.class)
    private User.LicenseType licenseType;

    @NotBlank
    @Size(max = 20)
    private String licenseNumber;

    @Size(max = 100)
    private String licenseProvince;

    // Solo el nombre como texto: por defecto Jackson también acepta un número
    // (o "0") como posición dentro del enum. Un null sigue llegando como null.
    static final class LicenseTypeByName extends ValueDeserializer<User.LicenseType> {

        @Override
        public User.LicenseType deserialize(JsonParser parser, DeserializationContext context) {
            if (parser.hasToken(JsonToken.VALUE_STRING)) {
                String name = parser.getString().trim();
                for (User.LicenseType type : User.LicenseType.values()) {
                    if (type.name().equals(name)) {
                        return type;
                    }
                }
            }
            return context.reportInputMismatch(User.LicenseType.class, "Tipo de matrícula desconocido");
        }
    }
}
