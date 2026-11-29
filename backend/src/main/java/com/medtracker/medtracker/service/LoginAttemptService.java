package com.medtracker.medtracker.service;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

// Limitador en memoria, con dos formas de contar: fallos (ensureNotLocked /
// recordFailure, tope y bloqueo fijos; nació para el login, CU-02 flujo 2b) y
// pedidos (registerRequest, tope y ventana que pasa quien llama). Alcanza
// mientras haya una sola instancia y se reinicia con la app; si se escala a
// varias instancias habrá que moverlo a un almacén compartido.
@Service
@RequiredArgsConstructor
public class LoginAttemptService {

    static final int MAX_FAILURES = 5;
    static final Duration LOCK_TIME = Duration.ofMinutes(15);
    // Evita que el mapa crezca sin límite con emails inventados
    private static final int PURGE_THRESHOLD = 10_000;

    private record Attempts(int failures, Instant lastFailureAt, Instant lockedUntil) {
    }

    // Pedidos aceptados que siguen dentro de la ventana. Inmutable: cada cambio
    // crea otro registro, así la limpieza no borra uno que se acaba de actualizar
    private record Requests(List<Instant> acceptedAt, Instant expiresAt) {
    }

    private final Clock clock;
    private final ConcurrentHashMap<String, Attempts> attempts = new ConcurrentHashMap<>();
    // Mapa aparte: una clave contada por pedidos nunca se mezcla con una de fallos
    private final ConcurrentHashMap<String, Requests> requests = new ConcurrentHashMap<>();

    // Corta con 429 si la clave (email o IP) está bloqueada
    public void ensureNotLocked(String key) {
        Attempts current = attempts.get(key);
        if (current != null && current.lockedUntil() != null && current.lockedUntil().isAfter(clock.instant())) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Demasiados intentos fallidos. Probá de nuevo más tarde");
        }
    }

    public void recordFailure(String key) {
        Instant now = clock.instant();
        if (attempts.size() > PURGE_THRESHOLD) {
            attempts.values().removeIf(a -> isStale(a, now));
        }
        attempts.compute(key, (k, current) -> {
            // Los fallos viejos (o de un bloqueo ya vencido) no cuentan
            int previous = current == null || isStale(current, now) ? 0 : current.failures();
            int failures = previous + 1;
            Instant lockedUntil = failures >= MAX_FAILURES ? now.plus(LOCK_TIME) : null;
            return new Attempts(failures, now, lockedUntil);
        });
    }

    public void recordSuccess(String key) {
        attempts.remove(key);
    }

    // Cuenta este pedido y corta con 429 y el mensaje dado si la clave ya tiene
    // maxRequests dentro de la ventana (deslizante). Controlar y contar es un solo
    // paso atómico por clave. Los pedidos rechazados no se cuentan, así que
    // insistir no alarga el bloqueo. Cada uso necesita su propio prefijo de clave.
    public void registerRequest(String key, int maxRequests, Duration window, String blockedMessage) {
        if (maxRequests < 1 || !window.isPositive()) {
            throw new IllegalArgumentException("El tope y la ventana deben ser positivos");
        }
        if (requests.size() > PURGE_THRESHOLD) {
            Instant purgeAt = clock.instant();
            requests.values().removeIf(r -> !r.expiresAt().isAfter(purgeAt));
        }
        AtomicBoolean accepted = new AtomicBoolean();
        requests.compute(key, (k, current) -> {
            Instant now = clock.instant();
            List<Instant> recent = new ArrayList<>();
            if (current != null) {
                current.acceptedAt().stream()
                        .filter(at -> at.plus(window).isAfter(now))
                        .forEach(recent::add);
            }
            if (recent.size() < maxRequests) {
                recent.add(now);
                accepted.set(true);
            }
            return new Requests(List.copyOf(recent), recent.getLast().plus(window));
        });
        if (!accepted.get()) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, blockedMessage);
        }
    }

    private boolean isStale(Attempts a, Instant now) {
        return a.lastFailureAt().plus(LOCK_TIME).isBefore(now);
    }
}
