package com.medtracker.medtracker.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DoctorRequestPushSchedulerTest {

    @Mock
    private DoctorRequestPushService service;

    @Test
    void callsTheServiceExactlyOncePerRun() {
        when(service.sendDuePushes()).thenReturn(new DoctorRequestPushService.PushRunResult(2, 1, 1, 1));

        new DoctorRequestPushScheduler(service).sendDuePushes();

        verify(service, times(1)).sendDuePushes();
    }

    @Test
    void aFailureIsLoggedAndNotPropagatedAndTheNextRunStillCallsTheService() {
        when(service.sendDuePushes())
                .thenThrow(new IllegalStateException("fallo simulado"))
                .thenReturn(new DoctorRequestPushService.PushRunResult(0, 0, 0, 0));
        DoctorRequestPushScheduler scheduler = new DoctorRequestPushScheduler(service);

        assertThatCode(scheduler::sendDuePushes).doesNotThrowAnyException();
        assertThatCode(scheduler::sendDuePushes).doesNotThrowAnyException();

        verify(service, times(2)).sendDuePushes();
    }
}
