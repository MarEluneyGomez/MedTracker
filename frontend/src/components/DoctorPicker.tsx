import { useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import { colors } from '../theme/colors';
import { fieldLabel } from '../theme/typography';
import type { Doctor } from '../types/api';
import { describeLicense, licenseOf } from '../utils/doctorRequest';
import { normalizeForSearch } from '../utils/text';
import TextField from './TextField';

const MAX_RESULTS = 5;
const HAS_DIGIT = /\d/;

type DoctorPickerProps = {
  doctors: Doctor[];
  selected: Doctor | null;
  onSelect: (doctor: Doctor | null) => void;
  error?: string;
};

function toComparableLicense(text: string): string {
  return text.toUpperCase().replace(/[^A-Z0-9]/g, '');
}

function matchesSearch(doctor: Doctor, query: string): boolean {
  const search = normalizeForSearch(query);
  if (normalizeForSearch(doctor.name).includes(search)) {
    return true;
  }
  if (doctor.specialty && normalizeForSearch(doctor.specialty).includes(search)) {
    return true;
  }
  const license = toComparableLicense(query);
  return (
    HAS_DIGIT.test(license) &&
    doctor.licenseNumber !== null &&
    toComparableLicense(doctor.licenseNumber).includes(license)
  );
}

function DoctorDetails({ doctor }: { doctor: Doctor }) {
  const license = licenseOf(doctor);
  return (
    <View style={styles.details}>
      <Text style={styles.name}>{doctor.name}</Text>
      {license ? (
        <>
          <Text style={styles.specialty}>{license.specialty}</Text>
          <Text style={styles.license}>{describeLicense(license)}</Text>
        </>
      ) : null}
    </View>
  );
}

export default function DoctorPicker({ doctors, selected, onSelect, error }: DoctorPickerProps) {
  const [query, setQuery] = useState('');

  if (selected) {
    return (
      <View>
        <Text style={styles.label}>Médico</Text>
        <View style={styles.selected}>
          <DoctorDetails doctor={selected} />
          <Pressable onPress={() => onSelect(null)} accessibilityRole="button">
            <Text style={styles.change}>Cambiar</Text>
          </Pressable>
        </View>
      </View>
    );
  }

  const search = query.trim();
  const results = search
    ? doctors.filter((doctor) => matchesSearch(doctor, search)).slice(0, MAX_RESULTS)
    : [];

  return (
    <View>
      <TextField
        label="Buscar médico"
        icon="search"
        placeholder="Nombre, especialidad o matrícula"
        value={query}
        onChangeText={setQuery}
        autoCapitalize="none"
        error={error}
      />
      {results.map((doctor) => (
        <Pressable
          key={doctor.id}
          style={styles.result}
          onPress={() => onSelect(doctor)}
          accessibilityRole="button"
        >
          <DoctorDetails doctor={doctor} />
        </Pressable>
      ))}
      {search && results.length === 0 ? (
        <Text style={styles.hint}>No hay médicos que coincidan con la búsqueda.</Text>
      ) : null}
    </View>
  );
}

const styles = StyleSheet.create({
  label: fieldLabel,
  selected: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    gap: 12,
    padding: 14,
    borderWidth: 1,
    borderColor: colors.primary,
    borderRadius: 12,
    backgroundColor: colors.surface,
  },
  result: {
    marginTop: 8,
    padding: 14,
    borderWidth: 1,
    borderColor: colors.border,
    borderRadius: 12,
    backgroundColor: colors.surface,
  },
  details: {
    flex: 1,
    gap: 2,
  },
  name: {
    fontSize: 16,
    fontWeight: '600',
    color: colors.text,
  },
  specialty: {
    fontSize: 15,
    color: colors.text,
  },
  license: {
    fontSize: 14,
    color: colors.textSecondary,
  },
  change: {
    fontSize: 15,
    fontWeight: '600',
    color: colors.primary,
  },
  hint: {
    marginTop: 8,
    fontSize: 15,
    color: colors.textSecondary,
  },
});
