package com.medtracker.medtracker.service;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertySourcesPropertyResolver;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.ResourcePropertySource;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

// El interruptor medtracker.push.doctor-request.enabled decide si el scheduler
// existe, está apagado por defecto y no depende del de recordatorios. Sin base
// de datos ni @EnableScheduling: solo se evalúa la condición del bean.
class DoctorRequestPushSchedulerSwitchTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(DoctorRequestPushService.class, () -> mock(DoctorRequestPushService.class))
            .withUserConfiguration(DoctorRequestPushScheduler.class);

    @Test
    void withTheSwitchOffTheSchedulerBeanDoesNotExist() {
        runner.withPropertyValues("medtracker.push.doctor-request.enabled=false")
                .run(context -> assertThat(context).doesNotHaveBean(DoctorRequestPushScheduler.class));
    }

    @Test
    void withTheSwitchOnTheSchedulerBeanExists() {
        runner.withPropertyValues("medtracker.push.doctor-request.enabled=true")
                .run(context -> assertThat(context).hasSingleBean(DoctorRequestPushScheduler.class));
    }

    @Test
    void withoutThePropertyTheSchedulerBeanDoesNotExist() {
        runner.run(context -> assertThat(context).doesNotHaveBean(DoctorRequestPushScheduler.class));
    }

    // Se resuelve solo contra el archivo, sin las variables de entorno de la máquina
    @Test
    void theDefaultsInApplicationPropertiesAreOffFiveMinutesAndThreeThreads() throws IOException {
        MutablePropertySources sources = new MutablePropertySources();
        sources.addFirst(new ResourcePropertySource(new ClassPathResource("application.properties")));
        PropertySourcesPropertyResolver defaults = new PropertySourcesPropertyResolver(sources);

        assertThat(defaults.getProperty("medtracker.push.doctor-request.enabled")).isEqualTo("false");
        assertThat(defaults.getProperty("medtracker.push.doctor-request.interval")).isEqualTo("PT5M");
        assertThat(defaults.getProperty("spring.task.scheduling.pool.size")).isEqualTo("3");
    }

    @Test
    void theReminderSwitchDoesNotTurnItOn() {
        runner.withPropertyValues("medtracker.push.enabled=true")
                .run(context -> assertThat(context).doesNotHaveBean(DoctorRequestPushScheduler.class));
    }
}
