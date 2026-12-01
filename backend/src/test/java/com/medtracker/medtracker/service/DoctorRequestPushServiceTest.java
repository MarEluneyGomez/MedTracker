package com.medtracker.medtracker.service;

import com.medtracker.medtracker.model.User;
import com.medtracker.medtracker.repository.UserRepository;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DoctorRequestPushServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 30, 12, 0);
    private static final LocalDateTime REQUESTED = LocalDateTime.of(2026, 11, 20, 9, 30);
    private static final LocalDateTime EARLIER = LocalDateTime.of(2026, 11, 1, 8, 0);
    private static final Pageable FIRST_PAGE = PageRequest.of(0, 200);
    private static final String REJECTED_BODY = "Hay una decisión sobre tu pedido. Abrí la app para ver el detalle.";

    @Mock
    private UserRepository userRepository;
    @Mock
    private PushSender pushSender;
    @Mock
    private PlatformTransactionManager transactionManager;

    // Reloj controlado por el test: avanza sin dormir
    private static final class MutableClock extends Clock {
        private Instant instant = NOW.toInstant(ZoneOffset.UTC);

        void advance(Duration duration) {
            instant = instant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }

    private final MutableClock clock = new MutableClock();

    private DoctorRequestPushService service(String allowedUserIds) {
        return new DoctorRequestPushService(userRepository, pushSender, clock, transactionManager, allowedUserIds);
    }

    private static User.UserBuilder user(User.Role role, User.DoctorRequestStatus status) {
        return User.builder().id(UUID.randomUUID()).role(role).fcmToken("token-de-prueba")
                .name("Nombre Ficticio").email("ficticio@example.com")
                .doctorLicenseNumber("MN-99999").doctorSpecialty("Cardiología")
                .doctorRequestStatus(status).doctorRequestedAt(REQUESTED);
    }

    private static User approved() {
        return user(User.Role.DOCTOR, User.DoctorRequestStatus.APPROVED).build();
    }

    private static User rejected() {
        return user(User.Role.PATIENT, User.DoctorRequestStatus.REJECTED)
                .doctorRequestRejectionReason("motivo reservado").build();
    }

    private void stubCandidates(User... users) {
        when(userRepository.findDoctorRequestPushCandidates(User.DoctorRequestStatus.APPROVED,
                User.DoctorRequestStatus.REJECTED, User.Role.DOCTOR, User.Role.PATIENT, FIRST_PAGE))
                .thenReturn(List.of(users));
    }

    private void stubReread(User user) {
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
    }

    private void stubClaim(User user, int rows) {
        when(userRepository.claimDoctorRequestPush(user.getId(), user.getRole(), user.getDoctorRequestStatus(),
                user.getDoctorRequestedAt(), user.getDoctorRequestNotifiedStatus(),
                user.getDoctorRequestNotifiedFor())).thenReturn(rows);
    }

    private void stubPending(User user) {
        stubReread(user);
        stubClaim(user, 1);
    }

    private List<PushMessage> sentMessages(int count) {
        ArgumentCaptor<PushMessage> messages = ArgumentCaptor.forClass(PushMessage.class);
        verify(pushSender, times(count)).send(messages.capture());
        return messages.getAllValues();
    }

    private void verifyRestored(User user) {
        verify(userRepository).restoreDoctorRequestPush(user.getId(), user.getDoctorRequestStatus(),
                user.getDoctorRequestedAt(), user.getDoctorRequestNotifiedStatus(),
                user.getDoctorRequestNotifiedFor());
    }

    private void verifyNeverRestored() {
        verify(userRepository, never()).restoreDoctorRequestPush(any(), any(), any(), any(), any());
    }

    private void verifyNeverClaimed() {
        verify(userRepository, never()).claimDoctorRequestPush(any(), any(), any(), any(), any(), any());
    }

    private static DoctorRequestPushService.PushRunResult counts(int sent, int invalid, int transientErrors,
                                                                 int claimed) {
        return new DoctorRequestPushService.PushRunResult(sent, invalid, transientErrors, claimed);
    }

    @Test
    void anApprovalIsClaimedAndThenSentWithTheExactTextDataAndTtl() {
        User user = approved();
        stubCandidates(user);
        stubPending(user);
        when(pushSender.send(any())).thenReturn(PushResult.SENT);

        assertThat(service("").sendDuePushes()).isEqualTo(counts(1, 0, 0, 0));

        assertThat(sentMessages(1).get(0)).isEqualTo(new PushMessage("token-de-prueba", "Tu pedido de médico",
                "Fue aprobado. Abrí la app para ver el modo médico.",
                Map.of("type", "DOCTOR_REQUEST", "status", "APPROVED"), Duration.ofHours(24)));
        // La reserva se confirma antes de enviar
        InOrder order = inOrder(userRepository, transactionManager, pushSender);
        order.verify(userRepository).claimDoctorRequestPush(user.getId(), User.Role.DOCTOR,
                User.DoctorRequestStatus.APPROVED, REQUESTED, null, null);
        order.verify(transactionManager).commit(any());
        order.verify(pushSender).send(any());
        verifyNeverRestored();
    }

    // Una revocación deja la misma fila que un rechazo (REJECTED y rol paciente),
    // con la marca de la aprobación anterior
    @Test
    void aRejectionAndARevocationSendTheSameTextWithoutReasonOrPersonalData() {
        User rejection = rejected();
        User revocation = user(User.Role.PATIENT, User.DoctorRequestStatus.REJECTED)
                .doctorRequestNotifiedStatus(User.DoctorRequestStatus.APPROVED)
                .doctorRequestNotifiedFor(REQUESTED).build();
        stubCandidates(rejection, revocation);
        stubPending(rejection);
        stubPending(revocation);
        when(pushSender.send(any())).thenReturn(PushResult.SENT);

        assertThat(service("").sendDuePushes()).isEqualTo(counts(2, 0, 0, 0));

        PushMessage expected = new PushMessage("token-de-prueba", "Tu pedido de médico", REJECTED_BODY,
                Map.of("type", "DOCTOR_REQUEST", "status", "REJECTED"), Duration.ofHours(24));
        assertThat(sentMessages(2)).containsExactly(expected, expected);
    }

    @Test
    void aRoleThatDoesNotMatchTheStatusIsSkippedOnTheReread() {
        User approvedPatient = user(User.Role.PATIENT, User.DoctorRequestStatus.APPROVED).build();
        User rejectedDoctor = user(User.Role.DOCTOR, User.DoctorRequestStatus.REJECTED).build();
        User rejectedCaregiver = user(User.Role.CAREGIVER, User.DoctorRequestStatus.REJECTED).build();
        User pending = user(User.Role.PATIENT, User.DoctorRequestStatus.PENDING).build();
        stubCandidates(approvedPatient, rejectedDoctor, rejectedCaregiver, pending);
        stubReread(approvedPatient);
        stubReread(rejectedDoctor);
        stubReread(rejectedCaregiver);
        stubReread(pending);

        assertThat(service("").sendDuePushes()).isEqualTo(counts(0, 0, 0, 0));

        verifyNeverClaimed();
        verifyNoInteractions(pushSender);
    }

    @Test
    void withoutTokenDeactivatedMissingOrAlreadyNotifiedNothingIsClaimed() {
        User noToken = user(User.Role.DOCTOR, User.DoctorRequestStatus.APPROVED).fcmToken(null).build();
        User blankToken = user(User.Role.DOCTOR, User.DoctorRequestStatus.APPROVED).fcmToken("  \t ").build();
        User deactivated = user(User.Role.DOCTOR, User.DoctorRequestStatus.APPROVED).deletedAt(NOW).build();
        User notified = user(User.Role.DOCTOR, User.DoctorRequestStatus.APPROVED)
                .doctorRequestNotifiedStatus(User.DoctorRequestStatus.APPROVED)
                .doctorRequestNotifiedFor(REQUESTED).build();
        User missing = approved();
        stubCandidates(noToken, blankToken, deactivated, notified, missing);
        stubReread(noToken);
        stubReread(blankToken);
        stubReread(deactivated);
        stubReread(notified);
        when(userRepository.findById(missing.getId())).thenReturn(Optional.empty());

        assertThat(service("").sendDuePushes()).isEqualTo(counts(0, 0, 0, 0));

        verifyNeverClaimed();
        verifyNoInteractions(pushSender);
    }

    // Un reenvío vuelto a rechazar tiene el mismo estado pero otra fecha de pedido
    @Test
    void aNewRequestRejectedAgainIsNotifiedAndTheTokenIsTrimmed() {
        User user = user(User.Role.PATIENT, User.DoctorRequestStatus.REJECTED).fcmToken("  token-de-prueba ")
                .doctorRequestNotifiedStatus(User.DoctorRequestStatus.REJECTED)
                .doctorRequestNotifiedFor(EARLIER).build();
        stubCandidates(user);
        stubPending(user);
        when(pushSender.send(any())).thenReturn(PushResult.SENT);

        assertThat(service("").sendDuePushes()).isEqualTo(counts(1, 0, 0, 0));

        assertThat(sentMessages(1).get(0).token()).isEqualTo("token-de-prueba");
    }

    @Test
    void anInvalidTokenRestoresThePreviousMarksAndClearsTheToken() {
        User user = user(User.Role.PATIENT, User.DoctorRequestStatus.REJECTED)
                .doctorRequestNotifiedStatus(User.DoctorRequestStatus.APPROVED)
                .doctorRequestNotifiedFor(EARLIER).build();
        stubCandidates(user);
        stubPending(user);
        when(pushSender.send(any())).thenReturn(PushResult.INVALID_TOKEN);

        assertThat(service("").sendDuePushes()).isEqualTo(counts(0, 1, 0, 0));

        verifyRestored(user);
        verify(userRepository).clearFcmTokenIfEquals(user.getId(), "token-de-prueba", NOW);
    }

    @Test
    void aTransientErrorAnExceptionOrANullResultRestoreTheMarksAndTheOthersContinue() {
        User first = approved();
        User second = approved();
        User third = approved();
        User fourth = approved();
        stubCandidates(first, second, third, fourth);
        stubPending(first);
        stubPending(second);
        stubPending(third);
        stubPending(fourth);
        when(pushSender.send(any())).thenReturn(PushResult.TRANSIENT_ERROR)
                .thenThrow(new IllegalStateException("fallo simulado"))
                .thenReturn(null)
                .thenReturn(PushResult.SENT);

        assertThat(service("").sendDuePushes()).isEqualTo(counts(1, 0, 3, 0));

        verifyRestored(first);
        verifyRestored(second);
        verifyRestored(third);
        verify(userRepository, times(3)).restoreDoctorRequestPush(any(), any(), any(), any(), any());
        verify(userRepository, never()).clearFcmTokenIfEquals(any(), any(), any());
    }

    @Test
    void anErrorRestoresTheMarksAndIsRethrown() {
        User user = approved();
        stubCandidates(user);
        stubPending(user);
        when(pushSender.send(any())).thenThrow(new NoClassDefFoundError("simulado"));

        assertThatThrownBy(() -> service("").sendDuePushes()).isInstanceOf(NoClassDefFoundError.class);

        verifyRestored(user);
    }

    @Test
    void aLostClaimIsNotSentNorRestored() {
        User lost = approved();
        User next = approved();
        stubCandidates(lost, next);
        stubReread(lost);
        stubClaim(lost, 0);
        stubPending(next);
        when(pushSender.send(any())).thenReturn(PushResult.SENT);

        assertThat(service("").sendDuePushes()).isEqualTo(counts(1, 0, 0, 1));

        sentMessages(1);
        verifyNeverRestored();
    }

    @Test
    void aDatabaseFailureWithOneUserDoesNotStopTheOthers() {
        User broken = approved();
        User next = approved();
        stubCandidates(broken, next);
        when(userRepository.findById(broken.getId())).thenThrow(new IllegalStateException("fallo simulado"));
        stubPending(next);
        when(pushSender.send(any())).thenReturn(PushResult.SENT);

        assertThat(service("").sendDuePushes()).isEqualTo(counts(1, 0, 0, 0));
    }

    @Test
    void aFailedRestoreStillClearsAnInvalidToken() {
        User user = approved();
        stubCandidates(user);
        stubPending(user);
        when(pushSender.send(any())).thenReturn(PushResult.INVALID_TOKEN);
        when(userRepository.restoreDoctorRequestPush(any(), any(), any(), any(), any()))
                .thenThrow(new IllegalStateException("fallo simulado"));

        assertThat(service("").sendDuePushes()).isEqualTo(counts(0, 1, 0, 0));

        verify(userRepository).clearFcmTokenIfEquals(user.getId(), "token-de-prueba", NOW);
    }

    @Test
    void aFailureClearingAnInvalidTokenKeepsTheMarksRestoredAndTheOthersContinue() {
        User broken = approved();
        User next = approved();
        stubCandidates(broken, next);
        stubPending(broken);
        stubPending(next);
        when(pushSender.send(any())).thenReturn(PushResult.INVALID_TOKEN).thenReturn(PushResult.SENT);
        when(userRepository.clearFcmTokenIfEquals(broken.getId(), "token-de-prueba", NOW))
                .thenThrow(new IllegalStateException("fallo simulado"));

        // El que falló al limpiar el token no entra en ningún conteo
        assertThat(service("").sendDuePushes()).isEqualTo(counts(1, 0, 0, 0));

        verifyRestored(broken);
        sentMessages(2);
    }

    @Test
    void withAllowedIdsOnlyTheLimitedQueryRuns() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        when(userRepository.findDoctorRequestPushCandidatesForUsers(User.DoctorRequestStatus.APPROVED,
                User.DoctorRequestStatus.REJECTED, User.Role.DOCTOR, User.Role.PATIENT, Set.of(first, second),
                FIRST_PAGE)).thenReturn(List.of());

        assertThat(service(" " + first + " , " + second + ",").sendDuePushes()).isEqualTo(counts(0, 0, 0, 0));

        verify(userRepository, never()).findDoctorRequestPushCandidates(any(), any(), any(), any(), any());
    }

    @Test
    void anInvalidAllowedIdStopsTheStartupWithoutShowingTheValue() {
        assertThatThrownBy(() -> service("no-es-un-uuid"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("medtracker.push.allowed-user-ids debe ser una lista de UUID separados por coma");
    }

    // El tope de cantidad es el tamaño de la única página que se pide por ciclo
    @Test
    void aSingleBatchOfTwoHundredIsRequestedPerCycle() {
        stubCandidates();

        service("").sendDuePushes();

        ArgumentCaptor<Pageable> page = ArgumentCaptor.forClass(Pageable.class);
        verify(userRepository, times(1))
                .findDoctorRequestPushCandidates(any(), any(), any(), any(), page.capture());
        assertThat(page.getValue().getPageSize()).isEqualTo(200);
        assertThat(page.getValue().getPageNumber()).isZero();
    }

    @Test
    void afterFortyFiveSecondsTheRestWaitsForTheNextCycleWithoutBeingClaimed() {
        User first = approved();
        User second = approved();
        stubCandidates(first, second);
        stubPending(first);
        when(pushSender.send(any())).thenAnswer(invocation -> {
            clock.advance(Duration.ofSeconds(45));
            return PushResult.SENT;
        });

        assertThat(service("").sendDuePushes()).isEqualTo(counts(1, 0, 0, 0));

        verify(userRepository, never()).findById(second.getId());
    }

    @Test
    void theLogsNeverCarryTokensTextsIdsOrPersonalData() {
        User user = rejected();
        stubCandidates(user);
        stubPending(user);
        when(pushSender.send(any())).thenThrow(new IllegalStateException("token-de-prueba motivo reservado"));
        Logger logger = (Logger) LoggerFactory.getLogger(DoctorRequestPushService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            service("").sendDuePushes();
        } finally {
            logger.detachAppender(appender);
        }

        assertThat(appender.list).isNotEmpty().allSatisfy(event -> {
            String text = event.getFormattedMessage() + Arrays.toString(event.getArgumentArray());
            assertThat(text).doesNotContain("token-de-prueba", "motivo reservado", "Ficticio", "ficticio@",
                    "MN-99999", user.getId().toString(), REJECTED_BODY);
            assertThat(event.getThrowableProxy()).isNull();
        });
    }
}
