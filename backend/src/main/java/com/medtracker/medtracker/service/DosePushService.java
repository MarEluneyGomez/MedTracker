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
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

// Push de recordatorio de toma (RF-06, CU-05). Una toma PENDING es elegible
// cuando pasó su hora más la demora configurada (scheduledAt + delay) y todavía
// está dentro de la ventana de recuperación. Se avisa al paciente dueño del
// tratamiento y a sus cuidadores con vínculo activo, en dos pasadas por ciclo
// (primero los pacientes). Por cada destinatario: (1) una transacción corta
// relee todo de la base, verifica que siga vigente y reserva una Notification
// ((dose_id, user_id) es único, así no se duplica), (2) fuera de toda
// transacción se llama al PushSender, con el token releído en la reserva y no el
// de la consulta de candidatos, (3) según el resultado se conserva o se libera la
// reserva. El service no es transaccional como un todo: no se mantiene una
// transacción abierta durante la llamada de red. Nunca se loguean tokens, textos
// ni ids de usuario.
@Slf4j
@Service
public class DosePushService {

    // Máximo por ciclo y por pasada: tomas en la de pacientes, pares
    // toma-cuidador en la de cuidadores
    private static final int BATCH_SIZE = 200;
    // Tope de duración de un ciclo, común a las dos pasadas. Se chequea antes de
    // cada envío (nunca se interrumpe uno en curso): los que no se alcanzan quedan
    // para el ciclo siguiente, sin reserva alguna.
    private static final Duration MAX_CYCLE_DURATION = Duration.ofSeconds(45);
    private static final String TITLE = "Recordatorio de medicación";
    // El push no lleva el texto del recordatorio: puede ser un dato de salud y
    // se vería en la pantalla bloqueada. El texto completo queda en la
    // notification del paciente, que solo ve él dentro de la app.
    private static final String BODY = "Tenés una toma pendiente";
    // Aviso al cuidador: nombra al paciente, nunca el texto del recordatorio ni
    // el medicamento
    private static final String CAREGIVER_TITLE = "Aviso de medicación";
    private static final String UNNAMED_PATIENT = "una persona que cuidás";
    private static final int MAX_PATIENT_NAME_LENGTH = 60;
    // Largo de notification.message (VARCHAR(255))
    private static final int MAX_MESSAGE_LENGTH = 255;

    private final DoseRepository doseRepository;
    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final CaregiverLinkRepository caregiverLinkRepository;
    private final PushSender pushSender;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;
    private final long delayMinutes;
    private final long catchUpMinutes;
    private final Set<UUID> allowedUserIds;
    private final long skipAfterMinutes;

    public DosePushService(DoseRepository doseRepository, NotificationRepository notificationRepository,
                           UserRepository userRepository, CaregiverLinkRepository caregiverLinkRepository,
                           PushSender pushSender, Clock clock,
                           PlatformTransactionManager transactionManager,
                           @Value("${medtracker.push.delay-minutes}") long delayMinutes,
                           @Value("${medtracker.push.catch-up-minutes}") long catchUpMinutes,
                           @Value("${medtracker.push.allowed-user-ids:}") String allowedUserIds,
                           @Value("${medtracker.dose.skip-after-minutes}") long skipAfterMinutes) {
        if (delayMinutes < 0) {
            throw new IllegalStateException(
                    "medtracker.push.delay-minutes no puede ser negativo, pero es " + delayMinutes);
        }
        if (catchUpMinutes < 1) {
            throw new IllegalStateException(
                    "medtracker.push.catch-up-minutes debe ser al menos 1 (minutos), pero es " + catchUpMinutes);
        }
        if (delayMinutes >= skipAfterMinutes) {
            throw new IllegalStateException(
                    "medtracker.push.delay-minutes (" + delayMinutes + ") debe ser menor que "
                            + "medtracker.dose.skip-after-minutes (" + skipAfterMinutes
                            + "): si no, el auto-skip omitiría la toma antes del push");
        }
        this.doseRepository = doseRepository;
        this.notificationRepository = notificationRepository;
        this.userRepository = userRepository;
        this.caregiverLinkRepository = caregiverLinkRepository;
        this.pushSender = pushSender;
        this.clock = clock;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.delayMinutes = delayMinutes;
        this.catchUpMinutes = catchUpMinutes;
        this.allowedUserIds = parseUserIds(allowedUserIds);
        this.skipAfterMinutes = skipAfterMinutes;
    }

    // Resultado de un ciclo, sumando las dos pasadas. Los destinatarios salteados
    // (toma ya no pendiente, ya con su notificación, sin token, ya sin vigencia o
    // con la vigencia agotada) no se cuentan.
    public record PushRunResult(int sent, int invalidTokens, int transientErrors, int alreadyClaimed) {
    }

