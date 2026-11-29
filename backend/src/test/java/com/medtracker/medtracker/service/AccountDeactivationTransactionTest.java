package com.medtracker.medtracker.service;

import com.medtracker.medtracker.model.User;
import com.medtracker.medtracker.repository.CaregiverLinkRepository;
import com.medtracker.medtracker.repository.CaregiverRequestRepository;
import com.medtracker.medtracker.repository.MedicalAppointmentRepository;
import com.medtracker.medtracker.repository.RefreshTokenRepository;
import com.medtracker.medtracker.repository.UserRepository;
import com.medtracker.medtracker.security.AuthenticatedUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.Mockito;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// La baja de las solicitudes va en la misma transacción que la baja de la cuenta. Usa el
// proxy @Transactional real de Spring y un administrador de transacciones simulado (sin
// base): prueba qué se confirma o se revierte, no el rollback de la base en sí.
@SpringJUnitConfig(AccountDeactivationTransactionTest.Config.class)
class AccountDeactivationTransactionTest {

    private static final Instant NOW = Instant.parse("2026-11-29T12:00:00Z");
    private static final LocalDateTime LOCAL_NOW = LocalDateTime.ofInstant(NOW, ZoneOffset.UTC);

    // Los mocks no son beans a propósito: sus métodos tienen @Transactional y Spring les
    // pondría un proxy que abriría y confirmaría transacciones propias. Solo el service lo tiene.
    static class Mocks {
        final UserRepository userRepository = Mockito.mock(UserRepository.class);
        final RefreshTokenRepository refreshTokenRepository = Mockito.mock(RefreshTokenRepository.class);
        final CaregiverLinkRepository caregiverLinkRepository = Mockito.mock(CaregiverLinkRepository.class);
        final CaregiverRequestRepository caregiverRequestRepository = Mockito.mock(CaregiverRequestRepository.class);
        final MedicalAppointmentRepository appointmentRepository = Mockito.mock(MedicalAppointmentRepository.class);
        final PasswordEncoder passwordEncoder = Mockito.mock(PasswordEncoder.class);
        final LoginAttemptService loginAttemptService = Mockito.mock(LoginAttemptService.class);
    }

    @Configuration
    @EnableTransactionManagement
    static class Config {
        @Bean
        PlatformTransactionManager transactionManager() {
            return Mockito.mock(PlatformTransactionManager.class);
        }

        @Bean
        Mocks mocks() {
            return new Mocks();
        }

        @Bean
        AccountDeactivationService accountDeactivationService(Mocks mocks) {
            return new AccountDeactivationService(mocks.userRepository, mocks.refreshTokenRepository,
                    mocks.caregiverLinkRepository, mocks.caregiverRequestRepository, mocks.appointmentRepository,
                    mocks.passwordEncoder, mocks.loginAttemptService, Clock.fixed(NOW, ZoneOffset.UTC));
        }
    }

    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private Mocks mocks;
    @Autowired
    private AccountDeactivationService service;

    private final UUID userId = UUID.randomUUID();
    private final AuthenticatedUser principal = new AuthenticatedUser(userId, User.Role.PATIENT);

    @BeforeEach
    void setUp() {
        Mockito.reset(transactionManager, mocks.userRepository, mocks.caregiverRequestRepository,
                mocks.appointmentRepository, mocks.passwordEncoder);
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(mocks.userRepository.findById(userId)).thenReturn(Optional.of(
                User.builder().id(userId).role(User.Role.PATIENT).passwordHash("hash").build()));
        when(mocks.passwordEncoder.matches(any(), any())).thenReturn(true);
        when(mocks.userRepository.deactivateIfActive(userId, LOCAL_NOW)).thenReturn(1);
    }

    private void deactivate() {
        service.deactivate(principal, "clave-de-prueba", "10.2.3.4");
    }

    @Test
    void theRequestCascadeRunsInsideTheTransactionThatThenCommits() {
        deactivate();

        InOrder order = inOrder(transactionManager, mocks.userRepository, mocks.caregiverRequestRepository);
        order.verify(transactionManager).getTransaction(any());
        order.verify(mocks.userRepository).deactivateIfActive(userId, LOCAL_NOW);
        order.verify(mocks.caregiverRequestRepository).softDeleteAllByUser(userId, LOCAL_NOW);
        order.verify(transactionManager).commit(any());
        verify(transactionManager, never()).rollback(any());
    }

    @Test
    void aFailureAfterTheRequestCascadeRollsItBackWithTheAccount() {
        when(mocks.appointmentRepository.cancelAllByUser(userId, LOCAL_NOW))
                .thenThrow(new IllegalStateException("fallo de base"));

        assertThatThrownBy(this::deactivate).isInstanceOf(IllegalStateException.class);

        InOrder order = inOrder(transactionManager, mocks.caregiverRequestRepository);
        order.verify(transactionManager).getTransaction(any());
        order.verify(mocks.caregiverRequestRepository).softDeleteAllByUser(userId, LOCAL_NOW);
        order.verify(transactionManager).rollback(any());
        verify(transactionManager, never()).commit(any());
    }

    @Test
    void aFailureOfTheRequestCascadeRollsBackTheAccountDeactivation() {
        when(mocks.caregiverRequestRepository.softDeleteAllByUser(userId, LOCAL_NOW))
                .thenThrow(new IllegalStateException("fallo de base"));

        assertThatThrownBy(this::deactivate).isInstanceOf(IllegalStateException.class);

        verify(mocks.userRepository).deactivateIfActive(userId, LOCAL_NOW);
        verify(transactionManager).rollback(any());
        verify(transactionManager, never()).commit(any());
    }

    // Con REQUIRES_NEW la consulta confirmaría sola aunque la baja fallara
    @Test
    void theRequestCascadeQueryJoinsTheCallersTransaction() throws NoSuchMethodException {
        Transactional transactional = CaregiverRequestRepository.class
                .getMethod("softDeleteAllByUser", UUID.class, LocalDateTime.class)
                .getAnnotation(Transactional.class);

        assertThat(transactional.propagation()).isEqualTo(Propagation.REQUIRED);
    }

    @Test
    void theProxyIsActive() {
        // Sin proxy transaccional los tests anteriores no probarían nada
        assertThat(AopUtils.isAopProxy(service)).isTrue();
    }
}
