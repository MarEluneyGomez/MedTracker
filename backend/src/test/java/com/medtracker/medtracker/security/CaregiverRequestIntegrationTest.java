package com.medtracker.medtracker.security;

import com.medtracker.medtracker.config.GlobalExceptionHandler;
import com.medtracker.medtracker.config.SecurityConfig;
import com.medtracker.medtracker.controller.CaregiverLinkController;
import com.medtracker.medtracker.controller.CaregiverRequestController;
import com.medtracker.medtracker.controller.TreatmentController;
import com.medtracker.medtracker.controller.UserController;
import com.medtracker.medtracker.model.CaregiverLink;
import com.medtracker.medtracker.model.CaregiverLinkId;
import com.medtracker.medtracker.model.CaregiverRequest;
import com.medtracker.medtracker.model.CaregiverRequest.CaregiverRequestStatus;
import com.medtracker.medtracker.model.User;
import com.medtracker.medtracker.repository.CaregiverLinkRepository;
import com.medtracker.medtracker.repository.CaregiverRequestRepository;
import com.medtracker.medtracker.repository.DoseRepository;
import com.medtracker.medtracker.repository.MedicalAppointmentRepository;
import com.medtracker.medtracker.repository.MedicalHistoryRepository;
import com.medtracker.medtracker.repository.MedicationRepository;
import com.medtracker.medtracker.repository.NotificationRepository;
import com.medtracker.medtracker.repository.ReminderRepository;
import com.medtracker.medtracker.repository.TreatmentRepository;
import com.medtracker.medtracker.repository.UserRepository;
import com.medtracker.medtracker.service.AccessPolicy;
import com.medtracker.medtracker.service.AccountDeactivationService;
import com.medtracker.medtracker.service.CaregiverLinkService;
import com.medtracker.medtracker.service.CaregiverRequestService;
import com.medtracker.medtracker.service.DoseGenerationService;
import com.medtracker.medtracker.service.LoginAttemptService;
import com.medtracker.medtracker.service.TreatmentService;
import com.medtracker.medtracker.service.UserService;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Endpoints de solicitudes de vínculo de punta a punta: cadena de seguridad
// real, controllers, services, AccessPolicy y GlobalExceptionHandler reales;
// solo los repositories (y el limitador y la baja de cuenta) son mocks.
@SpringJUnitWebConfig(CaregiverRequestIntegrationTest.TestConfig.class)
class CaregiverRequestIntegrationTest {

    private static final String SECRET = "secreto-de-prueba-con-al-menos-32-caracteres";
    private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    private static final LocalDateTime SENT_AT = LocalDateTime.of(2026, 10, 13, 12, 0);

    private static final String SEARCH = "/caregiver-requests/caregiver-search";
    private static final String SEND = "/caregiver-requests";
    private static final String ONLY_PATIENT = "Solo un paciente puede hacer esto";
    private static final String ONLY_CAREGIVER = "Solo un tutor puede hacer esto";
    private static final String NO_PENDING = "No hay una solicitud pendiente";
    private static final String UNREADABLE = "El cuerpo de la solicitud no es válido";

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import({SecurityConfig.class, RestAuthenticationEntryPoint.class, RestAccessDeniedHandler.class,
            GlobalExceptionHandler.class, CaregiverRequestController.class, CaregiverRequestService.class,
            CaregiverLinkController.class, CaregiverLinkService.class, UserController.class, UserService.class,
            TreatmentController.class, TreatmentService.class, AccessPolicy.class})
    static class TestConfig {
        @Bean
        Clock clock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }

        @Bean
        JwtService jwtService(Clock clock) {
            return new JwtService(SECRET, 60, clock);
        }

        @Bean
        UserRepository userRepository() {
            return Mockito.mock(UserRepository.class);
        }

        @Bean
        CaregiverRequestRepository caregiverRequestRepository() {
            return Mockito.mock(CaregiverRequestRepository.class);
        }

        @Bean
        CaregiverLinkRepository caregiverLinkRepository() {
            return Mockito.mock(CaregiverLinkRepository.class);
        }