    private enum Outcome { SENT, INVALID_TOKEN, TRANSIENT_ERROR, ALREADY_CLAIMED, SKIPPED }

    // Lo que devuelve la reserva: la Notification y los datos releídos de la
    // base con los que se envía (token ya recortado, destinatario, contenido y
    // vigencia del push)
    private record Reservation(Notification notification, String token, UUID recipientId, String title,
                               String body, Map<String, String> data, Duration ttl) {
    }

    // Envía el push de las tomas cuyo momento llegó. Un fallo con un destinatario
    // no corta el procesamiento de los demás.
    public PushRunResult sendDuePushes() {
        Instant cycleStart = clock.instant();
        // Solo para las consultas de candidatas: el ttl y la limpieza del token
        // toman su propio "ahora" al momento de usarse
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime to = now.minusMinutes(delayMinutes);
        LocalDateTime from = to.minusMinutes(catchUpMinutes);
        PageRequest page = PageRequest.of(0, BATCH_SIZE);
        Map<Outcome, Integer> counts = new EnumMap<>(Outcome.class);

        // Pasada 1: pacientes, que tienen prioridad
        List<Dose> candidates = allowedUserIds.isEmpty()
                ? doseRepository.findPushCandidates(from, to, Dose.DoseStatus.PENDING, User.Role.PATIENT, page)
                : doseRepository.findPushCandidatesForUsers(from, to, Dose.DoseStatus.PENDING, allowedUserIds,
                        User.Role.PATIENT, page);
        for (int i = 0; i < candidates.size(); i++) {
            if (timeIsUp(cycleStart)) {
                log.warn("Ciclo de push cortado por tope de tiempo: {} tomas procesadas, {} sin procesar",
                        i, candidates.size() - i);
                return result(counts);
            }
            Dose dose = candidates.get(i);
            try {
                counts.merge(processPatient(dose), 1, Integer::sum);
            } catch (RuntimeException e) {
                log.error("Falló el push de la toma {} ({})", dose.getId(), e.getClass().getSimpleName());
            }
        }
        if (timeIsUp(cycleStart)) {
            log.warn("Ciclo de push cortado por tope de tiempo antes de los avisos a cuidadores");
            return result(counts);
        }

        // Pasada 2: cuidadores
        List<CaregiverPushCandidate> pairs;
        try {
            pairs = allowedUserIds.isEmpty()
                    ? doseRepository.findCaregiverPushCandidates(from, to, Dose.DoseStatus.PENDING,
                            User.Role.PATIENT, User.Role.CAREGIVER, page)
                    : doseRepository.findCaregiverPushCandidatesForUsers(from, to, Dose.DoseStatus.PENDING,
                            allowedUserIds, User.Role.PATIENT, User.Role.CAREGIVER, page);
        } catch (RuntimeException e) {
            // Los conteos de la pasada de pacientes no se pierden
            log.error("Falló la consulta de avisos a cuidadores ({})", e.getClass().getSimpleName());
            return result(counts);
        }
        for (int i = 0; i < pairs.size(); i++) {
            if (timeIsUp(cycleStart)) {
                log.warn("Ciclo de push cortado por tope de tiempo: {} avisos a cuidadores procesados, "
                        + "{} sin procesar", i, pairs.size() - i);
                break;
            }
            UUID doseId = pairs.get(i).getDoseId();
            UUID caregiverId = pairs.get(i).getCaregiverId();
            try {
                counts.merge(deliver(doseId, caregiverId, () -> reserveForCaregiver(doseId, caregiverId)),
                        1, Integer::sum);
            } catch (RuntimeException e) {
                log.error("Falló el push a un cuidador de la toma {} ({})", doseId, e.getClass().getSimpleName());
            }
        }
        return result(counts);
    }

    private boolean timeIsUp(Instant cycleStart) {
        return Duration.between(cycleStart, clock.instant()).compareTo(MAX_CYCLE_DURATION) >= 0;
    }

    private static PushRunResult result(Map<Outcome, Integer> counts) {
        return new PushRunResult(counts.getOrDefault(Outcome.SENT, 0),
                counts.getOrDefault(Outcome.INVALID_TOKEN, 0),
                counts.getOrDefault(Outcome.TRANSIENT_ERROR, 0),
                counts.getOrDefault(Outcome.ALREADY_CLAIMED, 0));
    }

