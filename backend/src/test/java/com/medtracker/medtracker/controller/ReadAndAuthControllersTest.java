package com.medtracker.medtracker.controller;

import com.medtracker.medtracker.dto.DoctorApplicationRequestDTO;
import com.medtracker.medtracker.dto.DoseAdherenceDTO;
import com.medtracker.medtracker.model.Dose;
import com.medtracker.medtracker.model.Reminder;
import com.medtracker.medtracker.model.User;
import com.medtracker.medtracker.security.AuthenticatedUser;
import com.medtracker.medtracker.security.JwtService;
import com.medtracker.medtracker.service.AccountDeactivationService;
import com.medtracker.medtracker.service.DoseGenerationService;
import com.medtracker.medtracker.service.DoseService;
import com.medtracker.medtracker.service.RefreshTokenService;
import com.medtracker.medtracker.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Prueba el contrato HTTP de los endpoints nuevos (rutas, params y códigos)
// sin levantar el contexto completo ni la base
@ExtendWith(MockitoExtension.class)
class ReadAndAuthControllersTest {

    @Mock
    private UserService userService;
    @Mock
    private RefreshTokenService refreshTokenService;
    @Mock
    private DoseService doseService;
    @Mock
    private DoseGenerationService doseGenerationService;
    @Mock
    private AccountDeactivationService accountDeactivationService;

    private MockMvc mockMvc;
    private MockMvc mockMvcWithDevTools;
    private final AuthenticatedUser principal = new AuthenticatedUser(UUID.randomUUID(), User.Role.PATIENT);

