package com.medtracker.medtracker.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// Job APAGADO por defecto: sin medtracker.push.doctor-request.enabled=true el
// bean no existe. Es independiente de medtracker.push.enabled (recordatorios).
@Slf4j
@Component
@ConditionalOnProperty(name = "medtracker.push.doctor-request.enabled", havingValue = "true")
@RequiredArgsConstructor
public class DoctorRequestPushScheduler {

    private final DoctorRequestPushService doctorRequestPushService;

    // Cada medtracker.push.doctor-request.interval (por defecto 5 minutos) avisa
    // las decisiones pendientes. initialDelay evita correr apenas arranca la
    // aplicación. Solo se loguean cantidades; de un fallo solo el nombre de la
    // clase de la excepción. Un fallo no frena futuras ejecuciones.
    @Scheduled(fixedDelayString = "${medtracker.push.doctor-request.interval:PT5M}",
            initialDelayString = "${medtracker.push.doctor-request.interval:PT5M}")
    public void sendDuePushes() {
        try {
            DoctorRequestPushService.PushRunResult result = doctorRequestPushService.sendDuePushes();
            if (result.sent() > 0 || result.invalidTokens() > 0
                    || result.transientErrors() > 0 || result.alreadyClaimed() > 0) {
                log.info("Avisos de pedido de médico: {} enviados, {} con token inválido, "
                                + "{} con error transitorio, {} ya reservados",
                        result.sent(), result.invalidTokens(), result.transientErrors(), result.alreadyClaimed());
            }
        } catch (RuntimeException e) {
            log.error("Falló el envío de avisos de pedido de médico ({})", e.getClass().getSimpleName());
        }
    }
}
