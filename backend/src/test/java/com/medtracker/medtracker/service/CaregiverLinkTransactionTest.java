package com.medtracker.medtracker.service;

import com.medtracker.medtracker.model.CaregiverLink;
import com.medtracker.medtracker.model.CaregiverLinkId;
import com.medtracker.medtracker.model.User;
import com.medtracker.medtracker.repository.CaregiverLinkRepository;
import com.medtracker.medtracker.repository.CaregiverRequestRepository;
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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// El corte del vínculo y la baja de la solicitud pendiente del par van en una sola
// transacción. Usa el proxy @Transactional real de Spring y un administrador de
// transacciones simulado (sin base): prueba qué se confirma o se revierte, no el
// rollback de la base en sí.
@SpringJUnitConfig(CaregiverLinkTransactionTest.Config.class)
class CaregiverLinkTransactionTest {

    private static final Instant NOW = Instant.parse("2026-11-29T12:00:00Z");
    private static final LocalDateTime LOCAL_NOW = LocalDateTime.ofInstant(NOW, ZoneOffset.UTC);

    // Los mocks no son beans a propósito: sus métodos tienen @Transactional y Spring les
    // pondría un proxy que abriría y confirmaría transacciones propias. Solo el service lo tiene.
    static class Mocks {
        final CaregiverLinkRepository linkRepository = Mockito.mock(CaregiverLinkRepository.class);
        final CaregiverRequestRepository requestRepository = Mockito.mock(CaregiverRequestRepository.class);
        final AccessPolicy accessPolicy = Mockito.mock(AccessPolicy.class);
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
        CaregiverLinkService caregiverLinkService(Mocks mocks) {
            return new CaregiverLinkService(mocks.linkRepository, mocks.requestRepository, mocks.accessPolicy,
                    Clock.fixed(NOW, ZoneOffset.UTC));
        }
    }

    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private Mocks mocks;
    @Autowired
    private CaregiverLinkService service;

    private final UUID caregiverId = UUID.randomUUID();
    private final UUID patientId = UUID.randomUUID();
    private CaregiverLink link;

    @BeforeEach
    void setUp() {
        Mockito.reset(transactionManager, mocks.linkRepository, mocks.requestRepository, mocks.accessPolicy);
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        link = CaregiverLink.builder().id(new CaregiverLinkId(caregiverId, patientId)).build();
    }

    private void assertCutsTheRequestBeforeTheLinkAndCommits(AuthenticatedUser principal) {
        when(mocks.accessPolicy.requireLink(principal, caregiverId, patientId)).thenReturn(link);

        service.delete(principal, caregiverId, patientId);

        InOrder order = inOrder(transactionManager, mocks.requestRepository, mocks.linkRepository);
        order.verify(transactionManager).getTransaction(any());
        order.verify(mocks.requestRepository).cancelIfPending(caregiverId, patientId, LOCAL_NOW);
        order.verify(mocks.linkRepository).save(link);
        order.verify(transactionManager).commit(any());
        // Una sola transacción para las dos escrituras
        verify(transactionManager, times(1)).getTransaction(any());
        verify(transactionManager, never()).rollback(any());
        assertThat(link.getDeletedAt()).isEqualTo(LOCAL_NOW);
    }

    @Test
    void whenThePatientCutsTheLinkThePendingRequestIsCancelledFirstInTheSameTransaction() {
        assertCutsTheRequestBeforeTheLinkAndCommits(new AuthenticatedUser(patientId, User.Role.PATIENT));
    }

    @Test
    void whenTheCaregiverCutsTheLinkThePendingRequestIsCancelledFirstInTheSameTransaction() {
        assertCutsTheRequestBeforeTheLinkAndCommits(new AuthenticatedUser(caregiverId, User.Role.CAREGIVER));
    }

    @Test
    void aFailureSoftDeletingTheLinkRollsBackTheRequestCancellation() {
        AuthenticatedUser principal = new AuthenticatedUser(patientId, User.Role.PATIENT);
        when(mocks.accessPolicy.requireLink(principal, caregiverId, patientId)).thenReturn(link);
        when(mocks.linkRepository.save(link)).thenThrow(new IllegalStateException("fallo de base"));

        assertThatThrownBy(() -> service.delete(principal, caregiverId, patientId))
                .isInstanceOf(IllegalStateException.class);

        InOrder order = inOrder(transactionManager, mocks.requestRepository, mocks.linkRepository);
        order.verify(transactionManager).getTransaction(any());
        order.verify(mocks.requestRepository).cancelIfPending(caregiverId, patientId, LOCAL_NOW);
        order.verify(mocks.linkRepository).save(link);
        order.verify(transactionManager).rollback(any());
        verify(transactionManager, never()).commit(any());
    }

    // Con REQUIRES_NEW la cancelación confirmaría sola aunque el corte fallara
    @Test
    void theRequestCancellationQueryJoinsTheCallersTransaction() throws NoSuchMethodException {
        Transactional transactional = CaregiverRequestRepository.class
                .getMethod("cancelIfPending", UUID.class, UUID.class, LocalDateTime.class)
                .getAnnotation(Transactional.class);

        assertThat(transactional.propagation()).isEqualTo(Propagation.REQUIRED);
    }

    @Test
    void theProxyIsActive() {
        // Sin proxy transaccional los tests anteriores no probarían nada
        assertThat(AopUtils.isAopProxy(service)).isTrue();
    }
}