    private Outcome processPatient(Dose candidate) {
        // Chequeo temprano sobre lo que trajo la consulta (solo evita abrir una
        // transacción): la decisión final es la de la reserva, con datos releídos
        User owner = candidate.getReminder().getTreatment().getUser();
        if (trimmed(owner.getFcmToken()).isEmpty()) {
            return Outcome.SKIPPED;
        }
        return deliver(candidate.getId(), owner.getId(), () -> reserveForPatient(candidate.getId()));
    }

    private Outcome deliver(UUID doseId, UUID recipientId, Supplier<Reservation> reserve) {
        // (1) Reserva en una transacción corta. El DataIntegrityViolationException
        // sale de la transacción (ya revertida) y se atrapa acá afuera. Solo es
        // "ya reservada" si ese destinatario ya tiene la notificación de la toma
        // (índice único de (dose_id, user_id)); cualquier otra violación se
        // relanza para que el ciclo la registre y siga con los demás.
        Reservation reservation;
        try {
            reservation = transactionTemplate.execute(status -> reserve.get());
        } catch (DataIntegrityViolationException e) {
            if (notificationRepository.existsByDoseIdAndUserId(doseId, recipientId)) {
                return Outcome.ALREADY_CLAIMED;
            }
            throw e;
        }
        if (reservation == null) {
            return Outcome.SKIPPED;
        }

        // (2) Envío, fuera de toda transacción, al token releído en la reserva.
        // Una excepción cuenta como transitoria.
        PushResult result;
        try {
            result = pushSender.send(new PushMessage(reservation.token(), reservation.title(), reservation.body(),
                    reservation.data(), reservation.ttl()));
        } catch (RuntimeException e) {
            log.warn("El envío del push de la toma {} falló ({})", doseId, e.getClass().getSimpleName());
            result = PushResult.TRANSIENT_ERROR;
        } catch (Throwable t) {
            // Un Error (p. ej. NoClassDefFoundError) no se traga: se libera la
            // reserva para que la toma no pierda su recordatorio y se relanza
            release(reservation.notification(), doseId);
            throw t;
        }
        if (result == null) {
            result = PushResult.TRANSIENT_ERROR;
        }

        // (3) Según el resultado
        switch (result) {
            case SENT:
                return Outcome.SENT;
            case INVALID_TOKEN:
                release(reservation.notification(), doseId);
                userRepository.clearFcmTokenIfEquals(reservation.recipientId(), reservation.token(),
                        LocalDateTime.now(clock));
                return Outcome.INVALID_TOKEN;
            default:
                release(reservation.notification(), doseId);
                return Outcome.TRANSIENT_ERROR;
        }
    }

    // Relee de la base la toma y toda su cadena (la transacción nueva trae
    // entidades frescas) y verifica que siga vigente: toma pendiente y sin
    // eliminar, recordatorio activo y sin eliminar, tratamiento sin eliminar y no
    // completado, y dueño sin baja y paciente. Si algo falla devuelve null.
    private Dose rereadEligibleDose(UUID doseId) {
        Dose current = doseRepository.findByIdAndDeletedAtIsNull(doseId).orElse(null);
        if (current == null || current.getStatus() != Dose.DoseStatus.PENDING) {
            return null;
        }
        Reminder reminder = current.getReminder();
        if (reminder == null || !reminder.isActive() || reminder.getDeletedAt() != null) {
            return null;
        }
        Treatment treatment = reminder.getTreatment();
        if (treatment == null || treatment.getDeletedAt() != null || treatment.isCompleted()) {
            return null;
        }
        User owner = treatment.getUser();
        if (owner == null || owner.getDeletedAt() != null || owner.getRole() != User.Role.PATIENT) {
            return null;
        }
        return current;
    }

    private Reservation reserveForPatient(UUID doseId) {
        Dose current = rereadEligibleDose(doseId);
        if (current == null) {
            return null;
        }
        User owner = current.getReminder().getTreatment().getUser();
        return reserve(current, owner, notificationMessage(current.getReminder().getMessage()), TITLE, BODY,
                Map.of("type", "DOSE_REMINDER", "doseId", doseId.toString()));
    }

    // Además de la toma, exige que el vínculo siga activo y que el cuidador siga
    // sin baja y con rol CAREGIVER
    private Reservation reserveForCaregiver(UUID doseId, UUID caregiverId) {
        Dose current = rereadEligibleDose(doseId);
        if (current == null) {
            return null;
        }
        User patient = current.getReminder().getTreatment().getUser();
        CaregiverLink link = caregiverLinkRepository
                .findById(new CaregiverLinkId(caregiverId, patient.getId()))
                .orElse(null);
        if (link == null || link.getDeletedAt() != null) {
            return null;
        }
        User caregiver = link.getCaregiver();
        if (caregiver.getDeletedAt() != null || caregiver.getRole() != User.Role.CAREGIVER) {
            return null;
        }
        String message = caregiverMessage(patient.getName());
        return reserve(current, caregiver, message, CAREGIVER_TITLE, message,
                Map.of("type", "DOSE_REMINDER_CAREGIVER", "doseId", doseId.toString(),
                        "patientId", patient.getId().toString()));
    }

