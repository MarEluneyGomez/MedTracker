package com.medtracker.medtracker.service;

import com.medtracker.medtracker.model.User;
import com.medtracker.medtracker.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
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
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

// Aviso push de la decisión sobre un pedido de médico (aprobado, o rechazado o
// revocado). El operador decide por SQL, así que no hay gancho en la API: se
// recorre "user". Está pendiente quien tiene un par (estado, fecha del pedido)
// distinto del ya avisado. Por cada usuario: (1) una transacción corta relee la
// fila, verifica que siga vigente y marca el par como avisado con un UPDATE
// condicional, (2) fuera de toda transacción se llama al PushSender, (3) si no
// se entregó, se vuelven las marcas anteriores y el ciclo siguiente reintenta,
// sin límite. No se guarda ninguna notification. El push no lleva motivo,
// nombre, email ni matrícula. Nunca se loguean tokens, textos ni ids de usuario.
@Slf4j
@Service
public class DoctorRequestPushService {

    // Máximo de usuarios por ciclo
    private static final int BATCH_SIZE = 200;
    // Tope de duración de un ciclo. Se chequea antes de cada envío (nunca se
    // interrumpe uno en curso): los que no se alcanzan quedan para el siguiente
    private static final Duration MAX_CYCLE_DURATION = Duration.ofSeconds(45);
    private static final Duration TTL = Duration.ofHours(24);
    private static final String TITLE = "Tu pedido de médico";
    private static final String APPROVED_BODY = "Fue aprobado. Abrí la app para ver el modo médico.";
    // También para una revocación. El motivo se lee solo dentro de la app
    private static final String REJECTED_BODY = "Hay una decisión sobre tu pedido. Abrí la app para ver el detalle.";

    private final UserRepository userRepository;
    private final PushSender pushSender;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;
    private final Set<UUID> allowedUserIds;

    public DoctorRequestPushService(UserRepository userRepository, PushSender pushSender, Clock clock,
                                    PlatformTransactionManager transactionManager,
                                    @Value("${medtracker.push.allowed-user-ids:}") String allowedUserIds) {
        this.userRepository = userRepository;
        this.pushSender = pushSender;
        this.clock = clock;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.allowedUserIds = parseUserIds(allowedUserIds);
    }

    // Resultado de un ciclo. Los salteados en la relectura (sin token, ya
    // avisados o ya sin vigencia) no se cuentan.
    public record PushRunResult(int sent, int invalidTokens, int transientErrors, int alreadyClaimed) {
    }

    private enum Outcome { SENT, INVALID_TOKEN, TRANSIENT_ERROR, ALREADY_CLAIMED, SKIPPED }

    // Las marcas puestas, las que había antes y el token releído
    private record Reservation(UUID userId, String token, User.DoctorRequestStatus status,
                               LocalDateTime requestedAt, User.DoctorRequestStatus previousStatus,
                               LocalDateTime previousFor) {
    }

    // Resultado de la reserva: sin Reservation, el outcome dice por qué no se envía
    private record Attempt(Outcome outcome, Reservation reservation) {
    }

    // Avisa las decisiones pendientes. Un fallo con un usuario no corta el
    // procesamiento de los demás.
    public PushRunResult sendDuePushes() {
        Instant cycleStart = clock.instant();
        PageRequest page = PageRequest.of(0, BATCH_SIZE);
        Map<Outcome, Integer> counts = new EnumMap<>(Outcome.class);

        List<User> candidates = allowedUserIds.isEmpty()
                ? userRepository.findDoctorRequestPushCandidates(User.DoctorRequestStatus.APPROVED,
                        User.DoctorRequestStatus.REJECTED, User.Role.DOCTOR, User.Role.PATIENT, page)
                : userRepository.findDoctorRequestPushCandidatesForUsers(User.DoctorRequestStatus.APPROVED,
                        User.DoctorRequestStatus.REJECTED, User.Role.DOCTOR, User.Role.PATIENT, allowedUserIds, page);
        for (int i = 0; i < candidates.size(); i++) {
            if (Duration.between(cycleStart, clock.instant()).compareTo(MAX_CYCLE_DURATION) >= 0) {
                log.warn("Ciclo de avisos de pedido de médico cortado por tope de tiempo: {} procesados, "
                        + "{} sin procesar", i, candidates.size() - i);
                break;
            }
            try {
                counts.merge(deliver(candidates.get(i).getId()), 1, Integer::sum);
            } catch (RuntimeException e) {
                log.error("Falló un aviso de pedido de médico ({})", e.getClass().getSimpleName());
            }
        }
        return new PushRunResult(counts.getOrDefault(Outcome.SENT, 0),
                counts.getOrDefault(Outcome.INVALID_TOKEN, 0),
                counts.getOrDefault(Outcome.TRANSIENT_ERROR, 0),
                counts.getOrDefault(Outcome.ALREADY_CLAIMED, 0));
    }