    @BeforeEach
    void setUp() {
        // Los endpoints protegidos reciben el usuario del token vía @AuthenticationPrincipal
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, List.of()));
        mockMvc = MockMvcBuilders.standaloneSetup(
                new AuthController(userService, new JwtService(
                        "secreto-de-prueba-con-al-menos-32-caracteres", 60, Clock.systemUTC()), refreshTokenService),
                new UserController(userService, accountDeactivationService),
                new DoseController(doseService, doseGenerationService, false))
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .build();
        mockMvcWithDevTools = MockMvcBuilders.standaloneSetup(
                new DoseController(doseService, doseGenerationService, true))
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .build();
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private User user() {
        return User.builder().id(UUID.randomUUID()).name("Ana").email("ana@mail.com")
                .passwordHash("hash-secreto").role(User.Role.DOCTOR).fcmToken("token-privado").build();
    }

    @Test
    void loginReturnsTokenAndUserWithoutPasswordHash() throws Exception {
        User user = user();
        when(userService.login(eq("ana@mail.com"), eq("secreto"), any())).thenReturn(user);
        when(refreshTokenService.issue(user)).thenReturn(new RefreshTokenService.IssuedToken("refresh-de-prueba", 172800));

        mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"ana@mail.com\",\"password\":\"secreto\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(3600))
                .andExpect(jsonPath("$.refreshToken").value("refresh-de-prueba"))
                .andExpect(jsonPath("$.refreshExpiresIn").value(172800))
                .andExpect(jsonPath("$.user.email").value("ana@mail.com"))
                .andExpect(jsonPath("$.user.passwordHash").doesNotExist());
    }

    @Test
    void deactivateAnswers204AndPassesThePrincipalThePasswordAndTheRemoteAddress() throws Exception {
        mockMvc.perform(post("/users/me/deactivate").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"clave-de-prueba\",\"id\":\"" + UUID.randomUUID() + "\"}")
                        .with(request -> {
                            request.setRemoteAddr("10.2.3.4");
                            return request;
                        }))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        // El usuario sale del token: el id del body se ignora
        verify(accountDeactivationService).deactivate(principal, "clave-de-prueba", "10.2.3.4");
    }

    @Test
    void loginWithBlankFieldsIs400() throws Exception {
        mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest());
        verify(userService, never()).login(any(), any(), any());
    }

    @Test
    void loginWithWrongCredentialsIs401() throws Exception {
        when(userService.login(any(), any(), any()))
                .thenThrow(new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Credenciales incorrectas"));

        mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"ana@mail.com\",\"password\":\"mal\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void listDoctorsDoesNotExposeEmailRoleOrDeviceData() throws Exception {
        when(userService.findDoctors()).thenReturn(List.of(user()));

        mockMvc.perform(get("/users").param("role", "DOCTOR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").isNotEmpty())
                .andExpect(jsonPath("$[0].name").value("Ana"))
                .andExpect(jsonPath("$[0].email").doesNotExist())
                .andExpect(jsonPath("$[0].role").doesNotExist())
                .andExpect(jsonPath("$[0].fcmToken").doesNotExist())
                .andExpect(jsonPath("$[0].passwordHash").doesNotExist());
    }

    // Usuario con un pedido de médico cargado, en el estado indicado
    private User withDoctorRequest(User user, User.DoctorRequestStatus status) {
        user.setDoctorSpecialty("Cardiología");
        user.setDoctorLicenseType(User.LicenseType.PROVINCIAL);
        user.setDoctorLicenseNumber("MP-1234");
        user.setDoctorLicenseProvince("Córdoba");
        user.setDoctorRequestStatus(status);
        user.setDoctorRequestedAt(LocalDateTime.of(2026, 9, 15, 10, 30));
        return user;
    }

    @Test
    void doctorRequestAnswers204AndPassesThePrincipalAndOnlyTheDtoFields() throws Exception {
        mockMvc.perform(put("/users/me/doctor-request").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"specialty\":\"Cardiología\",\"licenseType\":\"PROVINCIAL\","
                                + "\"licenseNumber\":\"MP-1234\",\"licenseProvince\":\"Córdoba\","
                                + "\"id\":\"" + UUID.randomUUID() + "\",\"role\":\"DOCTOR\","
                                + "\"status\":\"APPROVED\",\"requestedAt\":\"2020-01-01T00:00:00\"}"))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        ArgumentCaptor<DoctorApplicationRequestDTO> captor = ArgumentCaptor.forClass(DoctorApplicationRequestDTO.class);
        verify(userService).requestDoctor(eq(principal), captor.capture());
        // El DTO no tiene dónde recibir id, rol, estado ni fecha
        assertThat(captor.getValue()).usingRecursiveComparison().isEqualTo(new DoctorApplicationRequestDTO(
                "Cardiología", User.LicenseType.PROVINCIAL, "MP-1234", "Córdoba"));
    }

    @Test
    void listDoctorsShowsTheLicenseOfApprovedDoctorsOnly() throws Exception {
        User approved = withDoctorRequest(user(), User.DoctorRequestStatus.APPROVED);
        User pending = withDoctorRequest(user(), User.DoctorRequestStatus.PENDING);
        User old = user();
        when(userService.findDoctors()).thenReturn(List.of(approved, pending, old));

        ResultActions result = mockMvc.perform(get("/users").param("role", "DOCTOR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].specialty").value("Cardiología"))
                .andExpect(jsonPath("$[0].licenseType").value("PROVINCIAL"))
                .andExpect(jsonPath("$[0].licenseNumber").value("MP-1234"))
                .andExpect(jsonPath("$[0].licenseProvince").value("Córdoba"));
        for (int i = 1; i <= 2; i++) {
            result.andExpect(jsonPath("$[" + i + "].name").value("Ana"))
                    .andExpect(jsonPath("$[" + i + "].specialty").value(nullValue()))
                    .andExpect(jsonPath("$[" + i + "].licenseType").value(nullValue()))
                    .andExpect(jsonPath("$[" + i + "].licenseNumber").value(nullValue()))
                    .andExpect(jsonPath("$[" + i + "].licenseProvince").value(nullValue()));
        }
    }

    @Test
    void ownProfileIncludesTheDoctorRequest() throws Exception {
        User me = withDoctorRequest(user(), User.DoctorRequestStatus.PENDING);
        me.setId(principal.id());
        me.setRole(User.Role.PATIENT);
        when(userService.findVisible(principal, me.getId())).thenReturn(me);

        mockMvc.perform(get("/users/" + me.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.doctorRequest.status").value("PENDING"))
                .andExpect(jsonPath("$.doctorRequest.specialty").value("Cardiología"))
                .andExpect(jsonPath("$.doctorRequest.licenseType").value("PROVINCIAL"))
                .andExpect(jsonPath("$.doctorRequest.licenseNumber").value("MP-1234"))
                .andExpect(jsonPath("$.doctorRequest.licenseProvince").value("Córdoba"))
                .andExpect(jsonPath("$.doctorRequest.requestedAt").value("2026-09-15T10:30:00"));
    }

    @Test
    void listUsersWithoutRoleReturnsOnlyRelatedUsersWithoutSensitiveFields() throws Exception {
        when(userService.findRelated(principal, null)).thenReturn(List.of(user()));

        mockMvc.perform(get("/users"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].fcmToken").doesNotExist())
                .andExpect(jsonPath("$[0].passwordHash").doesNotExist());
        verify(userService, never()).findDoctors();
    }

    @Test
    void listUsersWithAnotherRoleFiltersAmongRelatedUsersOnly() throws Exception {
        when(userService.findRelated(principal, User.Role.CAREGIVER)).thenReturn(List.of());

        mockMvc.perform(get("/users").param("role", "CAREGIVER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void ownProfileIncludesFcmTokenButAnotherUsersDoesNot() throws Exception {
        User me = user();
        me.setId(principal.id());
        User other = user();
        when(userService.findVisible(principal, me.getId())).thenReturn(me);
        when(userService.findVisible(principal, other.getId())).thenReturn(other);

        mockMvc.perform(get("/users/" + me.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fcmToken").value("token-privado"));
        mockMvc.perform(get("/users/" + other.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Ana"))
                .andExpect(jsonPath("$.fcmToken").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void dosesByUserUsesDateParam() throws Exception {
        UUID userId = UUID.randomUUID();
        when(doseService.findByUserAndDate(principal, userId, LocalDate.of(2026, 10, 14))).thenReturn(List.of());

        mockMvc.perform(get("/doses/user/" + userId).param("date", "2026-10-14"))
                .andExpect(status().isOk());
        verify(doseService).findByUserAndDate(principal, userId, LocalDate.of(2026, 10, 14));
    }

    @Test
    void dosesByUserWithoutDatePassesNullSoServiceUsesToday() throws Exception {
        UUID userId = UUID.randomUUID();
        when(doseService.findByUserAndDate(principal, userId, null)).thenReturn(List.of());

        mockMvc.perform(get("/doses/user/" + userId)).andExpect(status().isOk());
    }

    @Test
    void dosesByUserWithMalformedDateIs400() throws Exception {
        mockMvc.perform(get("/doses/user/" + UUID.randomUUID()).param("date", "14-10-2026"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void historyPassesRangeAndTreatmentToTheService() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID treatmentId = UUID.randomUUID();
        when(doseService.getHistory(principal, userId, LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31),
                treatmentId)).thenReturn(List.of());

        mockMvc.perform(get("/doses/user/" + userId + "/history").param("from", "2026-10-01")
                        .param("to", "2026-10-31").param("treatmentId", treatmentId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        verify(doseService).getHistory(principal, userId, LocalDate.of(2026, 10, 1),
                LocalDate.of(2026, 10, 31), treatmentId);
    }

    @Test
    void adherencePassesRangeAndTreatmentToTheService() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID treatmentId = UUID.randomUUID();
        when(doseService.getAdherence(principal, userId, LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31),
                treatmentId)).thenReturn(DoseAdherenceDTO.builder().from(LocalDate.of(2026, 10, 1))
                .to(LocalDate.of(2026, 10, 31)).treatmentId(treatmentId).build());

        mockMvc.perform(get("/doses/user/" + userId + "/adherence").param("from", "2026-10-01")
                        .param("to", "2026-10-31").param("treatmentId", treatmentId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("2026-10-01"))
                .andExpect(jsonPath("$.treatmentId").value(treatmentId.toString()));
        verify(doseService).getAdherence(principal, userId, LocalDate.of(2026, 10, 1),
                LocalDate.of(2026, 10, 31), treatmentId);
    }

    @Test
    void generateDailyWithDevToolsEnabledReturnsCreatedCount() throws Exception {
        when(doseGenerationService.generateForToday()).thenReturn(3);

        mockMvcWithDevTools.perform(post("/doses/generate-daily"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.generated").value(3));
    }

    // La toma que devuelve el service mockeado al confirmar; solo importa para armar el DoseDTO
    private Dose confirmedDose(UUID id, LocalDateTime confirmedAt) {
        return Dose.builder().id(id).reminder(Reminder.builder().id(UUID.randomUUID()).build())
                .scheduledAt(LocalDateTime.of(2026, 11, 18, 8, 0)).status(Dose.DoseStatus.CONFIRMED)
                .confirmedAt(confirmedAt).build();
    }

    // Ejecuta PUT /doses/{id}/confirm con el body dado y espera 200; el service debe recibir expected
    private void assertConfirmPassesToService(String body, LocalDateTime expected) throws Exception {
        UUID id = UUID.randomUUID();
        when(doseService.changeStatus(eq(principal), eq(id), eq(Dose.DoseStatus.CONFIRMED), eq(expected)))
                .thenReturn(confirmedDose(id, expected));
        MockHttpServletRequestBuilder request = put("/doses/" + id + "/confirm");
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }

        mockMvc.perform(request).andExpect(status().isOk());

        verify(doseService).changeStatus(principal, id, Dose.DoseStatus.CONFIRMED, expected);
    }

    @Test
    void confirmWithoutBodyPassesANullTimeToTheService() throws Exception {
        assertConfirmPassesToService(null, null);
    }

    @Test
    void confirmWithAnEmptyObjectPassesANullTimeToTheService() throws Exception {
        assertConfirmPassesToService("{}", null);
    }

    @Test
    void confirmWithANullTimePassesANullTimeToTheService() throws Exception {
        assertConfirmPassesToService("{\"confirmedAt\":null}", null);
    }

    @Test
    void confirmWithATimePassesItToTheService() throws Exception {
        assertConfirmPassesToService("{\"confirmedAt\":\"2026-11-18T08:05:00\"}",
                LocalDateTime.of(2026, 11, 18, 8, 5));
    }

    @Test
    void confirmIgnoresExtraFieldsInTheBody() throws Exception {
        assertConfirmPassesToService(
                "{\"confirmedAt\":\"2026-11-18T08:05:00\",\"status\":\"SKIPPED\",\"extra\":123}",
                LocalDateTime.of(2026, 11, 18, 8, 5));
    }

    @Test
    void confirmWithABodyButNoContentTypeIs415() throws Exception {
        // Cambio de comportamiento: antes un body sin Content-Type se ignoraba
        mockMvc.perform(put("/doses/" + UUID.randomUUID() + "/confirm")
                        .content("{\"confirmedAt\":\"2026-11-18T08:05:00\"}"))
                .andExpect(status().isUnsupportedMediaType());
        verify(doseService, never()).changeStatus(any(), any(), any(), any());
    }

    @Test
    void generateDailyWithDevToolsDisabledIs404AndDoesNotGenerate() throws Exception {
        mockMvc.perform(post("/doses/generate-daily"))
                .andExpect(status().isNotFound());
        verify(doseGenerationService, never()).generateForToday();
    }
}
