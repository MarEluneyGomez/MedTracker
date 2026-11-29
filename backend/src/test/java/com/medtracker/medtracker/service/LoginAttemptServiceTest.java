package com.medtracker.medtracker.service;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LoginAttemptServiceTest {

    // Reloj que se puede adelantar para simular el paso del tiempo
    private static class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-10-13T12:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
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
            return now;
        }
    }

    private MutableClock clock;
    private LoginAttemptService service;

    @BeforeEach
    void setUp() {
        clock = new MutableClock();
        service = new LoginAttemptService(clock);
    }

    private void fail(int times) {
        for (int i = 0; i < times; i++) {
            service.recordFailure("email:a@a.com");
        }
    }

    @Test
    void doesNotLockBeforeMaxFailures() {
        fail(LoginAttemptService.MAX_FAILURES - 1);

        assertThatCode(() -> service.ensureNotLocked("email:a@a.com")).doesNotThrowAnyException();
    }

    @Test
    void locksAfterMaxFailuresWith429() {
        fail(LoginAttemptService.MAX_FAILURES);

        assertThatThrownBy(() -> service.ensureNotLocked("email:a@a.com"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS));
    }

    @Test
    void unlocksWhenLockTimeElapses() {
        fail(LoginAttemptService.MAX_FAILURES);
        clock.advance(LoginAttemptService.LOCK_TIME.plusSeconds(1));

        assertThatCode(() -> service.ensureNotLocked("email:a@a.com")).doesNotThrowAnyException();
    }

    @Test
    void successResetsCounter() {
        fail(LoginAttemptService.MAX_FAILURES - 1);
        service.recordSuccess("email:a@a.com");
        fail(LoginAttemptService.MAX_FAILURES - 1);

        assertThatCode(() -> service.ensureNotLocked("email:a@a.com")).doesNotThrowAnyException();
    }

    @Test
    void keysAreIndependent() {
        fail(LoginAttemptService.MAX_FAILURES);

        assertThatCode(() -> service.ensureNotLocked("email:otro@a.com")).doesNotThrowAnyException();
    }

    @Test
    void failureLockKeepsItsMessage() {
        fail(LoginAttemptService.MAX_FAILURES);

        assertTooManyRequests(() -> service.ensureNotLocked("email:a@a.com"),
                "Demasiados intentos fallidos. Probá de nuevo más tarde");
    }

    // --- Límite por pedido: cuenta todos, con tope, ventana y mensaje de quien llama ---

    private static final Duration WINDOW = Duration.ofMinutes(15);
    private static final String LIMIT_MESSAGE = "Demasiadas solicitudes. Probá de nuevo más tarde";

    private void request(String key, int maxRequests) {
        service.registerRequest(key, maxRequests, WINDOW, LIMIT_MESSAGE);
    }

    private void requestTimes(String key, int maxRequests, int times) {
        for (int i = 0; i < times; i++) {
            assertThatCode(() -> request(key, maxRequests)).doesNotThrowAnyException();
        }
    }

    private static void assertTooManyRequests(ThrowingCallable call, String message) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
                    assertThat(e.getReason()).isEqualTo(message);
                });
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 5, 10})
    void requestNumberMaxPassesAndTheNextOneIsRejected(int maxRequests) {
        requestTimes("a", maxRequests, maxRequests);

        assertTooManyRequests(() -> request("a", maxRequests), LIMIT_MESSAGE);
    }

    @Test
    void rejectionUsesTheCallerMessage() {
        requestTimes("a", 1, 1);

        assertThatThrownBy(() -> service.registerRequest("a", 1, WINDOW, "Mensaje propio"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getReason()).isEqualTo("Mensaje propio")
                                .doesNotContain("fallidos"));
    }

    @Test
    void requestIsReleasedExactlyWhenTheWindowElapses() {
        requestTimes("a", 5, 5);

        clock.advance(WINDOW.minusMillis(1));
        assertTooManyRequests(() -> request("a", 5), LIMIT_MESSAGE);

        clock.advance(Duration.ofMillis(1));
        requestTimes("a", 5, 5);
        assertTooManyRequests(() -> request("a", 5), LIMIT_MESSAGE);
    }

    @Test
    void windowSlidesInsteadOfResettingAtOnce() {
        requestTimes("a", 3, 1);
        clock.advance(Duration.ofMinutes(10));
        requestTimes("a", 3, 2);

        // A los 15 minutos del primero solo se libera ese lugar
        clock.advance(Duration.ofMinutes(5));
        requestTimes("a", 3, 1);
        assertTooManyRequests(() -> request("a", 3), LIMIT_MESSAGE);
    }

    @Test
    void rejectedRequestsDoNotExtendTheBlock() {
        requestTimes("a", 2, 2);
        clock.advance(Duration.ofMinutes(14));
        assertTooManyRequests(() -> request("a", 2), LIMIT_MESSAGE);

        clock.advance(Duration.ofMinutes(1));
        requestTimes("a", 2, 2);
    }

    @Test
    void eachUseHasItsOwnWindow() {
        Duration shortWindow = Duration.ofMinutes(1);
        service.registerRequest("corta", 1, shortWindow, LIMIT_MESSAGE);
        requestTimes("larga", 1, 1);

        clock.advance(shortWindow);

        assertThatCode(() -> service.registerRequest("corta", 1, shortWindow, LIMIT_MESSAGE))
                .doesNotThrowAnyException();
        assertTooManyRequests(() -> request("larga", 1), LIMIT_MESSAGE);
    }

    @Test
    void requestKeysAreIndependent() {
        requestTimes("search:u1", 10, 10);

        requestTimes("send:u1", 5, 5);
        requestTimes("search:u2", 10, 10);
        assertTooManyRequests(() -> request("search:u1", 10), LIMIT_MESSAGE);
        assertTooManyRequests(() -> request("send:u1", 5), LIMIT_MESSAGE);
    }

    @Test
    void requestCountAndFailureCountDoNotMixEvenWithTheSameKey() {
        fail(LoginAttemptService.MAX_FAILURES);
        requestTimes("email:a@a.com", 1, 1);

        // El éxito de login limpia los fallos, no los pedidos contados
        service.recordSuccess("email:a@a.com");
        assertTooManyRequests(() -> request("email:a@a.com", 1), LIMIT_MESSAGE);

        requestTimes("otra", LoginAttemptService.MAX_FAILURES + 1, LoginAttemptService.MAX_FAILURES + 1);
        assertThatCode(() -> service.ensureNotLocked("otra")).doesNotThrowAnyException();
    }

    @Test
    void parallelRequestsOfTheSameKeyNeverExceedTheLimit() throws Exception {
        int maxRequests = 10;
        int threads = 32;
        try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
            // Varias rondas con clave nueva, para dar más chances a una carrera
            for (int round = 0; round < 50; round++) {
                String key = "paralela-" + round;
                CountDownLatch start = new CountDownLatch(1);
                List<Future<Boolean>> results = new ArrayList<>();
                for (int i = 0; i < threads; i++) {
                    results.add(executor.submit(() -> {
                        start.await();
                        try {
                            request(key, maxRequests);
                            return true;
                        } catch (ResponseStatusException e) {
                            return false;
                        }
                    }));
                }
                start.countDown();

                int accepted = 0;
                for (Future<Boolean> result : results) {
                    if (result.get(10, TimeUnit.SECONDS)) {
                        accepted++;
                    }
                }
                assertThat(accepted).isEqualTo(maxRequests);
            }
        }
    }

    @Test
    void purgeOfOldKeysKeepsTheOnesStillInsideTheirWindow() {
        requestTimes("vigente", 1, 1);
        for (int i = 0; i <= 10_000; i++) {
            service.registerRequest("vieja-" + i, 1, Duration.ofMinutes(1), LIMIT_MESSAGE);
        }
        clock.advance(Duration.ofMinutes(2));
        requestTimes("dispara-limpieza", 1, 1);

        assertTooManyRequests(() -> request("vigente", 1), LIMIT_MESSAGE);
    }

    @Test
    void rejectsInvalidLimitOrWindow() {
        assertThatThrownBy(() -> service.registerRequest("a", 0, WINDOW, LIMIT_MESSAGE))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.registerRequest("a", 1, Duration.ZERO, LIMIT_MESSAGE))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.registerRequest("a", 1, Duration.ofSeconds(-1), LIMIT_MESSAGE))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
