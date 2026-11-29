package com.medtracker.medtracker.service;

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
import org.mockito.InOrder;
import org.mockito.Mockito;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// Aceptar es atómico: la solicitud aceptada y el vínculo se confirman juntos o nada.
// Usa el proxy @Transactional real de Spring y un administrador de transacciones
// simulado (sin base): prueba qué se confirma o se revierte, no el rollback de la base.
@SpringJUnitConfig(CaregiverRequestAcceptTransactionTest.Config.class)
class CaregiverRequestAcceptTransactionTest {

    private static final Instant NOW = Instant.parse("2026-11-29T12:00:00Z");
    private static final LocalDateTime LOCAL_NOW = LocalDateTime.ofInstant(NOW, ZoneOffset.UTC);

    // Los mocks no son beans a propósito: Spring les pondría un proxy transaccional propio.
    // Solo el service bajo prueba lo tiene.
    static class Mocks {
        final CaregiverRequestRepository requestRepository = Mockito.mock(CaregiverRequestRepository.class);
        final CaregiverLinkRepository linkRepository = Mockito.mock(CaregiverLinkRepository.class);
        final UserRepository userRepository = Mockito.mock(UserRepository.class);
        final CaregiverLinkService linkService = Mockito.mock(CaregiverLinkService.class);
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
        CaregiverRequestService caregiverRequestService(Mocks mocks) {
            return new CaregiverRequestService(mocks.requestRepository, mocks.linkRepository, mocks.userRepository,
                    mocks.linkService, mocks.loginAttemptService, Clock.fixed(NOW, ZoneOffset.UTC));
        }
    }

    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private Mocks mocks;
    @Autowired
    private CaregiverRequestService service;

    private final User caregiver = User.builder().id(UUID.randomUUID()).role(User.Role.CAREGIVER).build();
    private final User patient = User.builder().id(UUID.randomUUID()).role(User.Role.PATIENT).build();
    private final AuthenticatedUser principal = new AuthenticatedUser(caregiver.getId(), User.Role.CAREGIVER);

    @BeforeEach
    void setUp() {
        Mockito.reset(transactionManager, mocks.requestRepository, mocks.userRepository, mocks.linkService);
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(mocks.userRepository.findById(caregiver.getId())).thenReturn(Optional.of(caregiver));
        when(mocks.userRepository.findById(patient.getId())).thenReturn(Optional.of(patient));
        CaregiverLinkId pair = new CaregiverLinkId(caregiver.getId(), patient.getId());
        when(mocks.requestRepository.findById(pair)).thenReturn(Optional.of(CaregiverRequest.builder()
                .id(pair).caregiver(caregiver).patient(patient)
                .status(CaregiverRequestStatus.PENDING).requestedAt(LOCAL_NOW).build()));
        when(mocks.requestRepository.acceptIfPending(caregiver.getId(), patient.getId(), LOCAL_NOW)).thenReturn(1);
    }

    @Test
    void aFailureCreatingTheLinkRollsBackTheAcceptance() {
        when(mocks.linkService.createOrReactivate(caregiver, patient))
                .thenThrow(new IllegalStateException("fallo de base"));

        assertThatThrownBy(() -> service.accept(principal, patient.getId()))
                .isInstanceOf(IllegalStateException.class);

        InOrder order = inOrder(transactionManager, mocks.requestRepository, mocks.linkService);
        order.verify(transactionManager).getTransaction(any());
        order.verify(mocks.requestRepository).acceptIfPending(caregiver.getId(), patient.getId(), LOCAL_NOW);
        order.verify(mocks.linkService).createOrReactivate(caregiver, patient);
        order.verify(transactionManager).rollback(any());
        verify(transactionManager, times(1)).getTransaction(any());
        verify(transactionManager, never()).commit(any());
    }

    // Con REQUIRES_NEW la aceptación confirmaría sola aunque el vínculo fallara
    @Test
    void theAcceptanceQueryJoinsTheCallersTransaction() throws NoSuchMethodException {
        Transactional transactional = CaregiverRequestRepository.class
                .getMethod("acceptIfPending", UUID.class, UUID.class, LocalDateTime.class)
                .getAnnotation(Transactional.class);

        assertThat(transactional.propagation()).isEqualTo(Propagation.REQUIRED);
    }

    @Test
    void theProxyIsActive() {
        // Sin proxy transaccional los tests anteriores no probarían nada
        assertThat(AopUtils.isAopProxy(service)).isTrue();
    }
}
