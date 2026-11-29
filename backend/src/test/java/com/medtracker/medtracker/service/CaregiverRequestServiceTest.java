package com.medtracker.medtracker.service;

import com.medtracker.medtracker.dto.CaregiverRequestDTO;
import com.medtracker.medtracker.dto.CaregiverSearchResultDTO;
import com.medtracker.medtracker.dto.IncomingCaregiverRequestDTO;
import com.medtracker.medtracker.dto.OutgoingCaregiverRequestDTO;
import com.medtracker.medtracker.model.CaregiverLink;
import com.medtracker.medtracker.model.CaregiverLinkId;
import com.medtracker.medtracker.model.CaregiverRequest;
import com.medtracker.medtracker.model.CaregiverRequest.CaregiverRequestStatus;
import com.medtracker.medtracker.model.User;
import com.medtracker.medtracker.repository.CaregiverLinkRepository;
import com.medtracker.medtracker.repository.CaregiverRequestRepository;
import com.medtracker.medtracker.repository.UserRepository;
import com.medtracker.medtracker.security.AuthenticatedUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CaregiverRequestServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 13, 12, 0);
    private static final Duration WINDOW = Duration.ofMinutes(15);
    private static final String SEARCH_LIMIT_MESSAGE = "Hiciste demasiadas búsquedas. Probá de nuevo más tarde";
    private static final String SEND_LIMIT_MESSAGE = "Enviaste demasiadas solicitudes. Probá de nuevo más tarde";
    private static final String ONLY_PATIENT = "Solo un paciente puede hacer esto";
    private static final String ONLY_CAREGIVER = "Solo un tutor puede hacer esto";
    private static final String INVALID_RECIPIENT = "El destinatario debe ser un tutor existente";
    private static final String ALREADY_LINKED = "Ya tenés un vínculo activo con ese tutor";
    private static final String ALREADY_PENDING = "Ya hay una solicitud pendiente con ese tutor";
    private static final String NO_PENDING = "No hay una solicitud pendiente";
    private static final String PATIENT_UNAVAILABLE = "No se puede aceptar: el paciente ya no está disponible";

    @Mock
    private CaregiverRequestRepository requestRepository;
    @Mock
    private CaregiverLinkRepository linkRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private CaregiverLinkService linkService;
    @Mock
    private LoginAttemptService loginAttemptService;

    private CaregiverRequestService service;

    private final User patient = user(User.Role.PATIENT, "Paula");
    private final User caregiver = user(User.Role.CAREGIVER, "Carlos");
    private final AuthenticatedUser patientPrincipal = new AuthenticatedUser(patient.getId(), User.Role.PATIENT);
    private final AuthenticatedUser caregiverPrincipal = new AuthenticatedUser(caregiver.getId(), User.Role.CAREGIVER);
    private final CaregiverLinkId pair = new CaregiverLinkId(caregiver.getId(), patient.getId());

    @BeforeEach
    void setUp() {
        service = new CaregiverRequestService(requestRepository, linkRepository, userRepository, linkService,
                loginAttemptService, Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
    }

    private static User user(User.Role role, String name) {
        return User.builder().id(UUID.randomUUID()).name(name).email(name + "@x.test").role(role).build();
    }

    private void givenInDatabase(User user) {
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
    }

    private CaregiverRequest request(CaregiverRequestStatus status) {
        return CaregiverRequest.builder().id(pair).caregiver(caregiver).patient(patient)
                .status(status).requestedAt(NOW.minusDays(1)).build();
    }

    private static void assertError(Throwable e, HttpStatus status, String message) {
        assertThat(e).isInstanceOfSatisfying(ResponseStatusException.class, ex -> {
            assertThat(ex.getStatusCode()).isEqualTo(status);
            assertThat(ex.getReason()).isEqualTo(message);
        });
    }

    // --- 403: rol leído de la base, sin consumir cupo ---

    // El usuario con ese id no sirve para la operación: otro rol, dado de baja o inexistente
    private void assertForbidden(User.Role requiredRole, String message, Consumer<AuthenticatedUser> call) {
        UUID id = UUID.randomUUID();
        // El token dice que tiene el rol correcto: manda la base
        AuthenticatedUser principal = new AuthenticatedUser(id, requiredRole);
        List<Optional<User>> stored = new ArrayList<>();
        for (User.Role role : User.Role.values()) {
            if (role != requiredRole) {
                stored.add(Optional.of(User.builder().id(id).role(role).build()));
            }
        }
        stored.add(Optional.of(User.builder().id(id).role(requiredRole).deletedAt(NOW).build()));
        stored.add(Optional.empty());

        for (Optional<User> current : stored) {
            when(userRepository.findById(id)).thenReturn(current);
            assertThatThrownBy(() -> call.accept(principal))
                    .satisfies(e -> assertError(e, HttpStatus.FORBIDDEN, message));
        }
        verifyNoInteractions(loginAttemptService, requestRepository, linkRepository, linkService);
    }

    @Test
    void searchByANonPatientIs403WithoutUsingTheLimiter() {
        assertForbidden(User.Role.PATIENT, ONLY_PATIENT, p -> service.search(p, "a@x.test"));
    }

    @Test
    void sendByANonPatientIs403WithoutUsingTheLimiter() {
        assertForbidden(User.Role.PATIENT, ONLY_PATIENT, p -> service.send(p, caregiver.getId()));
    }

    @Test
    void incomingForANonCaregiverIs403() {
        assertForbidden(User.Role.CAREGIVER, ONLY_CAREGIVER, p -> service.incoming(p));
    }

    @Test
    void outgoingForANonPatientIs403() {
        assertForbidden(User.Role.PATIENT, ONLY_PATIENT, p -> service.outgoing(p));
    }

    @Test
    void acceptByANonCaregiverIs403() {
        assertForbidden(User.Role.CAREGIVER, ONLY_CAREGIVER, p -> service.accept(p, patient.getId()));
    }

    @Test
    void rejectByANonCaregiverIs403() {
        assertForbidden(User.Role.CAREGIVER, ONLY_CAREGIVER, p -> service.reject(p, patient.getId()));
    }

    @Test
    void cancelByANonPatientIs403() {
        assertForbidden(User.Role.PATIENT, ONLY_PATIENT, p -> service.cancel(p, caregiver.getId()));
    }

    // --- Límite ---

    @Test
    void searchRegistersTheRequestWithItsOwnKeyLimitWindowAndMessage() {
        givenInDatabase(patient);

        service.search(patientPrincipal, "nadie@x.test");

        verify(loginAttemptService).registerRequest("caregiver-search-user:" + patient.getId(), 10, WINDOW,
                SEARCH_LIMIT_MESSAGE);
        verifyNoMoreInteractions(loginAttemptService);
        assertThat(SEARCH_LIMIT_MESSAGE).doesNotContain("fallidos", "contraseña");
    }

    @Test
    void sendRegistersTheRequestWithItsOwnKeyLimitWindowAndMessage() {
        givenPatientAndCaregiver();
        when(requestRepository.reopenIfNotPending(caregiver.getId(), patient.getId(), NOW)).thenReturn(1);

        service.send(patientPrincipal, caregiver.getId());

        assertSendLimiterUsed();
        verifyNoMoreInteractions(loginAttemptService);
        assertThat(SEND_LIMIT_MESSAGE).doesNotContain("fallidos", "contraseña");
    }

    private ResponseStatusException givenLimitReached() {
        ResponseStatusException limited = new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "límite");
        doThrow(limited).when(loginAttemptService).registerRequest(any(), anyInt(), any(), any());
        return limited;
    }

    @Test
    void searchOverTheLimitPropagatesThe429AndDoesNothingElse() {
        givenInDatabase(patient);
        ResponseStatusException limited = givenLimitReached();

        assertThatThrownBy(() -> service.search(patientPrincipal, "a@x.test")).isSameAs(limited);

        // Solo la lectura del rol
        verify(userRepository).findById(patient.getId());
        verifyNoMoreInteractions(userRepository);
        verifyNoInteractions(requestRepository, linkRepository, linkService);
    }

    // Destinatario inexistente: el 429 gana al 400
    @Test
    void sendOverTheLimitPropagatesThe429BeforeLookingAtTheRecipient() {
        givenInDatabase(patient);
        ResponseStatusException limited = givenLimitReached();

        assertThatThrownBy(() -> service.send(patientPrincipal, UUID.randomUUID())).isSameAs(limited);

        verify(userRepository).findById(patient.getId());
        verifyNoMoreInteractions(userRepository);
        verifyNoInteractions(requestRepository, linkRepository, linkService);
    }

    // --- Búsqueda ---

    @Test
    void searchNormalizesTheEmailAndReturnsTheCaregiver() {
        givenInDatabase(patient);
        when(userRepository.findByEmailAndRoleAndDeletedAtIsNull("carlos@x.test", User.Role.CAREGIVER))
                .thenReturn(Optional.of(caregiver));

        List<CaregiverSearchResultDTO> result = service.search(patientPrincipal, "  Carlos@X.test ");

        assertThat(result).singleElement().satisfies(found -> {
            assertThat(found.getId()).isEqualTo(caregiver.getId());
            assertThat(found.getName()).isEqualTo("Carlos");
        });
    }

    // Inexistente, dado de baja y de otro rol son lo mismo: la consulta filtrada no devuelve nada
    @Test
    void searchWithoutAnActiveCaregiverReturnsAnEmptyList() {
        givenInDatabase(patient);
        when(userRepository.findByEmailAndRoleAndDeletedAtIsNull("otro@x.test", User.Role.CAREGIVER))
                .thenReturn(Optional.empty());

        assertThat(service.search(patientPrincipal, "otro@x.test")).isEmpty();
        verify(userRepository, never()).findByEmail(any());
    }

    // --- Envío ---

    private void givenPatientAndCaregiver() {
        givenInDatabase(patient);
        givenInDatabase(caregiver);
    }

    private void assertPendingResponse(CaregiverRequestDTO response) {
        assertThat(response.getCaregiverId()).isEqualTo(caregiver.getId());
        assertThat(response.getPatientId()).isEqualTo(patient.getId());
        assertThat(response.getStatus()).isEqualTo(CaregiverRequestStatus.PENDING);
        assertThat(response.getRequestedAt()).isEqualTo(NOW);
    }

    private void assertSendLimiterUsed() {
        verify(loginAttemptService).registerRequest("caregiver-request-user:" + patient.getId(), 5, WINDOW,
                SEND_LIMIT_MESSAGE);
    }

    @Test
    void sendSavesANewPendingRequestWhenThereIsNoRow() {
        givenPatientAndCaregiver();
        when(requestRepository.findById(pair)).thenReturn(Optional.empty());

        CaregiverRequestDTO response = service.send(patientPrincipal, caregiver.getId());

        ArgumentCaptor<CaregiverRequest> saved = ArgumentCaptor.forClass(CaregiverRequest.class);
        verify(requestRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getId()).isEqualTo(pair);
        assertThat(saved.getValue().getCaregiver()).isSameAs(caregiver);
        assertThat(saved.getValue().getPatient()).isSameAs(patient);
        assertThat(saved.getValue().getStatus()).isEqualTo(CaregiverRequestStatus.PENDING);
        assertThat(saved.getValue().getRequestedAt()).isEqualTo(NOW);
        assertThat(saved.getValue().getRespondedAt()).isNull();
        assertThat(saved.getValue().getDeletedAt()).isNull();
        assertPendingResponse(response);
    }

    // Tras REJECTED, ACCEPTED o una baja el UPDATE reabre la fila: no se lee ni se inserta
    @Test
    void sendReopensTheExistingRowWithoutReadingItAgain() {
        givenPatientAndCaregiver();
        when(requestRepository.reopenIfNotPending(caregiver.getId(), patient.getId(), NOW)).thenReturn(1);

        assertPendingResponse(service.send(patientPrincipal, caregiver.getId()));

        verify(requestRepository, never()).findById(any());
        verify(requestRepository, never()).saveAndFlush(any());
    }

    @Test
    void sendWithAnAlreadyPendingRequestIs409AndCountsAgainstTheLimit() {
        givenPatientAndCaregiver();
        when(requestRepository.findById(pair)).thenReturn(Optional.of(request(CaregiverRequestStatus.PENDING)));

        assertThatThrownBy(() -> service.send(patientPrincipal, caregiver.getId()))
                .satisfies(e -> assertError(e, HttpStatus.CONFLICT, ALREADY_PENDING));

        verify(requestRepository, never()).saveAndFlush(any());
        assertSendLimiterUsed();
    }

    @Test
    void sendWithAnActiveLinkIs409WithoutTouchingTheRequestAndCountsAgainstTheLimit() {
        givenPatientAndCaregiver();
        when(linkRepository.findById(pair)).thenReturn(Optional.of(new CaregiverLink()));

        assertThatThrownBy(() -> service.send(patientPrincipal, caregiver.getId()))
                .satisfies(e -> assertError(e, HttpStatus.CONFLICT, ALREADY_LINKED));

        verifyNoInteractions(requestRepository);
        assertSendLimiterUsed();
    }

    @Test
    void sendAfterTheLinkWasRemovedIsAllowed() {
        givenPatientAndCaregiver();
        when(linkRepository.findById(pair))
                .thenReturn(Optional.of(CaregiverLink.builder().id(pair).deletedAt(NOW).build()));
        when(requestRepository.reopenIfNotPending(caregiver.getId(), patient.getId(), NOW)).thenReturn(1);

        assertPendingResponse(service.send(patientPrincipal, caregiver.getId()));
    }

    @Test
    void sendThatLosesTheRaceOnTheDuplicateKeyIs409() {
        givenPatientAndCaregiver();
        when(requestRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicada"));

        assertThatThrownBy(() -> service.send(patientPrincipal, caregiver.getId()))
                .satisfies(e -> assertError(e, HttpStatus.CONFLICT, ALREADY_PENDING));
        assertSendLimiterUsed();
    }

    @Test
    void sendToAnInvalidRecipientIsTheSame400AndCountsAgainstTheLimit() {
        givenInDatabase(patient);
        User deleted = user(User.Role.CAREGIVER, "Baja");
        deleted.setDeletedAt(NOW);
        User doctor = user(User.Role.DOCTOR, "Diana");
        User otherPatient = user(User.Role.PATIENT, "Pedro");
        UUID unknown = UUID.randomUUID();
        givenInDatabase(deleted);
        givenInDatabase(doctor);
        givenInDatabase(otherPatient);
        when(userRepository.findById(unknown)).thenReturn(Optional.empty());
        // Inexistente, dado de baja, médico, paciente, uno mismo y sin id
        List<UUID> recipients = Arrays.asList(unknown, deleted.getId(), doctor.getId(), otherPatient.getId(),
                patient.getId(), null);

        for (UUID recipient : recipients) {
            assertThatThrownBy(() -> service.send(patientPrincipal, recipient))
                    .satisfies(e -> assertError(e, HttpStatus.BAD_REQUEST, INVALID_RECIPIENT));
        }

        verify(loginAttemptService, times(recipients.size())).registerRequest(
                "caregiver-request-user:" + patient.getId(), 5, WINDOW, SEND_LIMIT_MESSAGE);
        verifyNoInteractions(requestRepository, linkRepository);
    }

    // --- Listados ---

    @Test
    void incomingListsThePendingRequestsOfTheCaregiver() {
        givenInDatabase(caregiver);
        when(requestRepository.findPendingReceivedByCaregiver(caregiver.getId()))
                .thenReturn(List.of(request(CaregiverRequestStatus.PENDING)));

        List<IncomingCaregiverRequestDTO> result = service.incoming(caregiverPrincipal);

        assertThat(result).singleElement().satisfies(item -> {
            assertThat(item.getPatientId()).isEqualTo(patient.getId());
            assertThat(item.getPatientName()).isEqualTo("Paula");
            assertThat(item.getRequestedAt()).isEqualTo(NOW.minusDays(1));
        });
    }

    @Test
    void outgoingListsTheRequestsOfThePatientWithTheirStatus() {
        givenInDatabase(patient);
        CaregiverRequest rejected = request(CaregiverRequestStatus.REJECTED);
        rejected.setRespondedAt(NOW);
        when(requestRepository.findPendingOrRejectedSentByPatient(patient.getId())).thenReturn(List.of(rejected));

        List<OutgoingCaregiverRequestDTO> result = service.outgoing(patientPrincipal);

        assertThat(result).singleElement().satisfies(item -> {
            assertThat(item.getCaregiverId()).isEqualTo(caregiver.getId());
            assertThat(item.getCaregiverName()).isEqualTo("Carlos");
            assertThat(item.getStatus()).isEqualTo(CaregiverRequestStatus.REJECTED);
            assertThat(item.getRequestedAt()).isEqualTo(NOW.minusDays(1));
            assertThat(item.getRespondedAt()).isEqualTo(NOW);
        });
    }

    // --- Aceptar ---

    private void givenPendingRequest() {
        givenInDatabase(caregiver);
        when(requestRepository.findById(pair)).thenReturn(Optional.of(request(CaregiverRequestStatus.PENDING)));
    }

    private void assertAcceptFails(HttpStatus status, String message) {
        assertThatThrownBy(() -> service.accept(caregiverPrincipal, patient.getId()))
                .satisfies(e -> assertError(e, status, message));
        verifyNoInteractions(linkService);
    }

    @Test
    void acceptUpdatesTheRequestAndThenCreatesTheLink() {
        givenPendingRequest();
        givenInDatabase(patient);
        when(requestRepository.acceptIfPending(caregiver.getId(), patient.getId(), NOW)).thenReturn(1);
        CaregiverLink link = new CaregiverLink();
        when(linkService.createOrReactivate(caregiver, patient)).thenReturn(link);

        assertThat(service.accept(caregiverPrincipal, patient.getId())).isSameAs(link);

        InOrder order = inOrder(requestRepository, linkService);
        order.verify(requestRepository).acceptIfPending(caregiver.getId(), patient.getId(), NOW);
        order.verify(linkService).createOrReactivate(caregiver, patient);
        verifyNoInteractions(loginAttemptService);
    }

    // El paciente tampoco existe: el 404 gana al 409
    @Test
    void acceptWithoutARowIs404() {
        givenInDatabase(caregiver);
        when(requestRepository.findById(pair)).thenReturn(Optional.empty());

        assertAcceptFails(HttpStatus.NOT_FOUND, NO_PENDING);
        verify(userRepository, never()).findById(patient.getId());
    }

    @ParameterizedTest
    @EnumSource(value = CaregiverRequestStatus.class, names = {"ACCEPTED", "REJECTED"})
    void acceptOfAnAnsweredRequestIs404(CaregiverRequestStatus status) {
        givenInDatabase(caregiver);
        when(requestRepository.findById(pair)).thenReturn(Optional.of(request(status)));

        assertAcceptFails(HttpStatus.NOT_FOUND, NO_PENDING);
        verify(requestRepository, never()).acceptIfPending(any(), any(), any());
    }

    @Test
    void acceptOfACancelledRequestIs404() {
        givenInDatabase(caregiver);
        CaregiverRequest cancelled = request(CaregiverRequestStatus.PENDING);
        cancelled.setDeletedAt(NOW);
        when(requestRepository.findById(pair)).thenReturn(Optional.of(cancelled));

        assertAcceptFails(HttpStatus.NOT_FOUND, NO_PENDING);
        verify(requestRepository, never()).acceptIfPending(any(), any(), any());
    }

    @Test
    void acceptWithAnUnavailablePatientIs409AndChangesNothing() {
        givenPendingRequest();
        User deleted = User.builder().id(patient.getId()).role(User.Role.PATIENT).deletedAt(NOW).build();
        User promoted = User.builder().id(patient.getId()).role(User.Role.DOCTOR).build();

        for (Optional<User> current : List.of(Optional.<User>empty(), Optional.of(deleted), Optional.of(promoted))) {
            when(userRepository.findById(patient.getId())).thenReturn(current);
            assertAcceptFails(HttpStatus.CONFLICT, PATIENT_UNAVAILABLE);
        }
        verify(requestRepository, never()).acceptIfPending(any(), any(), any());
    }

    @Test
    void acceptThatUpdatesNoRowIs404AndCreatesNoLink() {
        givenPendingRequest();
        givenInDatabase(patient);
        when(requestRepository.acceptIfPending(caregiver.getId(), patient.getId(), NOW)).thenReturn(0);

        assertAcceptFails(HttpStatus.NOT_FOUND, NO_PENDING);
    }

    @Test
    void acceptRunsInATransaction() throws NoSuchMethodException {
        assertThat(CaregiverRequestService.class
                .getMethod("accept", AuthenticatedUser.class, UUID.class)
                .isAnnotationPresent(Transactional.class)).isTrue();
    }

    // --- Rechazar y cancelar ---

    @Test
    void rejectUpdatesThePendingRequestWithoutCreatingALink() {
        givenInDatabase(caregiver);
        when(requestRepository.rejectIfPending(caregiver.getId(), patient.getId(), NOW)).thenReturn(1);

        service.reject(caregiverPrincipal, patient.getId());

        verify(requestRepository).rejectIfPending(caregiver.getId(), patient.getId(), NOW);
        verifyNoInteractions(linkService, loginAttemptService);
    }

    @Test
    void rejectWithoutAPendingRequestIs404() {
        givenInDatabase(caregiver);

        assertThatThrownBy(() -> service.reject(caregiverPrincipal, patient.getId()))
                .satisfies(e -> assertError(e, HttpStatus.NOT_FOUND, NO_PENDING));
    }

    @Test
    void cancelRemovesThePendingRequestOfThePatient() {
        givenInDatabase(patient);
        when(requestRepository.cancelIfPending(caregiver.getId(), patient.getId(), NOW)).thenReturn(1);

        service.cancel(patientPrincipal, caregiver.getId());

        verify(requestRepository).cancelIfPending(caregiver.getId(), patient.getId(), NOW);
        verifyNoInteractions(linkService, loginAttemptService);
    }

    @Test
    void cancelWithoutAPendingRequestIs404() {
        givenInDatabase(patient);

        assertThatThrownBy(() -> service.cancel(patientPrincipal, caregiver.getId()))
                .satisfies(e -> assertError(e, HttpStatus.NOT_FOUND, NO_PENDING));
    }
}