        @Bean
        TreatmentRepository treatmentRepository() {
            return Mockito.mock(TreatmentRepository.class);
        }

        @Bean
        MedicationRepository medicationRepository() {
            return Mockito.mock(MedicationRepository.class);
        }

        @Bean
        ReminderRepository reminderRepository() {
            return Mockito.mock(ReminderRepository.class);
        }

        @Bean
        DoseRepository doseRepository() {
            return Mockito.mock(DoseRepository.class);
        }

        @Bean
        MedicalAppointmentRepository medicalAppointmentRepository() {
            return Mockito.mock(MedicalAppointmentRepository.class);
        }

        @Bean
        MedicalHistoryRepository medicalHistoryRepository() {
            return Mockito.mock(MedicalHistoryRepository.class);
        }

        @Bean
        NotificationRepository notificationRepository() {
            return Mockito.mock(NotificationRepository.class);
        }

        @Bean
        DoseGenerationService doseGenerationService() {
            return Mockito.mock(DoseGenerationService.class);
        }

        @Bean
        LoginAttemptService loginAttemptService() {
            return Mockito.mock(LoginAttemptService.class);
        }

        @Bean
        AccountDeactivationService accountDeactivationService() {
            return Mockito.mock(AccountDeactivationService.class);
        }
    }

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private JwtService jwtService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private CaregiverRequestRepository requestRepository;
    @Autowired
    private CaregiverLinkRepository linkRepository;
    @Autowired
    private TreatmentRepository treatmentRepository;
    @Autowired
    private LoginAttemptService loginAttemptService;

    private MockMvc mockMvc;

    private final User patient = user("Paciente", User.Role.PATIENT);
    private final User caregiver = user("Tutor", User.Role.CAREGIVER);
    private final CaregiverLinkId pair = new CaregiverLinkId(caregiver.getId(), patient.getId());

    private static User user(String name, User.Role role) {
        return User.builder().id(UUID.randomUUID()).name(name).email(name.toLowerCase() + "@mail.com")
                .passwordHash("hash").role(role).build();
    }

    @BeforeEach
    void setUp() {
        Mockito.reset(userRepository, requestRepository, linkRepository, treatmentRepository, loginAttemptService);
        when(userRepository.existsByIdAndDeletedAtIsNull(any())).thenReturn(true);
        when(userRepository.findById(patient.getId())).thenReturn(Optional.of(patient));
        when(userRepository.findById(caregiver.getId())).thenReturn(Optional.of(caregiver));
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters((Filter) context.getBean("springSecurityFilterChain"))
                .build();
    }

    private MockHttpServletRequestBuilder as(User who, MockHttpServletRequestBuilder request) {
        return request.header("Authorization", "Bearer " + jwtService.generateToken(who));
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static String searchBody(String email) {
        return "{\"email\":\"" + email + "\"}";
    }

    private String sendBody() {
        return "{\"caregiverId\":\"" + caregiver.getId() + "\"}";
    }

    // Email sintético de exactamente ese largo
    private static String emailOfLength(int length) {
        String domain = "@mail.com";
        return "a".repeat(length - domain.length()) + domain;
    }

    private CaregiverRequest request(CaregiverRequestStatus status) {
        return CaregiverRequest.builder().id(pair).caregiver(caregiver).patient(patient)
                .status(status).requestedAt(SENT_AT).build();
    }

    // El formato de error de la API: 5 claves, mensaje esperado y sin el valor rechazado
    private void assertError(ResultActions result, int code, String path, String message, String... forbidden)
            throws Exception {
        result.andExpect(status().is(code))
                .andExpect(jsonPath("$.length()").value(5))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(code))
                .andExpect(jsonPath("$.error").exists())
                .andExpect(jsonPath("$.message").value(message))
                .andExpect(jsonPath("$.path").value(path));
        for (String value : forbidden) {
            result.andExpect(content().string(not(containsString(value))));
        }
    }

    // ---------------------------------------------------------------- 401

    @Test
    void everyCaregiverRequestEndpointRequiresAToken() throws Exception {
        for (MockHttpServletRequestBuilder anonymous : List.of(
                json(post(SEARCH), searchBody("tutor@mail.com")),
                json(post(SEND), sendBody()),
                get("/caregiver-requests/incoming"),
                get("/caregiver-requests/outgoing"),
                put("/caregiver-requests/" + patient.getId() + "/accept"),
                put("/caregiver-requests/" + patient.getId() + "/reject"),
                delete("/caregiver-requests/" + caregiver.getId()))) {
            mockMvc.perform(anonymous).andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(requestRepository, linkRepository);
    }

    // ---------------------------------------------------------------- 400 del cuerpo

    @Test
    void searchNeedsANonBlankEmail() throws Exception {
        for (String body : List.of("{}", "{\"email\":null}", searchBody(""), searchBody("   "))) {
            assertError(mockMvc.perform(as(patient, json(post(SEARCH), body))), 400, SEARCH,
                    "Campos inválidos: email");
        }
        verify(userRepository, never()).findByEmailAndRoleAndDeletedAtIsNull(any(), any());
    }

    @Test
    void searchRejectsAnEmailLongerThan254MeasuredBeforeNormalizing() throws Exception {
        String tooLong = emailOfLength(255);
        // 253 caracteres más un espacio a cada lado: normalizado entraría, sin normalizar no
        String padded = " " + emailOfLength(253) + " ";

        for (String email : List.of(tooLong, padded)) {
            assertError(mockMvc.perform(as(patient, json(post(SEARCH), searchBody(email)))), 400, SEARCH,
                    "Campos inválidos: email", email.trim());
        }
        verify(userRepository, never()).findByEmailAndRoleAndDeletedAtIsNull(any(), any());
    }

    @Test
    void searchAcceptsAnEmailOfExactly254Characters() throws Exception {
        String limit = emailOfLength(254);

        mockMvc.perform(as(patient, json(post(SEARCH), searchBody(limit))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        verify(userRepository).findByEmailAndRoleAndDeletedAtIsNull(limit, User.Role.CAREGIVER);
    }

    @Test
    void sendNeedsACaregiverId() throws Exception {
        for (String body : List.of("{}", "{\"caregiverId\":null}")) {
            assertError(mockMvc.perform(as(patient, json(post(SEND), body))), 400, SEND,
                    "Campos inválidos: caregiverId");
        }
        verifyNoInteractions(requestRepository);
    }

    @Test
    void sendRejectsACaregiverIdThatIsNotAUuid() throws Exception {
        assertError(mockMvc.perform(as(patient, json(post(SEND), "{\"caregiverId\":\"no-es-uuid\"}"))), 400, SEND,
                UNREADABLE, "no-es-uuid");
        verifyNoInteractions(requestRepository);
    }

    @Test
    void malformedJsonUsesTheSameErrorFormatInBothBodies() throws Exception {
        assertError(mockMvc.perform(as(patient, json(post(SEARCH), "{\"email\":"))), 400, SEARCH, UNREADABLE);
        assertError(mockMvc.perform(as(patient, json(post(SEND), "{\"caregiverId\""))), 400, SEND, UNREADABLE);
        verifyNoInteractions(requestRepository);
    }

    // ---------------------------------------------------------------- 403 de rol

    @Test
    void patientEndpointsCheckTheRoleInTheDatabaseNotInTheToken() throws Exception {
        // Los tokens se firman con PATIENT y después la fila pasa a otro rol
        List<MockHttpServletRequestBuilder> requests = List.of(
                as(patient, json(post(SEARCH), searchBody("tutor@mail.com"))),
                as(patient, json(post(SEND), sendBody())),
                as(patient, get("/caregiver-requests/outgoing")),
                as(patient, delete("/caregiver-requests/" + caregiver.getId())));
        patient.setRole(User.Role.CAREGIVER);

        for (MockHttpServletRequestBuilder request : requests) {
            mockMvc.perform(request)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.message").value(ONLY_PATIENT));
        }
        verifyNoInteractions(requestRepository);
    }

    @Test
    void caregiverEndpointsCheckTheRoleInTheDatabaseNotInTheToken() throws Exception {
        List<MockHttpServletRequestBuilder> requests = List.of(
                as(caregiver, get("/caregiver-requests/incoming")),
                as(caregiver, put("/caregiver-requests/" + patient.getId() + "/accept")),
                as(caregiver, put("/caregiver-requests/" + patient.getId() + "/reject")));
        caregiver.setRole(User.Role.PATIENT);

        for (MockHttpServletRequestBuilder request : requests) {
            mockMvc.perform(request)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.message").value(ONLY_CAREGIVER));
        }
        verifyNoInteractions(requestRepository, linkRepository);
    }

    // ---------------------------------------------------------------- respuestas felices

    @Test
    void searchReturnsOnlyIdAndName() throws Exception {
        when(userRepository.findByEmailAndRoleAndDeletedAtIsNull("tutor@mail.com", User.Role.CAREGIVER))
                .thenReturn(Optional.of(caregiver));

        mockMvc.perform(as(patient, json(post(SEARCH), searchBody("  Tutor@Mail.com "))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].length()").value(2))
                .andExpect(jsonPath("$[0].id").value(caregiver.getId().toString()))
                .andExpect(jsonPath("$[0].name").value("Tutor"))
                .andExpect(content().string(not(containsString("@"))));
    }

    @Test
    void sendReturns201WithTheRequest() throws Exception {
        mockMvc.perform(as(patient, json(post(SEND), sendBody())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$.caregiverId").value(caregiver.getId().toString()))
                .andExpect(jsonPath("$.patientId").value(patient.getId().toString()))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.requestedAt").value(DateTimeFormatter.ISO_LOCAL_DATE_TIME
                        .format(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC))))
                .andExpect(content().string(not(containsString("@"))));

        verify(requestRepository).saveAndFlush(any(CaregiverRequest.class));
    }

    @Test
    void incomingReturnsThePatientWithoutEmail() throws Exception {
        when(requestRepository.findPendingReceivedByCaregiver(caregiver.getId()))
                .thenReturn(List.of(request(CaregiverRequestStatus.PENDING)));

        mockMvc.perform(as(caregiver, get("/caregiver-requests/incoming")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].length()").value(3))
                .andExpect(jsonPath("$[0].patientId").value(patient.getId().toString()))
                .andExpect(jsonPath("$[0].patientName").value("Paciente"))
                .andExpect(jsonPath("$[0].requestedAt").value("2026-10-13T12:00:00"))
                .andExpect(content().string(not(containsString("@"))));
    }

    @Test
    void outgoingReturnsTheCaregiverWithoutEmail() throws Exception {
        when(requestRepository.findPendingOrRejectedSentByPatient(patient.getId()))
                .thenReturn(List.of(request(CaregiverRequestStatus.PENDING)));

        mockMvc.perform(as(patient, get("/caregiver-requests/outgoing")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].length()").value(5))
                .andExpect(jsonPath("$[0].caregiverId").value(caregiver.getId().toString()))
                .andExpect(jsonPath("$[0].caregiverName").value("Tutor"))
                .andExpect(jsonPath("$[0].status").value("PENDING"))
                .andExpect(jsonPath("$[0].requestedAt").value("2026-10-13T12:00:00"))
                .andExpect(jsonPath("$[0].respondedAt").value(nullValue()))
                .andExpect(content().string(not(containsString("@"))));
    }

    @Test
    void acceptReturns200WithTheLink() throws Exception {
        when(requestRepository.findById(pair)).thenReturn(Optional.of(request(CaregiverRequestStatus.PENDING)));
        when(requestRepository.acceptIfPending(any(), any(), any())).thenReturn(1);
        when(linkRepository.save(any(CaregiverLink.class))).thenAnswer(inv -> {
            CaregiverLink link = inv.getArgument(0);
            link.setCreatedAt(SENT_AT);
            link.setUpdatedAt(SENT_AT);
            return link;
        });

        mockMvc.perform(as(caregiver, put("/caregiver-requests/" + patient.getId() + "/accept")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$.caregiverId").value(caregiver.getId().toString()))
                .andExpect(jsonPath("$.patientId").value(patient.getId().toString()))
                .andExpect(jsonPath("$.createdAt").value("2026-10-13T12:00:00"))
                .andExpect(jsonPath("$.updatedAt").value("2026-10-13T12:00:00"))
                .andExpect(content().string(not(containsString("@"))));
    }

    @Test
    void rejectAndCancelReturn204WithoutBody() throws Exception {
        when(requestRepository.rejectIfPending(any(), any(), any())).thenReturn(1);
        when(requestRepository.cancelIfPending(any(), any(), any())).thenReturn(1);

        mockMvc.perform(as(caregiver, put("/caregiver-requests/" + patient.getId() + "/reject")))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
        mockMvc.perform(as(patient, delete("/caregiver-requests/" + caregiver.getId())))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        // El usuario propio sale del token y la otra persona de la ruta
        verify(requestRepository).rejectIfPending(eq(caregiver.getId()), eq(patient.getId()), any());
        verify(requestRepository).cancelIfPending(eq(caregiver.getId()), eq(patient.getId()), any());
    }

    // ---------------------------------------------------------------- 404 y 409

    @Test
    void acceptRejectAndCancelWithoutAPendingRequestAre404() throws Exception {
        String accept = "/caregiver-requests/" + patient.getId() + "/accept";
        String reject = "/caregiver-requests/" + patient.getId() + "/reject";
        String cancel = "/caregiver-requests/" + caregiver.getId();

        assertError(mockMvc.perform(as(caregiver, put(accept))), 404, accept, NO_PENDING);
        assertError(mockMvc.perform(as(caregiver, put(reject))), 404, reject, NO_PENDING);
        assertError(mockMvc.perform(as(patient, delete(cancel))), 404, cancel, NO_PENDING);
        verify(linkRepository, never()).save(any());
    }

    @Test
    void sendIs409WithAnActiveLinkOrAPendingRequest() throws Exception {
        when(linkRepository.findById(pair)).thenReturn(Optional.of(
                CaregiverLink.builder().id(pair).caregiver(caregiver).patient(patient).build()));
        assertError(mockMvc.perform(as(patient, json(post(SEND), sendBody()))), 409, SEND,
                "Ya tenés un vínculo activo con ese tutor");

        when(linkRepository.findById(pair)).thenReturn(Optional.empty());
        when(requestRepository.findById(pair)).thenReturn(Optional.of(request(CaregiverRequestStatus.PENDING)));
        assertError(mockMvc.perform(as(patient, json(post(SEND), sendBody()))), 409, SEND,
                "Ya hay una solicitud pendiente con ese tutor");
        verify(requestRepository, never()).saveAndFlush(any());
    }

    @Test
    void sendIs409WhenAnotherSendInsertedTheSamePairFirst() throws Exception {
        when(requestRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicada"));

        assertError(mockMvc.perform(as(patient, json(post(SEND), sendBody()))), 409, SEND,
                "Ya hay una solicitud pendiente con ese tutor");
    }

    @Test
    void acceptIs409WhenThePatientIsNoLongerAvailable() throws Exception {
        when(requestRepository.findById(pair)).thenReturn(Optional.of(request(CaregiverRequestStatus.PENDING)));
        patient.setDeletedAt(SENT_AT);
        String accept = "/caregiver-requests/" + patient.getId() + "/accept";

        assertError(mockMvc.perform(as(caregiver, put(accept))), 409, accept,
                "No se puede aceptar: el paciente ya no está disponible");
        verify(linkRepository, never()).save(any());
    }

    // ---------------------------------------------------------------- 429

    // El limitador es simulado: lanza el 429 solo si recibe la clave, el tope, la ventana
    // y el mensaje reales de cada operación
    private void givenTheLimitIsReached(String key, int max, String message) {
        doThrow(new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, message))
                .when(loginAttemptService)
                .registerRequest(eq(key), eq(max), eq(Duration.ofMinutes(15)), eq(message));
    }

    @Test
    void searchOverTheLimitIs429InTheApiErrorFormat() throws Exception {
        String message = "Hiciste demasiadas búsquedas. Probá de nuevo más tarde";
        givenTheLimitIsReached("caregiver-search-user:" + patient.getId(), 10, message);

        assertError(mockMvc.perform(as(patient, json(post(SEARCH), searchBody("tutor@mail.com")))), 429, SEARCH,
                message, "tutor@mail.com");

        verify(userRepository, never()).findByEmailAndRoleAndDeletedAtIsNull(any(), any());
    }

    @Test
    void sendOverTheLimitIs429InTheApiErrorFormat() throws Exception {
        String message = "Enviaste demasiadas solicitudes. Probá de nuevo más tarde";
        givenTheLimitIsReached("caregiver-request-user:" + patient.getId(), 5, message);

        assertError(mockMvc.perform(as(patient, json(post(SEND), sendBody()))), 429, SEND,
                message, caregiver.getId().toString());

        verifyNoInteractions(requestRepository, linkRepository);
    }

    // ---------------------------------------------------------------- UUID mal formado en la ruta

    @Test
    void aMalformedUuidInTheRouteIs400WithoutEchoingTheValue() throws Exception {
        String bad = "no-es-uuid";
        String accept = "/caregiver-requests/" + bad + "/accept";
        String reject = "/caregiver-requests/" + bad + "/reject";
        String cancel = "/caregiver-requests/" + bad;
        String badPatient = "El valor del parámetro 'patientId' no es válido";

        assertMalformedId(mockMvc.perform(as(caregiver, put(accept))), accept, badPatient, bad);
        assertMalformedId(mockMvc.perform(as(caregiver, put(reject))), reject, badPatient, bad);
        assertMalformedId(mockMvc.perform(as(patient, delete(cancel))), cancel,
                "El valor del parámetro 'caregiverId' no es válido", bad);

        verifyNoInteractions(requestRepository, linkRepository);
    }

    // "path" es la URI pedida y por eso contiene el valor: fuera de ese campo no puede aparecer
    private void assertMalformedId(ResultActions result, String path, String message, String bad) throws Exception {
        assertError(result, 400, path, message);
        String body = result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(body.replace(path, "")).doesNotContain(bad);
    }

    // ---------------------------------------------------------------- una solicitud no da acceso

    @Test
    void aPendingRequestGivesTheCaregiverNoAccessToThePatient() throws Exception {
        when(requestRepository.findById(pair)).thenReturn(Optional.of(request(CaregiverRequestStatus.PENDING)));
        when(requestRepository.findPendingReceivedByCaregiver(caregiver.getId()))
                .thenReturn(List.of(request(CaregiverRequestStatus.PENDING)));
        when(userRepository.findByIdInAndDeletedAtIsNull(any())).thenAnswer(inv -> {
            java.util.Collection<UUID> ids = inv.getArgument(0);
            return java.util.stream.Stream.of(patient, caregiver).filter(u -> ids.contains(u.getId())).toList();
        });

        mockMvc.perform(as(caregiver, get("/users/" + patient.getId()))).andExpect(status().isNotFound());
        mockMvc.perform(as(caregiver, get("/treatments/user/" + patient.getId()))).andExpect(status().isForbidden());
        mockMvc.perform(as(caregiver, get("/users")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(caregiver.getId().toString()));

        // Las consultas de acceso miran solo caregiver_link: ninguna lee la solicitud
        verify(linkRepository, atLeastOnce()).existsActiveBetweenActiveUsers(caregiver.getId(), patient.getId());
        verifyNoInteractions(requestRepository, treatmentRepository);
    }

    // ---------------------------------------------------------------- alta directa eliminada

    // La ruta ya no tiene ningún handler: 404 con token y, sin token, el 401 de siempre
    @Test
    void theDirectLinkRegistrationNoLongerExists() throws Exception {
        String body = "{\"caregiver\":{\"id\":\"" + caregiver.getId() + "\"},\"patient\":{\"id\":\""
                + patient.getId() + "\"}}";
        String path = "/caregiver-links/register";

        assertError(mockMvc.perform(as(patient, json(post(path), body))), 404, path, "Recurso no encontrado");
        mockMvc.perform(json(post(path), body)).andExpect(status().isUnauthorized());
        verifyNoInteractions(linkRepository);
    }
}
