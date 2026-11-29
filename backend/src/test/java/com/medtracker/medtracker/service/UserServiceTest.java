package com.medtracker.medtracker.service;

import com.medtracker.medtracker.dto.DoctorApplicationRequestDTO;
import com.medtracker.medtracker.model.User;
import com.medtracker.medtracker.repository.UserRepository;
import com.medtracker.medtracker.security.AuthenticatedUser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private LoginAttemptService loginAttemptService;
    @Mock
    private AccessPolicy accessPolicy;
    // Reloj real y fijo: Mockito lo inyecta en UserService como los mocks
    @Spy
    private Clock clock = Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
    @InjectMocks
    private UserService userService;

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 13, 12, 0);

    private User user() {
        return User.builder().name("Ana").email("ana@mail.com").passwordHash("hash").role(User.Role.PATIENT).build();
    }

    private void assertStatus(Throwable e, HttpStatus status) {
        assertThat(e).isInstanceOfSatisfying(ResponseStatusException.class,
                ex -> assertThat(ex.getStatusCode()).isEqualTo(status));
    }

    @Test
    void getWithRoleReturnsAnActiveUserWithTheExpectedRole() {
        User doctor = User.builder().id(UUID.randomUUID()).role(User.Role.DOCTOR).build();
        when(userRepository.findById(doctor.getId())).thenReturn(Optional.of(doctor));

        assertThat(userService.getWithRole(User.builder().id(doctor.getId()).build(), User.Role.DOCTOR))
                .isSameAs(doctor);
    }

    @Test
    void getWithRoleAnswersTheSameForUnknownDeletedAndWrongRoleUsers() {
        User patient = User.builder().id(UUID.randomUUID()).role(User.Role.PATIENT).build();
        User deleted = User.builder().id(UUID.randomUUID()).role(User.Role.DOCTOR)
                .deletedAt(LocalDateTime.of(2026, 1, 1, 0, 0)).build();
        UUID unknown = UUID.randomUUID();
        when(userRepository.findById(patient.getId())).thenReturn(Optional.of(patient));
        when(userRepository.findById(deleted.getId())).thenReturn(Optional.of(deleted));
        when(userRepository.findById(unknown)).thenReturn(Optional.empty());

        for (UUID id : List.of(patient.getId(), deleted.getId(), unknown)) {
            assertThatThrownBy(() -> userService.getWithRole(User.builder().id(id).build(), User.Role.DOCTOR))
                    .satisfies(e -> assertStatus(e, HttpStatus.BAD_REQUEST))
                    .hasMessageContaining("El usuario indicado no existe o no tiene el rol requerido (DOCTOR)")
                    .hasMessageNotContaining(id.toString());
        }
    }

    @Test
    void getWithRoleWithoutAReferenceIs400() {
        assertThatThrownBy(() -> userService.getWithRole(null, User.Role.PATIENT))
                .satisfies(e -> assertStatus(e, HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> userService.getWithRole(new User(), User.Role.PATIENT))
                .satisfies(e -> assertStatus(e, HttpStatus.BAD_REQUEST));
    }

    @Test
    void updateFcmTokenReplacesThePreviousTokenTrimmedAndTouchesNothingElse() {
        User current = User.builder().id(UUID.randomUUID()).name("Ana").email("ana@mail.com")
                .passwordHash("hash").role(User.Role.PATIENT).fcmToken("token-viejo").build();
        when(userRepository.findById(current.getId())).thenReturn(Optional.of(current));
        when(userRepository.updateFcmTokenIfActive(current.getId(), "token-nuevo", NOW)).thenReturn(1);

        userService.updateFcmToken(new AuthenticatedUser(current.getId(), User.Role.PATIENT), "  token-nuevo  ");

        // El valor se guarda con el UPDATE condicional; la entidad leída no se modifica ni se guarda
        verify(userRepository).updateFcmTokenIfActive(current.getId(), "token-nuevo", NOW);
        assertThat(current.getName()).isEqualTo("Ana");
        assertThat(current.getEmail()).isEqualTo("ana@mail.com");
        assertThat(current.getPasswordHash()).isEqualTo("hash");
        assertThat(current.getRole()).isEqualTo(User.Role.PATIENT);
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void updateFcmTokenWithTheSameTokenDoesNotSave() {
        User current = User.builder().id(UUID.randomUUID()).role(User.Role.PATIENT).fcmToken("token-1").build();
        when(userRepository.findById(current.getId())).thenReturn(Optional.of(current));

        // Igual al guardado una vez normalizado: no se guarda y updated_at no se toca
        userService.updateFcmToken(new AuthenticatedUser(current.getId(), User.Role.PATIENT), "  token-1 ");

        assertThat(current.getFcmToken()).isEqualTo("token-1");
        verify(userRepository, never()).save(any(User.class));
        verify(userRepository, never()).updateFcmTokenIfActive(any(), any(), any());
    }

    @Test
    void updateFcmTokenWithADifferentTokenSavesTheNormalizedValue() {
        User current = User.builder().id(UUID.randomUUID()).role(User.Role.PATIENT).fcmToken("token-1").build();
        when(userRepository.findById(current.getId())).thenReturn(Optional.of(current));
        when(userRepository.updateFcmTokenIfActive(current.getId(), "token-2", NOW)).thenReturn(1);

        userService.updateFcmToken(new AuthenticatedUser(current.getId(), User.Role.PATIENT), "  token-2 ");

        verify(userRepository).updateFcmTokenIfActive(current.getId(), "token-2", NOW);
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void updateFcmTokenWithADifferentTokenSavesFirstAndThenClearsItFromOtherUsers() {
        User current = User.builder().id(UUID.randomUUID()).role(User.Role.PATIENT).fcmToken("token-1").build();
        when(userRepository.findById(current.getId())).thenReturn(Optional.of(current));
        when(userRepository.updateFcmTokenIfActive(current.getId(), "token-2", NOW)).thenReturn(1);

        userService.updateFcmToken(new AuthenticatedUser(current.getId(), User.Role.PATIENT), "  token-2 ");

        // Primero se guarda el propio y después se le quita a los demás
        InOrder order = inOrder(userRepository);
        order.verify(userRepository).updateFcmTokenIfActive(current.getId(), "token-2", NOW);
        order.verify(userRepository).clearFcmTokenFromOthers(current.getId(), "token-2", NOW);
    }

    // Una baja concurrente entre la lectura y el UPDATE: 404 y a nadie más se le quita el token
    @Test
    void updateFcmTokenWhenTheConditionalUpdateAffectsNothingIs404AndClearsNothing() {
        User current = User.builder().id(UUID.randomUUID()).role(User.Role.PATIENT).fcmToken("token-1").build();
        when(userRepository.findById(current.getId())).thenReturn(Optional.of(current));
        when(userRepository.updateFcmTokenIfActive(current.getId(), "token-secreto", NOW)).thenReturn(0);

        assertThatThrownBy(() -> userService.updateFcmToken(
                new AuthenticatedUser(current.getId(), User.Role.PATIENT), "token-secreto"))
                .satisfies(e -> assertStatus(e, HttpStatus.NOT_FOUND))
                .hasMessageContaining("Usuario no encontrado: " + current.getId())
                .hasMessageNotContaining("token-secreto");

        verify(userRepository, never()).clearFcmTokenFromOthers(any(), any(), any());
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void updateFcmTokenWithTheSameTokenDoesNotSaveButStillClearsItFromOtherUsers() {
        User current = User.builder().id(UUID.randomUUID()).role(User.Role.PATIENT).fcmToken("token-1").build();
        when(userRepository.findById(current.getId())).thenReturn(Optional.of(current));

        userService.updateFcmToken(new AuthenticatedUser(current.getId(), User.Role.PATIENT), "  token-1 ");

        verify(userRepository, never()).save(any(User.class));
        verify(userRepository, never()).updateFcmTokenIfActive(any(), any(), any());
        verify(userRepository).clearFcmTokenFromOthers(current.getId(), "token-1", NOW);
    }

    @Test
    void updateFcmTokenThatFailsValidationOrFindsNoUserDoesNotClearOtherUsers() {
        UUID unknown = UUID.randomUUID();
        when(userRepository.findById(unknown)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.updateFcmToken(
                new AuthenticatedUser(UUID.randomUUID(), User.Role.PATIENT), "\u0001"))
                .satisfies(e -> assertStatus(e, HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> userService.updateFcmToken(
                new AuthenticatedUser(unknown, User.Role.PATIENT), "token-x"))
                .satisfies(e -> assertStatus(e, HttpStatus.NOT_FOUND));

        verify(userRepository, never()).clearFcmTokenFromOthers(any(), any(), any());
    }

    @Test
    void registerTrimsTheFcmTokenAndClearsItFromOtherUsers() {
        UUID newId = UUID.randomUUID();
        User incoming = user();
        incoming.setFcmToken("  abc ");
        when(userRepository.existsByEmail("ana@mail.com")).thenReturn(false);
        when(passwordEncoder.encode("hash")).thenReturn("encoded");
        when(userRepository.save(incoming)).thenAnswer(inv -> {
            User saved = inv.getArgument(0);
            saved.setId(newId);
            return saved;
        });

        User saved = userService.register(incoming);

        assertThat(saved.getFcmToken()).isEqualTo("abc");
        InOrder order = inOrder(userRepository);
        order.verify(userRepository).save(incoming);
        order.verify(userRepository).clearFcmTokenFromOthers(newId, "abc", NOW);
    }

    @Test
    void registerStillReturnsTheSavedUserWhenClearingTheTokenFromOthersFails() {
        User incoming = user();
        incoming.setFcmToken("  abc ");
        when(userRepository.existsByEmail("ana@mail.com")).thenReturn(false);
        when(passwordEncoder.encode("hash")).thenReturn("encoded");
        when(userRepository.save(incoming)).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.clearFcmTokenFromOthers(any(), any(), any()))
                .thenThrow(new IllegalStateException("detalle que no debe loguearse"));

        User[] saved = new User[1];
        assertThatCode(() -> saved[0] = userService.register(incoming)).doesNotThrowAnyException();

        assertThat(saved[0]).isSameAs(incoming);
        assertThat(saved[0].getFcmToken()).isEqualTo("abc");
    }

    @Test
    void registerWithAnEmptyOrBlankFcmTokenSavesNullAndClearsNothing() {
        givenRegistrationIsPossible();

        for (String blank : new String[] {"", "   "}) {
            User incoming = user();
            incoming.setFcmToken(blank);

            assertThat(userService.register(incoming).getFcmToken()).isNull();
        }
        verify(userRepository, never()).clearFcmTokenFromOthers(any(), any(), any());
    }

    @Test
    void registerWithoutFcmTokenClearsNothing() {
        givenRegistrationIsPossible();

        assertThat(userService.register(user()).getFcmToken()).isNull();
        verify(userRepository, never()).clearFcmTokenFromOthers(any(), any(), any());
    }

    @Test
    void updateFcmTokenThatIsEmptyAfterTrimmingIs400AndSavesNothing() {
        User current = User.builder().id(UUID.randomUUID()).role(User.Role.PATIENT).fcmToken("token-viejo").build();
        AuthenticatedUser principal = new AuthenticatedUser(current.getId(), User.Role.PATIENT);

        // \u0001 pasa @NotBlank (no es espacio) pero trim() lo recorta
        for (String empty : new String[] {"\u0001", " \u0001\u0002 ", "\u0000"}) {
            assertThatThrownBy(() -> userService.updateFcmToken(principal, empty))
                    .satisfies(e -> assertStatus(e, HttpStatus.BAD_REQUEST))
                    .hasMessageContaining("Campos inválidos: fcmToken")
                    .hasMessageNotContaining(empty);
        }
        assertThat(current.getFcmToken()).isEqualTo("token-viejo");
        verify(userRepository, never()).save(any(User.class));
        verify(userRepository, never()).updateFcmTokenIfActive(any(), any(), any());
    }

    @Test
    void updateFcmTokenOfAnUnknownOrDeletedUserIs404WithoutEchoingTheToken() {
        User deleted = User.builder().id(UUID.randomUUID()).role(User.Role.PATIENT).fcmToken("token-viejo")
                .deletedAt(LocalDateTime.of(2026, 1, 1, 0, 0)).build();
        UUID unknown = UUID.randomUUID();
        when(userRepository.findById(deleted.getId())).thenReturn(Optional.of(deleted));
        when(userRepository.findById(unknown)).thenReturn(Optional.empty());

        for (UUID id : List.of(deleted.getId(), unknown)) {
            assertThatThrownBy(() -> userService.updateFcmToken(
                    new AuthenticatedUser(id, User.Role.PATIENT), "token-secreto"))
                    .satisfies(e -> assertStatus(e, HttpStatus.NOT_FOUND))
                    .hasMessageNotContaining("token-secreto");
        }
        assertThat(deleted.getFcmToken()).isEqualTo("token-viejo");
        verify(userRepository, never()).save(any(User.class));
        verify(userRepository, never()).updateFcmTokenIfActive(any(), any(), any());
        verify(userRepository, never()).clearFcmTokenFromOthers(any(), any(), any());
    }

    @Test
    void loginReturnsUserWhenCredentialsMatch() {
        User user = user();
        when(userRepository.findByEmail("ana@mail.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("secreto", "hash")).thenReturn(true);

        assertThat(userService.login("ana@mail.com", "secreto", "1.1.1.1")).isSameAs(user);
        verify(loginAttemptService).recordSuccess("email:ana@mail.com");
        verify(loginAttemptService, never()).recordSuccess("ip:1.1.1.1");
    }

    @Test
    void loginFailsWith401OnWrongPassword() {
        when(userRepository.findByEmail("ana@mail.com")).thenReturn(Optional.of(user()));
        when(passwordEncoder.matches("mal", "hash")).thenReturn(false);

        assertThatThrownBy(() -> userService.login("ana@mail.com", "mal", "1.1.1.1"))
                .satisfies(e -> assertStatus(e, HttpStatus.UNAUTHORIZED));
        verify(loginAttemptService).recordFailure("email:ana@mail.com");
        verify(loginAttemptService).recordFailure("ip:1.1.1.1");
    }

    @Test
    void loginFailsWith401OnUnknownEmailAndStillComparesAgainstDummyHash() {
        when(userRepository.findByEmail("nadie@mail.com")).thenReturn(Optional.empty());
        when(passwordEncoder.encode(anyString())).thenReturn("dummy");
        when(passwordEncoder.matches("x", "dummy")).thenReturn(false);

        assertThatThrownBy(() -> userService.login("nadie@mail.com", "x", "1.1.1.1"))
                .satisfies(e -> assertStatus(e, HttpStatus.UNAUTHORIZED));
        verify(passwordEncoder).matches("x", "dummy");
    }

    @Test
    void loginTreatsDeletedUserAsUnknown() {
        User deleted = user();
        deleted.setDeletedAt(LocalDateTime.now());
        when(userRepository.findByEmail("ana@mail.com")).thenReturn(Optional.of(deleted));
        when(passwordEncoder.encode(anyString())).thenReturn("dummy");
        when(passwordEncoder.matches("secreto", "dummy")).thenReturn(false);

        assertThatThrownBy(() -> userService.login("ana@mail.com", "secreto", "1.1.1.1"))
                .satisfies(e -> assertStatus(e, HttpStatus.UNAUTHORIZED));
    }

    @Test
    void loginRejectsLockedKeyBeforeTouchingTheDatabase() {
        org.mockito.Mockito.doThrow(new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS))
                .when(loginAttemptService).ensureNotLocked("email:ana@mail.com");

        assertThatThrownBy(() -> userService.login("ana@mail.com", "secreto", "1.1.1.1"))
                .satisfies(e -> assertStatus(e, HttpStatus.TOO_MANY_REQUESTS));
        verify(userRepository, never()).findByEmail(anyString());
    }

    @Test
    void registerIgnoresClientSuppliedIdSoItCannotOverwriteAnotherAccount() {
        User incoming = user();
        incoming.setId(java.util.UUID.randomUUID());
        when(userRepository.existsByEmail("ana@mail.com")).thenReturn(false);
        when(passwordEncoder.encode("hash")).thenReturn("encoded");
        when(userRepository.save(incoming)).thenAnswer(inv -> inv.getArgument(0));

        User saved = userService.register(incoming);

        assertThat(saved.getId()).isNull();
        assertThat(saved.getPasswordHash()).isEqualTo("encoded");
    }

    @Test
    void registerNormalizesEmailBeforeCheckingAndSaving() {
        User incoming = user();
        incoming.setEmail("  Ana@Mail.COM ");
        when(userRepository.existsByEmail("ana@mail.com")).thenReturn(false);
        when(passwordEncoder.encode("hash")).thenReturn("encoded");
        when(userRepository.save(incoming)).thenAnswer(inv -> inv.getArgument(0));

        assertThat(userService.register(incoming).getEmail()).isEqualTo("ana@mail.com");
    }

    @Test
    void registerRejectsEmailThatDiffersOnlyInCase() {
        User incoming = user();
        incoming.setEmail("ANA@mail.com");
        when(userRepository.existsByEmail("ana@mail.com")).thenReturn(true);

        assertThatThrownBy(() -> userService.register(incoming))
                .satisfies(e -> assertStatus(e, HttpStatus.CONFLICT));
        verify(userRepository, never()).save(incoming);
    }

    @Test
    void registerForcesDeletedAtToNullSoItCannotBeBornSoftDeleted() {
        User incoming = user();
        incoming.setDeletedAt(LocalDateTime.now());
        when(userRepository.existsByEmail("ana@mail.com")).thenReturn(false);
        when(passwordEncoder.encode("hash")).thenReturn("encoded");
        when(userRepository.save(incoming)).thenAnswer(inv -> inv.getArgument(0));

        assertThat(userService.register(incoming).getDeletedAt()).isNull();
    }

    @Test
    void loginMatchesEmailRegardlessOfCaseAndSpaces() {
        User user = user();
        when(userRepository.findByEmail("ana@mail.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("secreto", "hash")).thenReturn(true);

        assertThat(userService.login(" Ana@MAIL.com ", "secreto", "1.1.1.1")).isSameAs(user);
        verify(loginAttemptService).recordSuccess("email:ana@mail.com");
    }

    @Test
    void findByEmailNormalizesBeforeSearching() {
        when(userRepository.findByEmail("ana@mail.com")).thenReturn(Optional.of(user()));

        assertThat(userService.findByEmail("Ana@Mail.com")).isPresent();
    }

    private User registering(User.Role role) {
        User incoming = user();
        incoming.setRole(role);
        return incoming;
    }

    private void givenRegistrationIsPossible() {
        when(userRepository.existsByEmail("ana@mail.com")).thenReturn(false);
        when(passwordEncoder.encode("hash")).thenReturn("encoded");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void registerAcceptsPatientAndCaregiver() {
        givenRegistrationIsPossible();

        assertThat(userService.register(registering(User.Role.PATIENT)).getRole()).isEqualTo(User.Role.PATIENT);
        assertThat(userService.register(registering(User.Role.CAREGIVER)).getRole()).isEqualTo(User.Role.CAREGIVER);
    }

    @Test
    void registerWithoutRoleDefaultsToPatient() {
        givenRegistrationIsPossible();

        assertThat(userService.register(registering(null)).getRole()).isEqualTo(User.Role.PATIENT);
    }

    @Test
    void registerCannotSelfAssignDoctorAndNothingIsSaved() {
        assertThatThrownBy(() -> userService.register(registering(User.Role.DOCTOR)))
                .satisfies(e -> assertStatus(e, HttpStatus.BAD_REQUEST))
                .hasMessageContaining("DOCTOR")
                .hasMessageContaining("auto-registro");
        verify(userRepository, never()).save(any());
    }

    private final AuthenticatedUser principal = new AuthenticatedUser(UUID.randomUUID(), User.Role.PATIENT);

    @Test
    void findVisibleReturnsTheOwnProfileWithoutAnyLinkCheck() {
        User me = user();
        me.setId(principal.id());
        when(userRepository.findById(principal.id())).thenReturn(Optional.of(me));

        assertThat(userService.findVisible(principal, principal.id())).isSameAs(me);
    }

    @Test
    void findVisibleOfAnUnrelatedUserIs404AndDoesNotEvenLoadIt() {
        UUID other = UUID.randomUUID();

        assertThatThrownBy(() -> userService.findVisible(principal, other))
                .satisfies(e -> assertStatus(e, HttpStatus.NOT_FOUND));
        verify(userRepository, never()).findById(other);
    }

    @Test
    void findVisibleAllowsLinkedUsersAndAppointmentCounterparts() {
        User linked = user();
        UUID linkedId = UUID.randomUUID();
        UUID counterpartId = UUID.randomUUID();
        when(accessPolicy.areLinked(principal.id(), linkedId)).thenReturn(true);
        when(accessPolicy.shareAppointment(principal.id(), counterpartId)).thenReturn(true);
        when(userRepository.findById(linkedId)).thenReturn(Optional.of(linked));
        when(userRepository.findById(counterpartId)).thenReturn(Optional.of(user()));

        assertThat(userService.findVisible(principal, linkedId)).isSameAs(linked);
        assertThat(userService.findVisible(principal, counterpartId)).isNotNull();
    }

    // shareAppointment es asimétrica: findVisible debe pasar (solicitante, objetivo) en ese
    // orden. Con solo el orden inverso stubeado (objetivo, solicitante) no concede.
    @Test
    void findVisibleAsksShareAppointmentWithRequesterFirstAndTargetSecond() {
        UUID targetId = UUID.randomUUID();
        // El stub del orden inverso es lenient a propósito: no debe usarse, y con stubs
        // estrictos el test fallaría por un stub sin usar.
        lenient().when(accessPolicy.shareAppointment(targetId, principal.id())).thenReturn(true);

        assertThatThrownBy(() -> userService.findVisible(principal, targetId))
                .satisfies(e -> assertStatus(e, HttpStatus.NOT_FOUND));
        verify(accessPolicy).shareAppointment(principal.id(), targetId);
        verify(userRepository, never()).findById(targetId);
    }

    @Test
    void findVisibleOfASoftDeletedUserIs404() {
        User deleted = user();
        deleted.setDeletedAt(LocalDateTime.now());
        UUID id = UUID.randomUUID();
        when(accessPolicy.areLinked(principal.id(), id)).thenReturn(true);
        when(userRepository.findById(id)).thenReturn(Optional.of(deleted));

        assertThatThrownBy(() -> userService.findVisible(principal, id))
                .satisfies(e -> assertStatus(e, HttpStatus.NOT_FOUND));
    }

    @Test
    void findDoctorsListsActiveDoctors() {
        when(userRepository.findByRoleAndDeletedAtIsNull(User.Role.DOCTOR)).thenReturn(List.of(user()));

        assertThat(userService.findDoctors()).hasSize(1);
    }

    @Test
    void findRelatedOnlyLoadsTheUserAndTheirLinkedUsersAndFiltersByRole() {
        User patient = user();
        User caregiver = user();
        caregiver.setRole(User.Role.CAREGIVER);
        Set<UUID> ids = Set.of(principal.id(), UUID.randomUUID());
        when(accessPolicy.relatedUserIds(principal)).thenReturn(ids);
        when(userRepository.findByIdInAndDeletedAtIsNull(ids)).thenReturn(List.of(patient, caregiver));

        assertThat(userService.findRelated(principal, null)).hasSize(2);
        assertThat(userService.findRelated(principal, User.Role.CAREGIVER)).containsExactly(caregiver);
        verify(userRepository, never()).findByDeletedAtIsNull();
    }

    // ---------------------------------------------------------------- pedido de médico

    private static final String NOT_A_PATIENT = "Solo un paciente puede pedir ser médico";

    private String limiterKey() {
        return "doctor-request-user:" + principal.id();
    }

    private User stored(User.Role role) {
        return User.builder().id(principal.id()).role(role).build();
    }

    private User deletedPatient() {
        User user = stored(User.Role.PATIENT);
        user.setDeletedAt(LocalDateTime.of(2026, 1, 1, 0, 0));
        return user;
    }

    private void givenAnActivePatient() {
        when(userRepository.findById(principal.id())).thenReturn(Optional.of(stored(User.Role.PATIENT)));
    }

    private void givenTheUpdateAffects(int rows) {
        when(userRepository.updateDoctorRequestIfPatient(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(rows);
    }

    private static DoctorApplicationRequestDTO national(String specialty, String number) {
        return new DoctorApplicationRequestDTO(specialty, User.LicenseType.NATIONAL, number, null);
    }

    private static DoctorApplicationRequestDTO provincial(String province) {
        return new DoctorApplicationRequestDTO("Cardiología", User.LicenseType.PROVINCIAL, "MP-1234", province);
    }

    private void verifyUpdate(String specialty, User.LicenseType type, String number, String province) {
        verify(userRepository).updateDoctorRequestIfPatient(principal.id(), specialty, type, number, province,
                User.DoctorRequestStatus.PENDING, NOW, User.Role.PATIENT);
    }

    private void verifyNoUpdate() {
        verify(userRepository, never())
                .updateDoctorRequestIfPatient(any(), any(), any(), any(), any(), any(), any(), any());
    }

    private void assertError(Throwable e, HttpStatus status, String reason) {
        assertThat(e).isInstanceOfSatisfying(ResponseStatusException.class, ex -> {
            assertThat(ex.getStatusCode()).isEqualTo(status);
            assertThat(ex.getReason()).isEqualTo(reason);
        });
    }

    private void assertInvalidField(DoctorApplicationRequestDTO request, String field) {
        assertThatThrownBy(() -> userService.requestDoctor(principal, request))
                .satisfies(e -> assertError(e, HttpStatus.BAD_REQUEST, "Campos inválidos: " + field));
    }

    private void assertNothingSavedNorCounted() {
        verifyNoUpdate();
        verify(loginAttemptService, never()).recordFailure(anyString());
    }

    @Test
    void requestDoctorNormalizesANationalLicenseSavesItAsPendingAndThenCountsTheSubmission() {
        givenAnActivePatient();
        givenTheUpdateAffects(1);

        assertThatCode(() -> userService.requestDoctor(principal, national("  Cardiología  ", "  mn-12ab  ")))
                .doesNotThrowAnyException();

        InOrder order = inOrder(loginAttemptService, userRepository);
        order.verify(loginAttemptService).ensureNotLocked(limiterKey());
        order.verify(userRepository).updateDoctorRequestIfPatient(principal.id(), "Cardiología",
                User.LicenseType.NATIONAL, "MN-12AB", null, User.DoctorRequestStatus.PENDING, NOW,
                User.Role.PATIENT);
        order.verify(loginAttemptService).recordFailure(limiterKey());
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void requestDoctorSavesTheCanonicalNameOfTheProvince() {
        givenAnActivePatient();
        givenTheUpdateAffects(1);

        userService.requestDoctor(principal, provincial("cordoba"));
        userService.requestDoctor(principal, provincial(" CÓRDOBA "));

        verify(userRepository, times(2)).updateDoctorRequestIfPatient(principal.id(), "Cardiología",
                User.LicenseType.PROVINCIAL, "MP-1234", "Córdoba", User.DoctorRequestStatus.PENDING, NOW,
                User.Role.PATIENT);
    }

    @Test
    void requestDoctorRejectsAnUnknownEmptyOrMissingProvinceForAProvincialLicense() {
        givenAnActivePatient();

        for (String province : new String[] {"Montevideo", "", "   ", null}) {
            assertInvalidField(provincial(province), "licenseProvince");
        }
        assertNothingSavedNorCounted();
    }

    @Test
    void requestDoctorRejectsAProvinceOnANationalLicense() {
        givenAnActivePatient();

        assertInvalidField(new DoctorApplicationRequestDTO("Cardiología", User.LicenseType.NATIONAL, "MN-1",
                "Córdoba"), "licenseProvince");
        assertNothingSavedNorCounted();
    }

    @Test
    void requestDoctorTreatsABlankProvinceOnANationalLicenseAsNone() {
        givenAnActivePatient();
        givenTheUpdateAffects(1);

        userService.requestDoctor(principal,
                new DoctorApplicationRequestDTO("Cardiología", User.LicenseType.NATIONAL, "MN-1", "   "));

        verifyUpdate("Cardiología", User.LicenseType.NATIONAL, "MN-1", null);
    }

    @Test
    void requestDoctorRejectsAnInvalidLicenseNumber() {
        givenAnActivePatient();

        for (String number : new String[] {"12 34", "AB/1", "", "   ", "  " + "A".repeat(21) + "  ", null}) {
            assertInvalidField(national("Cardiología", number), "licenseNumber");
        }
        assertNothingSavedNorCounted();
    }

    @Test
    void requestDoctorRejectsAnInvalidSpecialty() {
        givenAnActivePatient();

        for (String specialty : new String[] {"", "   ", "Cardio\u0007logía", "Cardio\nlogía", "e".repeat(101), null}) {
            assertInvalidField(national(specialty, "MN-1"), "specialty");
        }
        assertNothingSavedNorCounted();
    }

    @Test
    void requestDoctorRejectsALicenseNumberWithBadHyphensNonAsciiLettersOrNoSignificantDigit() {
        givenAnActivePatient();

        for (String number : new String[] {"mnß1", "mnı1", "12--3", "-12", "12-", "ABC", "000", "0-0"}) {
            assertInvalidField(national("Cardiología", number), "licenseNumber");
        }
        assertNothingSavedNorCounted();
    }

    @Test
    void requestDoctorSavesAHyphenatedLicenseNumberInUpperCaseKeepingZerosAndHyphens() {
        givenAnActivePatient();
        givenTheUpdateAffects(1);

        userService.requestDoctor(principal, national("Cardiología", "012-345"));
        userService.requestDoctor(principal, national("Cardiología", " mn-012-345 "));

        verifyUpdate("Cardiología", User.LicenseType.NATIONAL, "012-345", null);
        verifyUpdate("Cardiología", User.LicenseType.NATIONAL, "MN-012-345", null);
    }

    // Ancho cero, bidi, espacio duro, espacio ancho, separadores de línea y de párrafo, y sin letras
    @Test
    void requestDoctorRejectsASpecialtyWithHiddenCharactersOddSpacesOrNoLetters() {
        givenAnActivePatient();

        for (String specialty : new String[] {"​", "Cardio‮logía", "Cardio logía",
                "Cardio logía", "Cardio" + (char) 0x2028 + "logía", "Cardio" + (char) 0x2029 + "logía",
                "123 - 456"}) {
            assertInvalidField(national(specialty, "MN-1"), "specialty");
        }
        assertNothingSavedNorCounted();
    }

    // Con el limitador real: los envíos inválidos no cuentan y el sexto válido no se guarda
    @Test
    void requestDoctorWithTheRealLimiterBlocksTheSixthAcceptedSubmissionAndIgnoresInvalidOnes() {
        UserService limited = new UserService(userRepository, passwordEncoder, new LoginAttemptService(clock),
                accessPolicy, clock);
        givenAnActivePatient();
        givenTheUpdateAffects(1);

        for (int i = 0; i < 6; i++) {
            assertThatThrownBy(() -> limited.requestDoctor(principal, national("Cardiología", "ABC")))
                    .satisfies(e -> assertError(e, HttpStatus.BAD_REQUEST, "Campos inválidos: licenseNumber"));
        }
        for (int i = 0; i < 5; i++) {
            assertThatCode(() -> limited.requestDoctor(principal, national("Cardiología", "MN-1")))
                    .doesNotThrowAnyException();
        }

        assertThatThrownBy(() -> limited.requestDoctor(principal, national("Cardiología", "MN-1")))
                .satisfies(e -> assertError(e, HttpStatus.TOO_MANY_REQUESTS,
                        "Demasiados intentos fallidos. Probá de nuevo más tarde"));
        verify(userRepository, times(5)).updateDoctorRequestIfPatient(principal.id(), "Cardiología",
                User.LicenseType.NATIONAL, "MN-1", null, User.DoctorRequestStatus.PENDING, NOW,
                User.Role.PATIENT);
    }

    // Por el service sí; por HTTP el DTO mide antes de recortar y rechaza estos valores
    @Test
    void requestDoctorCalledDirectlyMeasuresTheLimitsAfterTrimmingUnlikeTheHttpDto() {
        givenAnActivePatient();
        givenTheUpdateAffects(1);

        userService.requestDoctor(principal,
                national("  " + "e".repeat(100) + "  ", "  " + "1".repeat(20) + "  "));

        verifyUpdate("e".repeat(100), User.LicenseType.NATIONAL, "1".repeat(20), null);
    }

    @Test
    void requestDoctorRejectsAMissingLicenseType() {
        givenAnActivePatient();

        assertInvalidField(new DoctorApplicationRequestDTO("Cardiología", null, "MN-1", null), "licenseType");
        assertNothingSavedNorCounted();
    }

    @Test
    void requestDoctorReportsOnlyTheFirstInvalidField() {
        givenAnActivePatient();

        assertInvalidField(new DoctorApplicationRequestDTO(" ", null, "1 2", "Montevideo"), "specialty");
        assertInvalidField(new DoctorApplicationRequestDTO("Cardiología", null, "1 2", "Montevideo"),
                "licenseType");
        assertInvalidField(new DoctorApplicationRequestDTO("Cardiología", User.LicenseType.PROVINCIAL, "1 2",
                "Montevideo"), "licenseNumber");
        assertInvalidField(new DoctorApplicationRequestDTO("Cardiología", User.LicenseType.PROVINCIAL, "MP-1",
                "Montevideo"), "licenseProvince");
        assertNothingSavedNorCounted();
    }

    @Test
    void requestDoctorOfAnUnknownOrDeletedUserIs401BeforeTheLimiter() {
        when(userRepository.findById(principal.id()))
                .thenReturn(Optional.empty(), Optional.of(deletedPatient()));

        for (int i = 0; i < 2; i++) {
            assertThatThrownBy(() -> userService.requestDoctor(principal, national("Cardiología", "MN-1")))
                    .satisfies(e -> assertError(e, HttpStatus.UNAUTHORIZED, RefreshTokenService.INVALID_SESSION));
        }
        verifyNoInteractions(loginAttemptService);
        verifyNoUpdate();
    }

    // El token dice PATIENT, pero manda el rol de la base
    @Test
    void requestDoctorOfACaregiverOrADoctorIs403BeforeTheLimiter() {
        when(userRepository.findById(principal.id())).thenReturn(Optional.of(stored(User.Role.CAREGIVER)),
                Optional.of(stored(User.Role.DOCTOR)));

        for (int i = 0; i < 2; i++) {
            assertThatThrownBy(() -> userService.requestDoctor(principal, national("Cardiología", "MN-1")))
                    .satisfies(e -> assertError(e, HttpStatus.FORBIDDEN, NOT_A_PATIENT));
        }
        verifyNoInteractions(loginAttemptService);
        verifyNoUpdate();
    }

    @Test
    void requestDoctorPropagatesTheLockoutWithoutSavingOrCounting() {
        givenAnActivePatient();
        doThrow(new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS))
                .when(loginAttemptService).ensureNotLocked(limiterKey());

        assertThatThrownBy(() -> userService.requestDoctor(principal, national("Cardiología", "MN-1")))
                .satisfies(e -> assertStatus(e, HttpStatus.TOO_MANY_REQUESTS));
        assertNothingSavedNorCounted();
    }

    // Con 0 filas se relee el usuario: lo que haya cambiado en el medio decide la respuesta
    private void assertZeroRowsAnswers(User reread, HttpStatus status, String reason) {
        when(userRepository.findById(principal.id()))
                .thenReturn(Optional.of(stored(User.Role.PATIENT)), Optional.of(reread));
        givenTheUpdateAffects(0);

        assertThatThrownBy(() -> userService.requestDoctor(principal, national("Cardiología", "MN-1")))
                .satisfies(e -> assertError(e, status, reason));

        verifyUpdate("Cardiología", User.LicenseType.NATIONAL, "MN-1", null);
        verify(userRepository, times(2)).findById(principal.id());
        verify(loginAttemptService, never()).recordFailure(anyString());
    }

    @Test
    void requestDoctorWithZeroRowsBecauseOfAConcurrentDeactivationIs401() {
        assertZeroRowsAnswers(deletedPatient(), HttpStatus.UNAUTHORIZED, RefreshTokenService.INVALID_SESSION);
    }

    @Test
    void requestDoctorWithZeroRowsBecauseTheUserIsNowADoctorIs403() {
        assertZeroRowsAnswers(stored(User.Role.DOCTOR), HttpStatus.FORBIDDEN, NOT_A_PATIENT);
    }

    @Test
    void requestDoctorWithZeroRowsAndStillAnActivePatientIs409() {
        assertZeroRowsAnswers(stored(User.Role.PATIENT), HttpStatus.CONFLICT,
                "No se pudo guardar el pedido. Probá de nuevo");
    }

    // El pisado de los datos lo hace la base: acá se comprueba cada llamada
    @Test
    void requestDoctorCanBeResentAndEverySubmissionIsSavedAndCounted() {
        givenAnActivePatient();
        givenTheUpdateAffects(1);

        userService.requestDoctor(principal, national("Cardiología", "MN-1"));
        userService.requestDoctor(principal, provincial("Salta"));

        verifyUpdate("Cardiología", User.LicenseType.NATIONAL, "MN-1", null);
        verifyUpdate("Cardiología", User.LicenseType.PROVINCIAL, "MP-1234", "Salta");
        verify(loginAttemptService, times(2)).recordFailure(limiterKey());
    }
}
