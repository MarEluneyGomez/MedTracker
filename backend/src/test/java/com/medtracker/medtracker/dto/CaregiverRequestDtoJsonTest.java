package com.medtracker.medtracker.dto;

import com.medtracker.medtracker.model.CaregiverRequest.CaregiverRequestStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.json.JsonTest;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// Nombres JSON exactos de las respuestas de solicitudes, sin campos de más
// (en particular, ningún email), con el mapper real de Spring Boot
@JsonTest
class CaregiverRequestDtoJsonTest {

    private static final LocalDateTime AT = LocalDateTime.of(2026, 10, 13, 12, 0);

    @Autowired
    private ObjectMapper mapper;

    private Map<?, ?> json(Object dto) {
        return mapper.readValue(mapper.writeValueAsString(dto), Map.class);
    }

    private Object[] keys(Object dto) {
        return json(dto).keySet().toArray();
    }

    @Test
    void searchResultHasOnlyIdAndName() {
        assertThat(keys(new CaregiverSearchResultDTO(UUID.randomUUID(), "Carlos")))
                .containsExactlyInAnyOrder("id", "name");
    }

    @Test
    void requestHasOnlyItsFourFields() {
        CaregiverRequestDTO dto = new CaregiverRequestDTO(UUID.randomUUID(), UUID.randomUUID(),
                CaregiverRequestStatus.PENDING, AT);

        assertThat(keys(dto)).containsExactlyInAnyOrder("caregiverId", "patientId", "status", "requestedAt");
        assertThat(json(dto).get("status")).isEqualTo("PENDING");
    }

    @Test
    void incomingRequestHasOnlyItsThreeFields() {
        assertThat(keys(new IncomingCaregiverRequestDTO(UUID.randomUUID(), "Paula", AT)))
                .containsExactlyInAnyOrder("patientId", "patientName", "requestedAt");
    }

    // respondedAt sale como null en una pendiente, no se omite
    @Test
    void outgoingRequestHasOnlyItsFiveFields() {
        assertThat(keys(new OutgoingCaregiverRequestDTO(UUID.randomUUID(), "Carlos",
                CaregiverRequestStatus.PENDING, AT, null)))
                .containsExactlyInAnyOrder("caregiverId", "caregiverName", "status", "requestedAt", "respondedAt");
    }
}
