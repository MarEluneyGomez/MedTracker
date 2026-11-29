package com.medtracker.medtracker.model;

import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Persistable;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// Indicador "es nueva" de Persistable: decide si saveAndFlush inserta o hace merge
class CaregiverRequestTest {

    private final CaregiverLinkId id = new CaregiverLinkId(UUID.randomUUID(), UUID.randomUUID());

    @Test
    void aRequestBuiltWithTheBuilderIsNewEvenWithItsKeyAssigned() {
        Persistable<CaregiverLinkId> request = CaregiverRequest.builder().id(id).build();

        assertThat(request.isNew()).isTrue();
        assertThat(request.getId()).isEqualTo(id);
    }

    @Test
    void afterTheLifecycleCallbackItIsNoLongerNew() {
        CaregiverRequest request = CaregiverRequest.builder().id(id).build();

        request.markNotNew();

        assertThat(request.isNew()).isFalse();
    }

    @Test
    void theSameCallbackRunsAfterLoadingAndAfterPersisting() throws Exception {
        var callback = CaregiverRequest.class.getDeclaredMethod("markNotNew");

        assertThat(callback.isAnnotationPresent(PostLoad.class)).isTrue();
        assertThat(callback.isAnnotationPresent(PostPersist.class)).isTrue();
    }

    // Hibernate carga con el constructor sin argumentos y después llama a @PostLoad
    @Test
    void anInstanceFromTheNoArgsConstructorIsNotNewOnceLoaded() {
        CaregiverRequest request = new CaregiverRequest();

        request.markNotNew();

        assertThat(request.isNew()).isFalse();
    }
}
