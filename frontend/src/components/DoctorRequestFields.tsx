import { StyleSheet, Text, View } from 'react-native';
import { fieldError } from '../theme/typography';
import type { LicenseType } from '../types/api';
import {
  LICENSE_TYPE_LABELS,
  type DoctorRequestErrors,
  type DoctorRequestForm,
} from '../utils/doctorRequest';
import ChipSelector from './ChipSelector';
import ProvincePicker from './ProvincePicker';
import TextField from './TextField';

type DoctorRequestFieldsProps = {
  value: DoctorRequestForm;
  onChange: (value: DoctorRequestForm) => void;
  errors: DoctorRequestErrors;
};

const LICENSE_TYPES = Object.keys(LICENSE_TYPE_LABELS) as LicenseType[];

export default function DoctorRequestFields({ value, onChange, errors }: DoctorRequestFieldsProps) {
  function update(changes: Partial<DoctorRequestForm>) {
    onChange({ ...value, ...changes });
  }

  function handleLicenseTypeChange(label: string) {
    const licenseType = LICENSE_TYPES.find((type) => LICENSE_TYPE_LABELS[type] === label) ?? null;
    update({
      licenseType,
      licenseProvince: licenseType === 'PROVINCIAL' ? value.licenseProvince : null,
    });
  }

  return (
    <View style={styles.container}>
      <TextField
        label="Especialidad"
        value={value.specialty}
        onChangeText={(specialty) => update({ specialty })}
        placeholder="Por ejemplo: Cardiología"
        autoCapitalize="sentences"
        error={errors.specialty}
      />
      <View>
        <ChipSelector
          label="Tipo de matrícula"
          options={LICENSE_TYPES.map((type) => LICENSE_TYPE_LABELS[type])}
          value={value.licenseType ? LICENSE_TYPE_LABELS[value.licenseType] : null}
          onChange={handleLicenseTypeChange}
        />
        {errors.licenseType ? <Text style={styles.error}>{errors.licenseType}</Text> : null}
      </View>
      {value.licenseType === 'PROVINCIAL' ? (
        <ProvincePicker
          value={value.licenseProvince}
          onChange={(licenseProvince) => update({ licenseProvince })}
          error={errors.licenseProvince}
        />
      ) : null}
      <TextField
        label="Número de matrícula"
        value={value.licenseNumber}
        onChangeText={(licenseNumber) => update({ licenseNumber })}
        placeholder="Por ejemplo: MP-12345"
        autoCapitalize="none"
        error={errors.licenseNumber}
      />
      <TextField
        label="Repetí el número de matrícula"
        value={value.confirmLicenseNumber}
        onChangeText={(confirmLicenseNumber) => update({ confirmLicenseNumber })}
        autoCapitalize="none"
        error={errors.confirmLicenseNumber}
      />
    </View>
  );
}

const styles = StyleSheet.create({
  container: {
    gap: 16,
  },
  error: { ...fieldError, marginTop: 4 },
});