    private Outcome deliver(UUID userId) {
        // (1) Reserva en una transacción corta
        Attempt attempt = transactionTemplate.execute(status -> reserve(userId));
        if (attempt.reservation() == null) {
            return attempt.outcome();
        }
        Reservation reservation = attempt.reservation();

        // (2) Envío, fuera de toda transacción. Una excepción cuenta como
        // transitoria.
        PushResult result;
        try {
            result = pushSender.send(message(reservation));
        } catch (RuntimeException e) {
            log.warn("El envío de un aviso de pedido de médico falló ({})", e.getClass().getSimpleName());
            result = PushResult.TRANSIENT_ERROR;
        } catch (Throwable t) {
            // Un Error no se traga: se libera la reserva y se relanza
            release(reservation);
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
                release(reservation);
                userRepository.clearFcmTokenIfEquals(reservation.userId(), reservation.token(),
                        LocalDateTime.now(clock));
                return Outcome.INVALID_TOKEN;
            default:
                release(reservation);
                return Outcome.TRANSIENT_ERROR;
        }
    }

    // Relee al usuario, verifica que siga siendo candidato y marca el par
    private Attempt reserve(UUID userId) {
        Attempt skipped = new Attempt(Outcome.SKIPPED, null);
        User user = userRepository.findById(userId).orElse(null);
        if (user == null || user.getDeletedAt() != null) {
            return skipped;
        }
        String token = user.getFcmToken() == null ? "" : user.getFcmToken().trim();
        User.Role role = user.getRole();
        User.DoctorRequestStatus status = user.getDoctorRequestStatus();
        boolean coherent = (status == User.DoctorRequestStatus.APPROVED && role == User.Role.DOCTOR)
                || (status == User.DoctorRequestStatus.REJECTED && role == User.Role.PATIENT);
        if (token.isEmpty() || !coherent) {
            return skipped;
        }
        LocalDateTime requestedAt = user.getDoctorRequestedAt();
        User.DoctorRequestStatus previousStatus = user.getDoctorRequestNotifiedStatus();
        LocalDateTime previousFor = user.getDoctorRequestNotifiedFor();
        if (previousStatus == status && Objects.equals(previousFor, requestedAt)) {
            return skipped;
        }
        // El UPDATE vacía el contexto de persistencia: después no se usa "user"
        if (userRepository.claimDoctorRequestPush(userId, role, status, requestedAt,
                previousStatus, previousFor) == 0) {
            return new Attempt(Outcome.ALREADY_CLAIMED, null);
        }
        return new Attempt(Outcome.SENT,
                new Reservation(userId, token, status, requestedAt, previousStatus, previousFor));
    }

    private static PushMessage message(Reservation reservation) {
        String body = reservation.status() == User.DoctorRequestStatus.APPROVED ? APPROVED_BODY : REJECTED_BODY;
        return new PushMessage(reservation.token(), TITLE, body,
                Map.of("type", "DOCTOR_REQUEST", "status", reservation.status().name()), TTL);
    }

    // Vuelve las marcas anteriores para que el próximo ciclo reintente. Si falla,
    // se registra y se sigue: ese aviso no se reintenta
    private void release(Reservation reservation) {
        try {
            userRepository.restoreDoctorRequestPush(reservation.userId(), reservation.status(),
                    reservation.requestedAt(), reservation.previousStatus(), reservation.previousFor());
        } catch (RuntimeException e) {
            log.error("No se pudo liberar la reserva de un aviso de pedido de médico ({})",
                    e.getClass().getSimpleName());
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