    // Reserva la notification del destinatario si tiene token, el push todavía
    // tiene vigencia y no la tiene ya; si no, devuelve null y no reserva nada
    private Reservation reserve(Dose current, User recipient, String message, String title, String body,
                                Map<String, String> data) {
        String token = trimmed(recipient.getFcmToken());
        if (token.isEmpty()) {
            return null;
        }
        // El push deja de valer cuando el auto-skip omitiría la toma: no se
        // reserva algo que no se va a enviar
        Duration ttl = Duration.between(LocalDateTime.now(clock), current.getScheduledAt().plusMinutes(skipAfterMinutes));
        if (ttl.isZero() || ttl.isNegative()) {
            return null;
        }
        if (notificationRepository.existsByDoseIdAndUserId(current.getId(), recipient.getId())) {
            return null;
        }
        Notification saved = notificationRepository.saveAndFlush(Notification.builder()
                .user(recipient)
                .reminder(current.getReminder())
                .dose(current)
                .message(message)
                .build());
        return new Reservation(saved, token, recipient.getId(), title, body, data, ttl);
    }

    // Texto de la notification: el del recordatorio recortado; si no hay, el
    // genérico; y como mucho 255 caracteres (sin partir un par suplente)
    private static String notificationMessage(String reminderMessage) {
        String text = trimmed(reminderMessage);
        if (text.isEmpty()) {
            return BODY;
        }
        if (text.length() > MAX_MESSAGE_LENGTH) {
            text = cut(text, MAX_MESSAGE_LENGTH);
        }
        return text;
    }

    // Texto del aviso al cuidador: el nombre del paciente con los caracteres de
    // control convertidos en espacio, sin caracteres de formato (ancho cero,
    // cambios de dirección) ni separadores de línea o párrafo, con los espacios
    // unificados y como mucho de 60 caracteres. Sin ninguna letra ni número se
    // usa el texto alternativo
    private static String caregiverMessage(String patientName) {
        String name = patientName == null ? "" : patientName
                .replaceAll("\\p{Cc}", " ")
                .replaceAll("[\\p{Cf}\\p{Zl}\\p{Zp}]", "")
                .replaceAll("\\p{Zs}", " ")
                .replaceAll(" +", " ")
                .trim();
        if (name.length() > MAX_PATIENT_NAME_LENGTH) {
            name = cut(name, MAX_PATIENT_NAME_LENGTH).trim();
        }
        // Los rellenos hangul (U+115F, U+1160, U+3164, U+FFA0) son "letras" para
        // Java pero se ven en blanco: no cuentan
        boolean readable = name.codePoints().anyMatch(c -> Character.isLetterOrDigit(c)
                && c != 0x115F && c != 0x1160 && c != 0x3164 && c != 0xFFA0);
        return "A " + (readable ? name : UNNAMED_PATIENT) + " le falta una toma";
    }

    // Recorta a max caracteres como mucho, sin partir un par suplente
    private static String cut(String text, int max) {
        return text.substring(0, Character.isHighSurrogate(text.charAt(max - 1)) ? max - 1 : max);
    }

    private static String trimmed(String value) {
        return value == null ? "" : value.trim();
    }

    // Libera la reserva para que el próximo ciclo pueda reintentar. Si el
    // borrado falla, se registra y se sigue con las demás tomas.
    private void release(Notification reserved, UUID doseId) {
        try {
            notificationRepository.deleteById(reserved.getId());
        } catch (RuntimeException e) {
            log.error("No se pudo liberar la reserva de la toma {} ({})", doseId, e.getClass().getSimpleName());
        }
    }

    // El mensaje de error nombra la propiedad pero nunca el valor
    private static Set<UUID> parseUserIds(String raw) {
        if (raw == null || raw.isBlank()) {
            return Set.of();
        }
        try {
            return Stream.of(raw.split(","))
                    .map(String::trim)
                    .filter(part -> !part.isEmpty())
                    .map(UUID::fromString)
                    .collect(Collectors.toUnmodifiableSet());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(
                    "medtracker.push.allowed-user-ids debe ser una lista de UUID separados por coma");
        }
    }
}
