package com.medtracker.medtracker.service;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ArgentineProvincesTest {

    private static final List<String> EXPECTED = List.of(
            "Buenos Aires", "Catamarca", "Chaco", "Chubut", "Ciudad Autónoma de Buenos Aires",
            "Córdoba", "Corrientes", "Entre Ríos", "Formosa", "Jujuy", "La Pampa", "La Rioja",
            "Mendoza", "Misiones", "Neuquén", "Río Negro", "Salta", "San Juan", "San Luis",
            "Santa Cruz", "Santa Fe", "Santiago del Estero", "Tierra del Fuego", "Tucumán");

    // La lista es privada: se lee por reflexión para comprobar que no sobra ni falta ninguna
    @Test
    @SuppressWarnings("unchecked")
    void theListIsExactlyThe24Jurisdictions() {
        List<String> names = (List<String>) ReflectionTestUtils.getField(ArgentineProvinces.class, "NAMES");

        assertThat(EXPECTED).hasSize(24).doesNotHaveDuplicates();
        assertThat(names).containsExactlyElementsOf(EXPECTED);
    }

    @Test
    void everyJurisdictionIsRecognizedWithItsCanonicalName() {
        for (String name : EXPECTED) {
            assertThat(ArgentineProvinces.canonicalName(name)).contains(name);
        }
    }

    @Test
    void caseAndAccentsAreIgnored() {
        assertThat(ArgentineProvinces.canonicalName("RIO NEGRO")).contains("Río Negro");
        assertThat(ArgentineProvinces.canonicalName("tucuman")).contains("Tucumán");
        assertThat(ArgentineProvinces.canonicalName("ciudad autonoma de buenos aires"))
                .contains("Ciudad Autónoma de Buenos Aires");
        assertThat(ArgentineProvinces.canonicalName("Cordoba"))
                .contains("Córdoba")
                .isEqualTo(ArgentineProvinces.canonicalName("Córdoba"));
    }

    @Test
    void unknownOrEmptyTextIsNotAJurisdiction() {
        for (String value : new String[] {"", "Montevideo", "Cordob", "Buenos  Aires", "CABA"}) {
            assertThat(ArgentineProvinces.canonicalName(value)).as(value).isEmpty();
        }
    }
}
