package com.medtracker.medtracker.service;

import com.medtracker.medtracker.model.CaregiverLink;
import com.medtracker.medtracker.model.CaregiverLinkId;
import com.medtracker.medtracker.model.Dose;
import com.medtracker.medtracker.model.Notification;
import com.medtracker.medtracker.model.Reminder;
import com.medtracker.medtracker.model.Treatment;
import com.medtracker.medtracker.model.User;
import com.medtracker.medtracker.repository.CaregiverLinkRepository;
import com.medtracker.medtracker.repository.DoseRepository;
import com.medtracker.medtracker.repository.DoseRepository.CaregiverPushCandidate;
import com.medtracker.medtracker.repository.NotificationRepository;
import com.medtracker.medtracker.repository.UserRepository;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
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
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DosePushServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 13, 12, 0);
    private static final Pageable FIRST_PAGE = PageRequest.of(0, 200);

    @Mock
    private DoseRepository doseRepository;
    @Mock
    private NotificationRepository notificationRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private CaregiverLinkRepository caregiverLinkRepository;
    @Mock
    private PushSender pushSender;
    @Mock
    private PlatformTransactionManager transactionManager;

    private DosePushService service(long delay, long catchUp, String allowedUserIds, long skipAfter) {
        return new DosePushService(doseRepository, notificationRepository, userRepository, caregiverLinkRepository,
                pushSender, Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC), transactionManager,
                delay, catchUp, allowedUserIds, skipAfter);
    }

    private DosePushService defaultService() {
        return service(15, 30, "", 120);
    }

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

    private DosePushService serviceWith(Clock clock) {
        return new DosePushService(doseRepository, notificationRepository, userRepository, caregiverLinkRepository,
                pushSender, clock, transactionManager, 15, 30, "", 120);
    }

    // Un par (toma, tutor) como el que devuelve la consulta de la pasada 2
    private record Pair(UUID getDoseId, UUID getCaregiverId) implements CaregiverPushCandidate {
    }

    private static Pair pair(Dose dose, User caregiver) {
        return new Pair(dose.getId(), caregiver.getId());
    }

    private static User caregiver(String token) {
        return User.builder().id(UUID.randomUUID()).role(User.Role.CAREGIVER).fcmToken(token).build();
    }

    private static User patientOf(Dose dose) {
        return dose.getReminder().getTreatment().getUser();
    }

    private void stubPairs(Pair... pairs) {
        when(doseRepository.findCaregiverPushCandidates(any(), any(), eq(Dose.DoseStatus.PENDING),
                eq(User.Role.PATIENT), eq(User.Role.CAREGIVER), eq(FIRST_PAGE)))
                .thenReturn(List.of(pairs));
    }

    private CaregiverLink stubLink(User caregiver, Dose dose) {
        User patient = patientOf(dose);
        CaregiverLinkId id = new CaregiverLinkId(caregiver.getId(), patient.getId());
        CaregiverLink link = CaregiverLink.builder().id(id).caregiver(caregiver).patient(patient).build();
        when(caregiverLinkRepository.findById(id)).thenReturn(Optional.of(link));
        return link;
    }

    private void verifyCaregiverQueriesNeverRun() {
        verify(doseRepository, never()).findCaregiverPushCandidates(any(), any(), any(), any(), any(), any());
        verify(doseRepository, never())
                .findCaregiverPushCandidatesForUsers(any(), any(), any(), any(), any(), any(), any());
    }

    private List<PushMessage> sentMessages(int count) {
        ArgumentCaptor<PushMessage> messages = ArgumentCaptor.forClass(PushMessage.class);
        verify(pushSender, times(count)).send(messages.capture());
        return messages.getAllValues();
    }

    private List<Notification> savedNotifications(int count) {
        ArgumentCaptor<Notification> saved = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository, times(count)).saveAndFlush(saved.capture());
        return saved.getAllValues();
    }

    private static List<ILoggingEvent> logsOf(Runnable action) {
        Logger logger = (Logger) org.slf4j.LoggerFactory.getLogger(DosePushService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            action.run();
        } finally {
            logger.detachAppender(appender);
        }
        return appender.list;
    }

    // Corre un ciclo y exige que no haya quedado ningún log de falla: el servicio
    // registra los fallos tragados en ERROR, y el del envío en WARN
    private static DosePushService.PushRunResult runWithoutFailureLogs(DosePushService service) {
        DosePushService.PushRunResult[] result = new DosePushService.PushRunResult[1];
        List<ILoggingEvent> logs = logsOf(() -> result[0] = service.sendDuePushes());
        assertThat(logs).filteredOn(event -> event.getLevel().isGreaterOrEqual(Level.WARN)).isEmpty();
        return result[0];
    }

    private static Dose dose(String token, String message) {
        User user = User.builder().id(UUID.randomUUID()).role(User.Role.PATIENT).fcmToken(token).build();
        Treatment treatment = Treatment.builder().id(UUID.randomUUID()).user(user).build();
        Reminder reminder = Reminder.builder().id(UUID.randomUUID()).treatment(treatment).message(message).build();
        return Dose.builder().id(UUID.randomUUID()).reminder(reminder)
                .scheduledAt(NOW.minusMinutes(20)).build();
    }

    private static Dose doseAt(String token, String message, LocalDateTime scheduledAt) {
        Dose dose = dose(token, message);
        dose.setScheduledAt(scheduledAt);
        return dose;
    }

    // Copia independiente de la toma y su cadena, como la que traería una
    // relectura de la base (otras instancias, mismos ids y valores)
    private static Dose copyOf(Dose source) {
        Reminder reminder = source.getReminder();
        Treatment treatment = reminder.getTreatment();
        User user = treatment.getUser();
        User userCopy = User.builder().id(user.getId()).role(user.getRole()).fcmToken(user.getFcmToken())
                .deletedAt(user.getDeletedAt()).build();
        Treatment treatmentCopy = Treatment.builder().id(treatment.getId()).user(userCopy)
                .deletedAt(treatment.getDeletedAt()).completed(treatment.isCompleted()).build();
        Reminder reminderCopy = Reminder.builder().id(reminder.getId()).treatment(treatmentCopy)
                .message(reminder.getMessage()).active(reminder.isActive()).deletedAt(reminder.getDeletedAt()).build();
        return Dose.builder().id(source.getId()).reminder(reminderCopy).scheduledAt(source.getScheduledAt())
                .status(source.getStatus()).build();
    }

    private void stubCandidates(Dose... doses) {
        when(doseRepository.findPushCandidates(any(), any(), eq(Dose.DoseStatus.PENDING),
                eq(User.Role.PATIENT), eq(FIRST_PAGE)))
                .thenReturn(List.of(doses));
    }

    private void stubReread(Dose dose) {
        when(doseRepository.findByIdAndDeletedAtIsNull(dose.getId())).thenReturn(Optional.of(dose));
    }

    private void stubSaveAssignsIds() {
        when(notificationRepository.saveAndFlush(any(Notification.class))).thenAnswer(invocation -> {
            Notification notification = invocation.getArgument(0);
            notification.setId(UUID.randomUUID());
            return notification;
        });
    }

    @Test
    void sendsAndReservesAnEligibleDose() {
        Dose dose = dose("  token-1  ", "Tomar el ibuprofeno");
        stubCandidates(dose);
        stubReread(dose);
        stubSaveAssignsIds();
        when(pushSender.send(any())).thenReturn(PushResult.SENT);

        DosePushService.PushRunResult result = defaultService().sendDuePushes();

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(1, 0, 0, 0));
        ArgumentCaptor<PushMessage> message = ArgumentCaptor.forClass(PushMessage.class);
        verify(pushSender).send(message.capture());
        assertThat(message.getValue().token()).isEqualTo("token-1");
        assertThat(message.getValue().title()).isEqualTo("Recordatorio de medicación");
        // El push lleva un cuerpo genérico; el texto del recordatorio queda solo en la notification
        assertThat(message.getValue().body()).isEqualTo("Tenés una toma pendiente");
        assertThat(message.getValue().data())
                .isEqualTo(Map.of("type", "DOSE_REMINDER", "doseId", dose.getId().toString()));
        // Toma de hace 20 minutos y auto-skip a los 120: le quedan 100 minutos de vigencia
        assertThat(message.getValue().ttl()).isEqualTo(Duration.ofMinutes(100));

        ArgumentCaptor<Notification> saved = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).saveAndFlush(saved.capture());
        Reminder reminder = dose.getReminder();
        assertThat(saved.getValue().getUser()).isSameAs(reminder.getTreatment().getUser());
        assertThat(saved.getValue().getReminder()).isSameAs(reminder);
        assertThat(saved.getValue().getDose()).isSameAs(dose);
        assertThat(saved.getValue().getMessage()).isEqualTo("Tomar el ibuprofeno");
        verify(notificationRepository, never()).deleteById(any());
    }

    @Test
    void doesNotSendWhenTheDoseIsNoLongerPendingOnReread() {
        Dose dose = dose("token-1", "Tomar");
        stubCandidates(dose);
        Dose confirmed = Dose.builder().id(dose.getId()).reminder(dose.getReminder())
                .status(Dose.DoseStatus.CONFIRMED).build();
        stubReread(confirmed);

        DosePushService.PushRunResult result = defaultService().sendDuePushes();

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(0, 0, 0, 0));
        verify(notificationRepository, never()).saveAndFlush(any());
        verifyNoInteractions(pushSender);
    }

    @Test
    void doesNotSendWhenTheDoseNoLongerExistsOnReread() {
        Dose dose = dose("token-1", "Tomar");
        stubCandidates(dose);
        when(doseRepository.findByIdAndDeletedAtIsNull(dose.getId())).thenReturn(Optional.empty());

        defaultService().sendDuePushes();

        verify(notificationRepository, never()).saveAndFlush(any());
        verifyNoInteractions(pushSender);
    }

    @Test
    void doesNotSendWhenTheDoseAlreadyHasANotification() {
        Dose dose = dose("token-1", "Tomar");
        stubCandidates(dose);
        stubReread(dose);
        when(notificationRepository.existsByDoseIdAndUserId(dose.getId(), patientOf(dose).getId())).thenReturn(true);

        DosePushService.PushRunResult result = defaultService().sendDuePushes();

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(0, 0, 0, 0));
        verify(notificationRepository, never()).saveAndFlush(any());
        verifyNoInteractions(pushSender);
    }

    @Test
    void anIntegrityViolationOnInsertMeansAlreadyClaimedAndDeletesNothing() {
        Dose dose = dose("token-1", "Tomar");
        stubCandidates(dose);
        stubReread(dose);
        // false al reservar; true después, cuando otra instancia ya la había reservado
        when(notificationRepository.existsByDoseIdAndUserId(dose.getId(), patientOf(dose).getId()))
                .thenReturn(false, true);
        when(notificationRepository.saveAndFlush(any(Notification.class)))
                .thenThrow(new DataIntegrityViolationException("duplicado"));

        DosePushService.PushRunResult result = defaultService().sendDuePushes();

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(0, 0, 0, 1));
        verifyNoInteractions(pushSender);
        verify(notificationRepository, never()).deleteById(any());
        verify(userRepository, never()).clearFcmTokenIfEquals(any(), any(), any());
    }

    @Test
    void anIntegrityViolationNotCausedByTheDoseIndexIsNotCountedAndTheNextDoseIsProcessed() {
        Dose first = dose("token-1", "Primera");
        Dose second = dose("token-2", "Segunda");
        stubCandidates(first, second);
        stubReread(first);
        stubReread(second);
        // existsByDoseIdAndUserId devuelve siempre false: la violación no fue por (dose_id, user_id)
        when(notificationRepository.saveAndFlush(any(Notification.class)))
                .thenThrow(new DataIntegrityViolationException("otra restriccion"))
                .thenAnswer(invocation -> {
                    Notification notification = invocation.getArgument(0);
                    notification.setId(UUID.randomUUID());
                    return notification;
                });
        when(pushSender.send(any())).thenReturn(PushResult.SENT);

        DosePushService.PushRunResult result = defaultService().sendDuePushes();

        // Solo cuenta la segunda; la primera no suma a ningún contador
        assertThat(result).isEqualTo(new DosePushService.PushRunResult(1, 0, 0, 0));
        ArgumentCaptor<PushMessage> message = ArgumentCaptor.forClass(PushMessage.class);
        verify(pushSender).send(message.capture());
        assertThat(message.getValue().data()).containsEntry("doseId", second.getId().toString());
        verify(notificationRepository, never()).deleteById(any());
        verify(userRepository, never()).clearFcmTokenIfEquals(any(), any(), any());
    }

    @Test
    void aTransientErrorReleasesTheReservationAndKeepsTheToken() {
        Dose dose = dose("token-1", "Tomar");
        stubCandidates(dose);
        stubReread(dose);
        stubSaveAssignsIds();
        when(pushSender.send(any())).thenReturn(PushResult.TRANSIENT_ERROR);

        DosePushService.PushRunResult result = defaultService().sendDuePushes();

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(0, 0, 1, 0));
        ArgumentCaptor<Notification> saved = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).saveAndFlush(saved.capture());
        verify(notificationRepository).deleteById(saved.getValue().getId());
        verify(userRepository, never()).clearFcmTokenIfEquals(any(), any(), any());
    }

    @Test
    void anInvalidTokenReleasesTheReservationAndClearsTheTrimmedToken() {
        Dose dose = dose("  token-1 ", "Tomar");
        stubCandidates(dose);
        stubReread(dose);
        stubSaveAssignsIds();
        when(pushSender.send(any())).thenReturn(PushResult.INVALID_TOKEN);

        DosePushService.PushRunResult result = defaultService().sendDuePushes();

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(0, 1, 0, 0));
        ArgumentCaptor<Notification> saved = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).saveAndFlush(saved.capture());
        verify(notificationRepository).deleteById(saved.getValue().getId());
        verify(userRepository).clearFcmTokenIfEquals(
                dose.getReminder().getTreatment().getUser().getId(), "token-1", NOW);
    }

    @Test
    void aSenderExceptionIsTransientAndProcessingContinuesWithTheNextDose() {
        Dose first = dose("token-1", "Primera");
        Dose second = dose("token-2", "Segunda");
        stubCandidates(first, second);
        stubReread(first);
        stubReread(second);
        stubSaveAssignsIds();
        when(pushSender.send(any()))
                .thenThrow(new IllegalStateException("detalle que no debe loguearse"))
                .thenReturn(PushResult.SENT);

        DosePushService.PushRunResult result = defaultService().sendDuePushes();

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(1, 0, 1, 0));
        verify(notificationRepository).deleteById(any());
        verify(userRepository, never()).clearFcmTokenIfEquals(any(), any(), any());
    }

    @Test
    void aFailureInOneDoseDoesNotStopTheOthers() {
        Dose first = dose("token-1", "Primera");
        Dose second = dose("token-2", "Segunda");
        stubCandidates(first, second);
        when(doseRepository.findByIdAndDeletedAtIsNull(first.getId())).thenThrow(new IllegalStateException("base caida"));
        stubReread(second);
        stubSaveAssignsIds();
        when(pushSender.send(any())).thenReturn(PushResult.SENT);

        DosePushService.PushRunResult result = defaultService().sendDuePushes();

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(1, 0, 0, 0));
    }

    @Test
    void aBlankTokenIsIgnored() {
        Dose dose = dose("   ", "Tomar");
        stubCandidates(dose);

        DosePushService.PushRunResult result = defaultService().sendDuePushes();

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(0, 0, 0, 0));
        verifyNoInteractions(notificationRepository, pushSender, caregiverLinkRepository);
        verify(doseRepository, never()).findByIdAndDeletedAtIsNull(any());
    }

    @Test
    void theWindowIsNowMinusDelayMinusCatchUpUpToNowMinusDelay() {
        defaultService().sendDuePushes();

        verify(doseRepository).findPushCandidates(NOW.minusMinutes(45), NOW.minusMinutes(15),
                Dose.DoseStatus.PENDING, User.Role.PATIENT, FIRST_PAGE);
        verify(doseRepository).findCaregiverPushCandidates(NOW.minusMinutes(45), NOW.minusMinutes(15),
                Dose.DoseStatus.PENDING, User.Role.PATIENT, User.Role.CAREGIVER, FIRST_PAGE);
    }

    @Test
    void withZeroDelayThePushIsDueAtTheScheduledTime() {
        service(0, 30, "", 120).sendDuePushes();

        verify(doseRepository).findPushCandidates(NOW.minusMinutes(30), NOW,
                Dose.DoseStatus.PENDING, User.Role.PATIENT, FIRST_PAGE);
        verify(doseRepository).findCaregiverPushCandidates(NOW.minusMinutes(30), NOW,
                Dose.DoseStatus.PENDING, User.Role.PATIENT, User.Role.CAREGIVER, FIRST_PAGE);
    }

    @Test
    void withZeroDelayTheTtlIsAlsoComputedFromTheScheduledTimeOfTheDose() {
        Dose dose = dose("token-1", "Tomar");
        stubCandidates(dose);
        stubReread(dose);
        stubSaveAssignsIds();
        when(pushSender.send(any())).thenReturn(PushResult.SENT);

        service(0, 30, "", 120).sendDuePushes();

        ArgumentCaptor<PushMessage> message = ArgumentCaptor.forClass(PushMessage.class);
        verify(pushSender).send(message.capture());
        assertThat(message.getValue().ttl()).isEqualTo(Duration.ofMinutes(100));
    }

    @Test
    void theTtlIsComputedPerDoseSoALateDoseGetsAShorterOne() {
        Dose recent = doseAt("token-1", "Tomar", NOW.minusMinutes(20));
        Dose late = doseAt("token-2", "Tomar", NOW.minusMinutes(100));
        stubCandidates(recent, late);
        stubReread(recent);
        stubReread(late);
        stubSaveAssignsIds();
        when(pushSender.send(any())).thenReturn(PushResult.SENT);

        defaultService().sendDuePushes();

        ArgumentCaptor<PushMessage> messages = ArgumentCaptor.forClass(PushMessage.class);
        verify(pushSender, times(2)).send(messages.capture());
        assertThat(messages.getAllValues()).extracting(PushMessage::ttl)
                .containsExactly(Duration.ofMinutes(100), Duration.ofMinutes(20));
    }

    @Test
    void aDoseWhoseValidityIsExhaustedIsNeitherReservedNorSentNorCounted() {
        // Justo a los 120 minutos (ttl cero) y pasada de los 120 (ttl negativo)
        Dose exact = doseAt("token-1", "Tomar", NOW.minusMinutes(120));
        Dose past = doseAt("token-2", "Tomar", NOW.minusMinutes(130));
        stubCandidates(exact, past);
        stubReread(exact);
        stubReread(past);

        DosePushService.PushRunResult result = defaultService().sendDuePushes();

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(0, 0, 0, 0));
        verify(notificationRepository, never()).existsByDoseIdAndUserId(any(), any());
        verify(notificationRepository, never()).saveAndFlush(any());
        verifyNoInteractions(pushSender);
    }

    @Test
    void aDoseThatIsNoLongerValidOnRereadIsNotReservedNorSentNorCounted() {
        List<Consumer<Dose>> changes = List.of(
                dose -> dose.getReminder().setActive(false),
                dose -> dose.getReminder().setDeletedAt(NOW.minusMinutes(1)),
                dose -> dose.getReminder().getTreatment().setDeletedAt(NOW.minusMinutes(1)),
                dose -> dose.getReminder().getTreatment().setCompleted(true),
                dose -> dose.getReminder().getTreatment().getUser().setDeletedAt(NOW.minusMinutes(1)),
                dose -> dose.getReminder().getTreatment().getUser().setFcmToken("   "));
        Dose[] snapshots = new Dose[changes.size()];
        for (int i = 0; i < changes.size(); i++) {
            snapshots[i] = dose("token-" + i, "Tomar");
            Dose reread = copyOf(snapshots[i]);
            changes.get(i).accept(reread);
            stubReread(reread);
        }
        stubCandidates(snapshots);

        DosePushService.PushRunResult result = defaultService().sendDuePushes();

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(0, 0, 0, 0));
        verify(notificationRepository, never()).saveAndFlush(any());
        verifyNoInteractions(pushSender);
    }

    // El dueño dejó de ser paciente después de la consulta de candidatos
    @Test
    void anOwnerWhoIsNoLongerAPatientOnRereadIsNotReservedNorSent() {
        Dose snapshot = dose("token-1", "Tomar");
        Dose reread = copyOf(snapshot);
        reread.getReminder().getTreatment().getUser().setRole(User.Role.DOCTOR);
        stubCandidates(snapshot);
        stubReread(reread);

        DosePushService.PushRunResult result = defaultService().sendDuePushes();

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(0, 0, 0, 0));
        verify(notificationRepository, never()).saveAndFlush(any());
        verifyNoInteractions(pushSender);
    }

    // El tratamiento se completó después de la consulta de candidatos: la toma
    // PENDING no se reserva ni se envía
    @Test
    void aCompletedTreatmentOnRereadIsNotReservedNorSent() {
        Dose snapshot = dose("token-1", "Tomar");
        Dose reread = copyOf(snapshot);
        reread.getReminder().getTreatment().setCompleted(true);
        stubCandidates(snapshot);
        stubReread(reread);

        DosePushService.PushRunResult result = defaultService().sendDuePushes();

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(0, 0, 0, 0));
        verify(notificationRepository, never()).saveAndFlush(any());
        verifyNoInteractions(pushSender);
    }

    @Test
    void aTreatmentThatIsNotCompletedStillReservesAndSends() {
        Dose dose = dose("token-1", "Tomar");
        Dose reread = copyOf(dose);
        reread.getReminder().getTreatment().setCompleted(false);
        stubCandidates(dose);
        stubReread(reread);
        stubSaveAssignsIds();
        when(pushSender.send(any())).thenReturn(PushResult.SENT);

        DosePushService.PushRunResult result = defaultService().sendDuePushes();

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(1, 0, 0, 0));
        verify(notificationRepository).saveAndFlush(any(Notification.class));
    }

    @Test
    void itDoesNotReserveWhenTheCandidateItselfComesWithACompletedTreatment() {
        Dose dose = dose("token-1", "Tomar");
        dose.getReminder().getTreatment().setCompleted(true);
        stubCandidates(dose);
        stubReread(dose);

        DosePushService.PushRunResult result = defaultService().sendDuePushes();

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(0, 0, 0, 0));
        verify(notificationRepository, never()).saveAndFlush(any());
        verifyNoInteractions(pushSender);
    }

    @Test
    void itSendsToTheTokenRereadInsideTheReservationAndClearsThatSameTokenOnInvalidToken() {
        Dose snapshot = dose("token-viejo", "Tomar");
        Dose reread = copyOf(snapshot);
        User rereadOwner = reread.getReminder().getTreatment().getUser();
        rereadOwner.setId(UUID.randomUUID());
        rereadOwner.setFcmToken("  token-nuevo ");
        stubCandidates(snapshot);
        stubReread(reread);
        stubSaveAssignsIds();
        when(pushSender.send(any())).thenReturn(PushResult.INVALID_TOKEN);

        DosePushService.PushRunResult result = defaultService().sendDuePushes();

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(0, 1, 0, 0));
        ArgumentCaptor<PushMessage> message = ArgumentCaptor.forClass(PushMessage.class);
        verify(pushSender).send(message.capture());
        assertThat(message.getValue().token()).isEqualTo("token-nuevo");
        verify(userRepository).clearFcmTokenIfEquals(rereadOwner.getId(), "token-nuevo", NOW);
    }

    @Test
    void aNullBlankOrTooLongReminderMessageIsStoredAsTheGenericTextOrCutTo255() {
        Dose withoutMessage = dose("token-1", null);
        Dose blank = dose("token-2", "   ");
        Dose tooLong = dose("token-3", "a".repeat(300));
        // Un par suplente justo en el límite no se parte
        Dose surrogateAtTheLimit = dose("token-4", "a".repeat(254) + "😀");
        stubCandidates(withoutMessage, blank, tooLong, surrogateAtTheLimit);
        stubReread(withoutMessage);
        stubReread(blank);
        stubReread(tooLong);
        stubReread(surrogateAtTheLimit);
        stubSaveAssignsIds();
        when(pushSender.send(any())).thenReturn(PushResult.SENT);

        defaultService().sendDuePushes();

        ArgumentCaptor<Notification> saved = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository, times(4)).saveAndFlush(saved.capture());
        assertThat(saved.getAllValues()).extracting(Notification::getMessage).containsExactly(
                "Tenés una toma pendiente", "Tenés una toma pendiente", "a".repeat(255), "a".repeat(254));
        ArgumentCaptor<PushMessage> messages = ArgumentCaptor.forClass(PushMessage.class);
        verify(pushSender, times(4)).send(messages.capture());
        assertThat(messages.getAllValues()).extracting(PushMessage::body).containsOnly("Tenés una toma pendiente");
    }

    @Test
    void pushMessageToStringDoesNotExposeTheTokenNorTheText() {
        PushMessage message = new PushMessage("token-secreto", "titulo-secreto", "cuerpo-secreto",
                Map.of("clave", "dato-secreto"), Duration.ofMinutes(5));

        assertThat(message.toString()).doesNotContain("token-secreto", "titulo-secreto", "cuerpo-secreto",
                "dato-secreto").contains("PT5M");
    }

    @Test
    void aFailureReleasingTheReservationIsNotPropagatedAndTheCycleContinues() {
        Dose first = dose("token-1", "Primera");
        Dose second = dose("token-2", "Segunda");
        stubCandidates(first, second);
        stubReread(first);
        stubReread(second);
        stubSaveAssignsIds();
        when(pushSender.send(any())).thenReturn(PushResult.TRANSIENT_ERROR, PushResult.SENT);
        doThrow(new IllegalStateException("detalle que no debe loguearse"))
                .when(notificationRepository).deleteById(any());

        DosePushService.PushRunResult result = defaultService().sendDuePushes();

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(1, 0, 1, 0));
    }

    @Test
    void aFailureClearingTheInvalidTokenDoesNotStopTheNextDose() {
        Dose first = dose("token-1", "Primera");
        Dose second = dose("token-2", "Segunda");
        stubCandidates(first, second);
        stubReread(first);
        stubReread(second);
        stubSaveAssignsIds();
        when(pushSender.send(any())).thenReturn(PushResult.INVALID_TOKEN, PushResult.SENT);
        when(userRepository.clearFcmTokenIfEquals(any(), any(), any()))
                .thenThrow(new IllegalStateException("detalle que no debe loguearse"));

        DosePushService.PushRunResult result = defaultService().sendDuePushes();

        // La primera falló después de liberar la reserva y no suma; la segunda se envía
        assertThat(result).isEqualTo(new DosePushService.PushRunResult(1, 0, 0, 0));
        verify(notificationRepository, times(1)).deleteById(any());
    }

    @Test
    void aSenderThatReturnsNullIsTreatedAsATransientErrorAndReleasesTheReservation() {
        Dose dose = dose("token-1", "Tomar");
        stubCandidates(dose);
        stubReread(dose);
        stubSaveAssignsIds();
        when(pushSender.send(any())).thenReturn(null);

        DosePushService.PushRunResult result = defaultService().sendDuePushes();

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(0, 0, 1, 0));
        verify(notificationRepository).deleteById(any());
        verify(userRepository, never()).clearFcmTokenIfEquals(any(), any(), any());
    }

    // El "ahora" de la reserva (ttl) y del rechazo del token es el del momento,
    // no el del inicio del ciclo
    @Test
    void ttlAndTokenClearingUseTheCurrentTimeAndNotTheCycleStart() {
        MutableClock clock = new MutableClock();
        Dose first = doseAt("token-1", "Primera", NOW.minusMinutes(20));
        Dose second = doseAt("token-2", "Segunda", NOW.minusMinutes(20));
        stubCandidates(first, second);
        stubReread(first);
        stubReread(second);
        stubSaveAssignsIds();
        // El envío de la primera toma tarda 20 segundos (bajo el tope) y su token
        // es rechazado; la segunda se envía
        when(pushSender.send(any())).thenAnswer(invocation -> {
            clock.advance(Duration.ofSeconds(20));
            return PushResult.INVALID_TOKEN;
        }).thenReturn(PushResult.SENT);

        DosePushService.PushRunResult result = serviceWith(clock).sendDuePushes();

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(1, 1, 0, 0));
        // La consulta de candidatas sigue usando el "ahora" de inicio del ciclo
        verify(doseRepository).findPushCandidates(NOW.minusMinutes(45), NOW.minusMinutes(15),
                Dose.DoseStatus.PENDING, User.Role.PATIENT, FIRST_PAGE);
        // La pasada 2 usa la misma ventana aunque el reloj ya haya avanzado
        verify(doseRepository).findCaregiverPushCandidates(NOW.minusMinutes(45), NOW.minusMinutes(15),
                Dose.DoseStatus.PENDING, User.Role.PATIENT, User.Role.CAREGIVER, FIRST_PAGE);
        ArgumentCaptor<PushMessage> messages = ArgumentCaptor.forClass(PushMessage.class);
        verify(pushSender, times(2)).send(messages.capture());
        // scheduledAt + 120 min - ahora: 100 min al inicio, 99 min 40 s tras los 20 s
        assertThat(messages.getAllValues()).extracting(PushMessage::ttl)
                .containsExactly(Duration.ofMinutes(100), Duration.ofMinutes(99).plusSeconds(40));
        // El rechazo ocurrió 20 segundos después del inicio del ciclo
        verify(userRepository).clearFcmTokenIfEquals(first.getReminder().getTreatment().getUser().getId(),
                "token-1", NOW.plusSeconds(20));
    }

    @Test
    void theCycleStopsBetweenDosesOnceTheTimeCapIsReachedAndWarnsWithNumbersOnly() {
        MutableClock clock = new MutableClock();
        Dose first = dose("token-secreto-1", "Texto secreto 1");
        Dose second = dose("token-secreto-2", "Texto secreto 2");
        stubCandidates(first, second);
        stubReread(first);
        stubSaveAssignsIds();
        // El envío en curso no se interrumpe; tarda más que el tope de 45 segundos
        when(pushSender.send(any())).thenAnswer(invocation -> {
            clock.advance(Duration.ofSeconds(46));
            return PushResult.SENT;
        });
        Logger logger = (Logger) org.slf4j.LoggerFactory.getLogger(DosePushService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        DosePushService.PushRunResult result;
        try {
            result = serviceWith(clock).sendDuePushes();
        } finally {
            logger.detachAppender(appender);
        }

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(1, 0, 0, 0));
        verify(pushSender, times(1)).send(any());
        // No se reservó nada para la segunda toma: ni se la releyó
        verify(notificationRepository, times(1)).saveAndFlush(any());
        verify(doseRepository, never()).findByIdAndDeletedAtIsNull(second.getId());
        // El tope cumplido en la pasada 1 tampoco deja consultar la pasada 2
        verifyCaregiverQueriesNeverRun();
        assertThat(appender.list).filteredOn(event -> event.getLevel() == Level.WARN).hasSize(1)
                .allSatisfy(event -> {
                    assertThat(event.getFormattedMessage()).isEqualTo(
                            "Ciclo de push cortado por tope de tiempo: 1 tomas procesadas, 1 sin procesar");
                    assertThat(event.getFormattedMessage()).doesNotContain("secreto");
                });
    }

    @Test
    void anErrorFromTheSenderReleasesTheReservationIsRethrownAndTheNextCycleRetries() {
        Dose dose = dose("token-1", "Tomar");
        stubCandidates(dose);
        stubReread(dose);
        stubSaveAssignsIds();
        NoClassDefFoundError error = new NoClassDefFoundError("clase-que-falta");
        when(pushSender.send(any())).thenThrow(error).thenReturn(PushResult.SENT);
        DosePushService service = defaultService();

        assertThatThrownBy(service::sendDuePushes).isSameAs(error);

        ArgumentCaptor<Notification> saved = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).saveAndFlush(saved.capture());
        verify(notificationRepository).deleteById(saved.getValue().getId());
        verify(userRepository, never()).clearFcmTokenIfEquals(any(), any(), any());

        // El ciclo siguiente puede reintentar la toma: no quedó reserva
        DosePushService.PushRunResult retry = service.sendDuePushes();

        assertThat(retry).isEqualTo(new DosePushService.PushRunResult(1, 0, 0, 0));
        verify(notificationRepository, times(2)).saveAndFlush(any());
    }

    @Test
    void withAllowedUserIdsItUsesTheQueryRestrictedToThoseUsers() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();

        service(15, 30, " " + a + " , " + b + ",", 120).sendDuePushes();

        verify(doseRepository).findPushCandidatesForUsers(NOW.minusMinutes(45), NOW.minusMinutes(15),
                Dose.DoseStatus.PENDING, Set.of(a, b), User.Role.PATIENT, FIRST_PAGE);
        verify(doseRepository, never()).findPushCandidates(any(), any(), any(), any(), any());
        verify(doseRepository).findCaregiverPushCandidatesForUsers(NOW.minusMinutes(45), NOW.minusMinutes(15),
                Dose.DoseStatus.PENDING, Set.of(a, b), User.Role.PATIENT, User.Role.CAREGIVER, FIRST_PAGE);
        verify(doseRepository, never()).findCaregiverPushCandidates(any(), any(), any(), any(), any(), any());
    }

    @Test
    void withoutAllowedUserIdsItUsesTheUnrestrictedQuery() {
        defaultService().sendDuePushes();

        verify(doseRepository).findPushCandidates(any(), any(), any(), any(), any());
        verify(doseRepository, never()).findPushCandidatesForUsers(any(), any(), any(), any(), any(), any());
        verify(doseRepository).findCaregiverPushCandidates(any(), any(), any(), any(), any(), any());
        verify(doseRepository, never())
                .findCaregiverPushCandidatesForUsers(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void aNegativeDelayIsRejected() {
        assertThatThrownBy(() -> service(-1, 30, "", 120))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("medtracker.push.delay-minutes");
    }

    @Test
    void aDelayNotLowerThanTheSkipWindowIsRejected() {
        assertThatThrownBy(() -> service(120, 30, "", 120))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("medtracker.push.delay-minutes")
                .hasMessageContaining("medtracker.dose.skip-after-minutes");
    }

    @Test
    void aCatchUpWindowBelowOneIsRejected() {
        assertThatThrownBy(() -> service(15, 0, "", 120))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("medtracker.push.catch-up-minutes");
    }

    @Test
    void anInvalidAllowedUserIdIsRejectedWithoutEchoingTheValue() {
        assertThatThrownBy(() -> service(15, 30, "valor-secreto-no-uuid", 120))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("medtracker.push.allowed-user-ids")
                .hasMessageNotContaining("valor-secreto-no-uuid");
    }

    // ---- Avisos a tutores (pasada 2) ----

    @Test
    void aCaregiverGetsTheirOwnPushAndNotificationBesidesThePatient() {
        Dose dose = dose("token-paciente", "Texto privado del recordatorio");
        patientOf(dose).setName("Ana Pérez");
        User tutor = caregiver("  token-tutor  ");
        stubCandidates(dose);
        stubReread(dose);
        stubPairs(pair(dose, tutor));
        stubLink(tutor, dose);
        stubSaveAssignsIds();
        when(pushSender.send(any())).thenReturn(PushResult.SENT);

        DosePushService.PushRunResult result = defaultService().sendDuePushes();

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(2, 0, 0, 0));
        List<PushMessage> messages = sentMessages(2);
        PushMessage toPatient = messages.get(0);
        assertThat(toPatient.token()).isEqualTo("token-paciente");
        assertThat(toPatient.title()).isEqualTo("Recordatorio de medicación");
        assertThat(toPatient.body()).isEqualTo("Tenés una toma pendiente");
        assertThat(toPatient.data())
                .isEqualTo(Map.of("type", "DOSE_REMINDER", "doseId", dose.getId().toString()));
        PushMessage toTutor = messages.get(1);
        assertThat(toTutor.token()).isEqualTo("token-tutor");
        assertThat(toTutor.title()).isEqualTo("Aviso de medicación");
        assertThat(toTutor.body()).isEqualTo("A Ana Pérez le falta una toma");
        assertThat(toTutor.data()).isEqualTo(Map.of("type", "DOSE_REMINDER_CAREGIVER",
                "doseId", dose.getId().toString(), "patientId", patientOf(dose).getId().toString()));
        assertThat(toTutor.ttl()).isEqualTo(Duration.ofMinutes(100));
        assertThat(toTutor.title() + toTutor.body() + toTutor.data()).doesNotContain("Texto privado");

        List<Notification> saved = savedNotifications(2);
        assertThat(saved.get(0).getUser()).isSameAs(patientOf(dose));
        assertThat(saved.get(0).getMessage()).isEqualTo("Texto privado del recordatorio");
        assertThat(saved.get(1).getUser()).isSameAs(tutor);
        assertThat(saved.get(1).getDose()).isSameAs(dose);
        assertThat(saved.get(1).getReminder()).isSameAs(dose.getReminder());
        assertThat(saved.get(1).getMessage()).isEqualTo(toTutor.body());
        verify(notificationRepository, never()).deleteById(any());
    }

    @Test
    void eachOfSeveralCaregiversGetsTheirOwnReservationAndPush() {
        Dose dose = dose(null, "Tomar");
        User first = caregiver("token-tutor-1");
        User second = caregiver("token-tutor-2");
        stubReread(dose);
        stubPairs(pair(dose, first), pair(dose, second));
        stubLink(first, dose);
        stubLink(second, dose);
        stubSaveAssignsIds();
        when(pushSender.send(any())).thenReturn(PushResult.SENT);

        DosePushService.PushRunResult result = defaultService().sendDuePushes();

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(2, 0, 0, 0));
        assertThat(savedNotifications(2)).extracting(Notification::getUser).containsExactly(first, second);
        assertThat(sentMessages(2)).extracting(PushMessage::token)
                .containsExactly("token-tutor-1", "token-tutor-2");
        verify(notificationRepository).existsByDoseIdAndUserId(dose.getId(), first.getId());
        verify(notificationRepository).existsByDoseIdAndUserId(dose.getId(), second.getId());
    }

    @Test
    void aPatientWithoutTokenDoesNotPreventTheCaregiverPush() {
        Dose dose = dose("   ", "Tomar");
        User tutor = caregiver("token-tutor");
        stubCandidates(dose);
        stubReread(dose);
        stubPairs(pair(dose, tutor));
        stubLink(tutor, dose);
        stubSaveAssignsIds();
        when(pushSender.send(any())).thenReturn(PushResult.SENT);

        DosePushService.PushRunResult result = defaultService().sendDuePushes();

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(1, 0, 0, 0));
        assertThat(sentMessages(1)).extracting(PushMessage::token).containsExactly("token-tutor");
        assertThat(savedNotifications(1)).extracting(Notification::getUser).containsExactly(tutor);
    }

    @Test
    void aCaregiverWithoutTokenOnRereadIsNeitherReservedNorSent() {
        Dose dose = dose("token-paciente", "Tomar");
        User blank = caregiver("   ");
        User missing = caregiver(null);
        stubReread(dose);
        stubPairs(pair(dose, blank), pair(dose, missing));
        stubLink(blank, dose);
        stubLink(missing, dose);

        DosePushService.PushRunResult result = runWithoutFailureLogs(defaultService());

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(0, 0, 0, 0));
        verifyNoInteractions(notificationRepository, pushSender);
    }

    @Test
    void aMissingOrDeletedLinkOrAnIneligibleCaregiverIsNeitherReservedNorSent() {
        Dose dose = dose("token-paciente", "Tomar");
        User unlinked = caregiver("token-1");
        User linkDeleted = caregiver("token-2");
        User deleted = caregiver("token-3");
        User noLongerCaregiver = caregiver("token-4");
        deleted.setDeletedAt(NOW.minusMinutes(1));
        noLongerCaregiver.setRole(User.Role.PATIENT);
        stubReread(dose);
        stubPairs(pair(dose, unlinked), pair(dose, linkDeleted), pair(dose, deleted),
                pair(dose, noLongerCaregiver));
        when(caregiverLinkRepository.findById(new CaregiverLinkId(unlinked.getId(), patientOf(dose).getId())))
                .thenReturn(Optional.empty());
        stubLink(linkDeleted, dose).setDeletedAt(NOW.minusMinutes(1));
        stubLink(deleted, dose);
        stubLink(noLongerCaregiver, dose);

        DosePushService.PushRunResult result = runWithoutFailureLogs(defaultService());

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(0, 0, 0, 0));
        verify(caregiverLinkRepository, times(4)).findById(any());
        verifyNoInteractions(notificationRepository, pushSender);
    }

    @Test
    void aDoctorRecipientWithAnActiveLinkIsNeitherReservedNorSent() {
        Dose dose = dose("token-paciente", "Tomar");
        User doctor = caregiver("token-medico");
        doctor.setRole(User.Role.DOCTOR);
        stubReread(dose);
        stubPairs(pair(dose, doctor));
        stubLink(doctor, dose);

        DosePushService.PushRunResult result = runWithoutFailureLogs(defaultService());

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(0, 0, 0, 0));
        verify(caregiverLinkRepository).findById(new CaregiverLinkId(doctor.getId(), patientOf(dose).getId()));
        verifyNoInteractions(notificationRepository, pushSender);
    }

    @Test
    void aDoseOrPatientNoLongerEligibleOnRereadIsNeitherReservedNorSentToTheCaregiver() {
        List<Consumer<Dose>> changes = List.of(
                dose -> dose.setStatus(Dose.DoseStatus.CONFIRMED),
                dose -> dose.getReminder().setActive(false),
                dose -> dose.getReminder().setDeletedAt(NOW.minusMinutes(1)),
                dose -> dose.getReminder().getTreatment().setCompleted(true),
                dose -> dose.getReminder().getTreatment().setDeletedAt(NOW.minusMinutes(1)),
                dose -> patientOf(dose).setDeletedAt(NOW.minusMinutes(1)),
                dose -> patientOf(dose).setRole(User.Role.DOCTOR));
        User tutor = caregiver("token-tutor");
        Pair[] pairs = new Pair[changes.size() + 1];
        for (int i = 0; i < changes.size(); i++) {
            Dose snapshot = dose("token-" + i, "Tomar");
            Dose reread = copyOf(snapshot);
            changes.get(i).accept(reread);
            stubReread(reread);
            pairs[i] = pair(snapshot, tutor);
        }
        // Y una toma que ya no existe (o fue eliminada)
        Dose gone = dose("token-x", "Tomar");
        when(doseRepository.findByIdAndDeletedAtIsNull(gone.getId())).thenReturn(Optional.empty());
        pairs[changes.size()] = pair(gone, tutor);
        stubPairs(pairs);

        DosePushService.PushRunResult result = runWithoutFailureLogs(defaultService());

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(0, 0, 0, 0));
        verify(doseRepository, times(pairs.length)).findByIdAndDeletedAtIsNull(any());
        verifyNoInteractions(caregiverLinkRepository, notificationRepository, pushSender);
    }

    @Test
    void aCaregiverPushWithZeroOrNegativeTtlIsNeitherReservedNorSent() {
        Dose exact = doseAt("token-1", "Tomar", NOW.minusMinutes(120));
        Dose past = doseAt("token-2", "Tomar", NOW.minusMinutes(130));
        User tutor = caregiver("token-tutor");
        stubReread(exact);
        stubReread(past);
        stubPairs(pair(exact, tutor), pair(past, tutor));
        stubLink(tutor, exact);
        stubLink(tutor, past);

        DosePushService.PushRunResult result = runWithoutFailureLogs(defaultService());

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(0, 0, 0, 0));
        verifyNoInteractions(notificationRepository, pushSender);
    }

    @Test
    void aTransientErrorForOneCaregiverReleasesOnlyTheirReservation() {
        Dose dose = dose("token-paciente", "Tomar");
        User first = caregiver("token-tutor-1");
        User second = caregiver("token-tutor-2");
        User third = caregiver("token-tutor-3");
        stubCandidates(dose);
        stubReread(dose);
        stubPairs(pair(dose, first), pair(dose, second), pair(dose, third));
        stubLink(first, dose);
        stubLink(second, dose);
        stubLink(third, dose);
        stubSaveAssignsIds();
        // Paciente, tutor 1 (falla), tutor 2, tutor 3
        when(pushSender.send(any())).thenReturn(PushResult.SENT, PushResult.TRANSIENT_ERROR,
                PushResult.SENT, PushResult.SENT);

        DosePushService.PushRunResult result = defaultService().sendDuePushes();

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(3, 0, 1, 0));
        List<Notification> saved = savedNotifications(4);
        assertThat(saved.get(1).getUser()).isSameAs(first);
        verify(notificationRepository).deleteById(saved.get(1).getId());
        verify(notificationRepository, times(1)).deleteById(any());
        verify(userRepository, never()).clearFcmTokenIfEquals(any(), any(), any());
    }

    @Test
    void anUnexpectedExceptionInOneCaregiverPairDoesNotStopTheOthers() {
        Dose dose = dose(null, "Tomar");
        User failing = caregiver("token-tutor-1");
        User ok = caregiver("token-tutor-2");
        stubReread(dose);
        stubPairs(pair(dose, failing), pair(dose, ok));
        when(caregiverLinkRepository.findById(new CaregiverLinkId(failing.getId(), patientOf(dose).getId())))
                .thenThrow(new IllegalStateException("base caida"));
        stubLink(ok, dose);
        stubSaveAssignsIds();
        when(pushSender.send(any())).thenReturn(PushResult.SENT);

        DosePushService.PushRunResult result = defaultService().sendDuePushes();

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(1, 0, 0, 0));
        assertThat(sentMessages(1)).extracting(PushMessage::token).containsExactly("token-tutor-2");
    }

    @Test
    void anInvalidCaregiverTokenClearsOnlyTheCaregiversTokenAndReleasesOnlyTheirReservation() {
        Dose dose = dose("token-paciente", "Tomar");
        User tutor = caregiver("  token-tutor ");
        stubCandidates(dose);
        stubReread(dose);
        stubPairs(pair(dose, tutor));
        stubLink(tutor, dose);
        stubSaveAssignsIds();
        when(pushSender.send(any())).thenReturn(PushResult.SENT, PushResult.INVALID_TOKEN);

        DosePushService.PushRunResult result = defaultService().sendDuePushes();

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(1, 1, 0, 0));
        verify(userRepository).clearFcmTokenIfEquals(tutor.getId(), "token-tutor", NOW);
        // Es la única limpieza: nunca con el id ni el token del paciente
        verify(userRepository, times(1)).clearFcmTokenIfEquals(any(), any(), any());
        List<Notification> saved = savedNotifications(2);
        verify(notificationRepository).deleteById(saved.get(1).getId());
        verify(notificationRepository, times(1)).deleteById(any());
    }

    @Test
    void anIntegrityViolationForAnExistingCaregiverNotificationCountsAsAlreadyClaimed() {
        Dose dose = dose(null, "Tomar");
        User tutor = caregiver("token-tutor");
        stubReread(dose);
        stubPairs(pair(dose, tutor));
        stubLink(tutor, dose);
        when(notificationRepository.existsByDoseIdAndUserId(dose.getId(), tutor.getId())).thenReturn(false, true);
        when(notificationRepository.saveAndFlush(any(Notification.class)))
                .thenThrow(new DataIntegrityViolationException("duplicado"));

        DosePushService.PushRunResult result = defaultService().sendDuePushes();

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(0, 0, 0, 1));
        verifyNoInteractions(pushSender);
        verify(notificationRepository, never()).deleteById(any());
    }

    @Test
    void anUnrelatedIntegrityViolationForACaregiverIsRethrownAndTheOthersAreProcessed() {
        Dose dose = dose(null, "Tomar");
        User failing = caregiver("token-tutor-1");
        User ok = caregiver("token-tutor-2");
        stubReread(dose);
        stubPairs(pair(dose, failing), pair(dose, ok));
        stubLink(failing, dose);
        stubLink(ok, dose);
        // existsByDoseIdAndUserId devuelve false: la violación fue por otra restricción
        when(notificationRepository.saveAndFlush(any(Notification.class)))
                .thenThrow(new DataIntegrityViolationException("otra restriccion"))
                .thenAnswer(invocation -> {
                    Notification notification = invocation.getArgument(0);
                    notification.setId(UUID.randomUUID());
                    return notification;
                });
        when(pushSender.send(any())).thenReturn(PushResult.SENT);
        DosePushService service = defaultService();
        DosePushService.PushRunResult[] result = new DosePushService.PushRunResult[1];

        List<ILoggingEvent> logs = logsOf(() -> result[0] = service.sendDuePushes());

        assertThat(result[0]).isEqualTo(new DosePushService.PushRunResult(1, 0, 0, 0));
        assertThat(sentMessages(1)).extracting(PushMessage::token).containsExactly("token-tutor-2");
        // La excepción relanzada llega al registro de error del ciclo
        assertThat(logs).filteredOn(event -> event.getLevel() == Level.ERROR)
                .extracting(ILoggingEvent::getFormattedMessage)
                .containsExactly("Falló el push a un cuidador de la toma " + dose.getId()
                        + " (DataIntegrityViolationException)");
    }

    @Test
    void aFailureInTheCaregiverQueryKeepsThePatientCounts() {
        Dose first = dose("token-1", "Primera");
        Dose second = dose("token-2", "Segunda");
        stubCandidates(first, second);
        stubReread(first);
        stubReread(second);
        stubSaveAssignsIds();
        when(pushSender.send(any())).thenReturn(PushResult.SENT, PushResult.TRANSIENT_ERROR);
        when(doseRepository.findCaregiverPushCandidates(any(), any(), any(), any(), any(), any()))
                .thenThrow(new IllegalStateException("base caida"));

        DosePushService.PushRunResult result = defaultService().sendDuePushes();

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(1, 0, 1, 0));
        verifyNoInteractions(caregiverLinkRepository);
    }

    @Test
    void theCaregiverQueryIsSkippedWhenTheTimeCapIsReachedRightAfterThePatients() {
        MutableClock clock = new MutableClock();
        Dose dose = dose("token-1", "Tomar");
        stubCandidates(dose);
        stubReread(dose);
        stubSaveAssignsIds();
        when(pushSender.send(any())).thenAnswer(invocation -> {
            clock.advance(Duration.ofSeconds(46));
            return PushResult.SENT;
        });
        DosePushService service = serviceWith(clock);
        DosePushService.PushRunResult[] result = new DosePushService.PushRunResult[1];

        List<ILoggingEvent> logs = logsOf(() -> result[0] = service.sendDuePushes());

        assertThat(result[0]).isEqualTo(new DosePushService.PushRunResult(1, 0, 0, 0));
        verifyCaregiverQueriesNeverRun();
        assertThat(logs).filteredOn(event -> event.getLevel() == Level.WARN)
                .extracting(ILoggingEvent::getFormattedMessage)
                .containsExactly("Ciclo de push cortado por tope de tiempo antes de los avisos a cuidadores");
    }

    @Test
    void theTimeCapDuringTheCaregiverPassLeavesTheRemainingPairsUnreserved() {
        MutableClock clock = new MutableClock();
        Dose first = dose(null, "Texto secreto 1");
        Dose second = dose(null, "Texto secreto 2");
        User tutor = caregiver("token-secreto-tutor");
        stubReread(first);
        stubPairs(pair(first, tutor), pair(second, tutor));
        stubLink(tutor, first);
        stubSaveAssignsIds();
        when(pushSender.send(any())).thenAnswer(invocation -> {
            clock.advance(Duration.ofSeconds(46));
            return PushResult.SENT;
        });
        DosePushService service = serviceWith(clock);
        DosePushService.PushRunResult[] result = new DosePushService.PushRunResult[1];

        List<ILoggingEvent> logs = logsOf(() -> result[0] = service.sendDuePushes());

        assertThat(result[0]).isEqualTo(new DosePushService.PushRunResult(1, 0, 0, 0));
        verify(pushSender, times(1)).send(any());
        verify(notificationRepository, times(1)).saveAndFlush(any());
        verify(doseRepository, never()).findByIdAndDeletedAtIsNull(second.getId());
        assertThat(logs).filteredOn(event -> event.getLevel() == Level.WARN)
                .extracting(ILoggingEvent::getFormattedMessage)
                .containsExactly("Ciclo de push cortado por tope de tiempo: 1 avisos a cuidadores procesados, "
                        + "1 sin procesar");
    }

    @Test
    void thePatientNameIsSanitizedInTheCaregiverMessage() {
        String unnamed = "una persona que cuidás";
        // Los caracteres invisibles se arman por código para que no queden
        // escritos tal cual en el fuente
        String zeroWidthSpace = Character.toString(0x200B);
        String rightToLeftOverride = Character.toString(0x202E);
        String lineSeparator = Character.toString(0x2028);
        String paragraphSeparator = Character.toString(0x2029);
        String noBreakSpace = Character.toString(0x00A0);
        // Nombre original -> nombre esperado en el mensaje
        List<String[]> cases = Arrays.asList(
                // Control: tabulación y salto de línea quedan como un solo espacio
                new String[]{"Ana\t\nMaría", "Ana María"},
                // Formato: ancho cero y cambio de dirección
                new String[]{"An" + zeroWidthSpace + "a" + rightToLeftOverride, "Ana"},
                // Separadores de línea y de párrafo
                new String[]{"An" + lineSeparator + "a" + paragraphSeparator, "Ana"},
                // Espacio no separable y espacios repetidos
                new String[]{"Ana" + noBreakSpace + "Pérez", "Ana Pérez"},
                new String[]{"  Ana " + noBreakSpace + "  Pérez  ", "Ana Pérez"},
                // Más de 60 caracteres; el par suplente del límite no se parte
                new String[]{"a".repeat(80), "a".repeat(60)},
                new String[]{"a".repeat(59) + "😀cola", "a".repeat(59)},
                new String[]{"a".repeat(58) + "😀cola", "a".repeat(58) + "😀"},
                // Vacío, solo espacios o sin nombre
                new String[]{"", unnamed},
                new String[]{" " + noBreakSpace + " ", unnamed},
                new String[]{null, unnamed});
        User tutor = caregiver("token-tutor");
        Pair[] pairs = new Pair[cases.size()];
        for (int i = 0; i < cases.size(); i++) {
            Dose dose = dose(null, "Tomar");
            patientOf(dose).setName(cases.get(i)[0]);
            stubReread(dose);
            stubLink(tutor, dose);
            pairs[i] = pair(dose, tutor);
        }
        stubPairs(pairs);
        stubSaveAssignsIds();
        when(pushSender.send(any())).thenReturn(PushResult.SENT);

        defaultService().sendDuePushes();

        String[] expected = cases.stream().map(c -> "A " + c[1] + " le falta una toma").toArray(String[]::new);
        assertThat(sentMessages(cases.size())).extracting(PushMessage::body).containsExactly(expected);
        assertThat(savedNotifications(cases.size())).extracting(Notification::getMessage).containsExactly(expected);
    }

    @Test
    void aPatientNameWithoutLettersOrDigitsUsesTheAlternativeText() {
        // Vacío, solo espacios, solo controles, relleno hangul (U+3164), braille
        // en blanco (U+2800) y solo signos
        List<String> names = List.of("", "   ", "\t\n", Character.toString(0x3164).repeat(3),
                Character.toString(0x2800).repeat(3), "...!?-_");
        User tutor = caregiver("token-tutor");
        Pair[] pairs = new Pair[names.size()];
        for (int i = 0; i < names.size(); i++) {
            Dose dose = dose(null, "Tomar");
            patientOf(dose).setName(names.get(i));
            stubReread(dose);
            stubLink(tutor, dose);
            pairs[i] = pair(dose, tutor);
        }
        stubPairs(pairs);
        stubSaveAssignsIds();
        when(pushSender.send(any())).thenReturn(PushResult.SENT);

        defaultService().sendDuePushes();

        String expected = "A una persona que cuidás le falta una toma";
        assertThat(sentMessages(names.size())).extracting(PushMessage::body).containsOnly(expected);
        assertThat(savedNotifications(names.size())).extracting(Notification::getMessage).containsOnly(expected);
    }

    @Test
    void theCaregiverPassNotifiesWhenThePatientPassReturnsNoDoses() {
        // La pasada 1 queda vacía (consulta sin stub; no se simula ninguna
        // notification del paciente) y la pasada 2 avisa al tutor del par
        // El filtro por destinatario de la consulta se verifica en el hot-test, no acá
        Dose dose = dose("token-paciente", "Tomar");
        User tutor = caregiver("token-tutor");
        stubReread(dose);
        stubPairs(pair(dose, tutor));
        stubLink(tutor, dose);
        stubSaveAssignsIds();
        when(pushSender.send(any())).thenReturn(PushResult.SENT);

        DosePushService.PushRunResult result = defaultService().sendDuePushes();

        assertThat(result).isEqualTo(new DosePushService.PushRunResult(1, 0, 0, 0));
        assertThat(sentMessages(1)).extracting(PushMessage::token).containsExactly("token-tutor");
        assertThat(savedNotifications(1)).extracting(Notification::getUser).containsExactly(tutor);
        verify(notificationRepository, never()).existsByDoseIdAndUserId(dose.getId(), patientOf(dose).getId());
    }
}
