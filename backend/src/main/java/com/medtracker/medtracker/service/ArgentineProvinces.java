package com.medtracker.medtracker.service;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

// Las 24 jurisdicciones argentinas que pueden emitir una matrícula provincial
final class ArgentineProvinces {

    private static final List<String> NAMES = List.of(
            "Buenos Aires", "Catamarca", "Chaco", "Chubut", "Ciudad Autónoma de Buenos Aires",
            "Córdoba", "Corrientes", "Entre Ríos", "Formosa", "Jujuy", "La Pampa", "La Rioja",
            "Mendoza", "Misiones", "Neuquén", "Río Negro", "Salta", "San Juan", "San Luis",
            "Santa Cruz", "Santa Fe", "Santiago del Estero", "Tierra del Fuego", "Tucumán");

    private ArgentineProvinces() {
    }

    // Nombre canónico de la jurisdicción, ignorando mayúsculas y tildes; vacío si
    // no es ninguna
    static Optional<String> canonicalName(String value) {
        String wanted = fold(value);
        return NAMES.stream().filter(name -> fold(name).equals(wanted)).findFirst();
    }

    // Separa cada letra de su tilde (NFD) y descarta las tildes
    private static String fold(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT);
    }
}
