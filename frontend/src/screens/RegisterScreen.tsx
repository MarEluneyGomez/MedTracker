import { useState } from 'react';
import { Alert, Image, ScrollView, StyleSheet, Text, type ScrollViewInstance } from 'react-native';
import AppButton from '../components/AppButton';
import DoctorRequestFields from '../components/DoctorRequestFields';
import Logo from '../components/Logo';
import RoleSelector from '../components/RoleSelector';
import Screen from '../components/Screen';
import TextField from '../components/TextField';
import { useAuth } from '../context/AuthContext';
import { useFlashScrollIndicators } from '../hooks/useFlashScrollIndicators';
import { ApiError } from '../services/api';
import { requestDoctor } from '../services/users';
import { colors } from '../theme/colors';
import { fieldError } from '../theme/typography';
import type { DoctorLicense, UserRole } from '../types/api';
import {
  EMPTY_DOCTOR_REQUEST_FORM,
  describeLicense,
  toDoctorLicense,
  validateDoctorRequest,
  type DoctorRequestErrors,
} from '../utils/doctorRequest';

type FieldErrors = {
  name?: string;
  email?: string;
  confirmEmail?: string; // nuevo
  password?: string;
  confirmPassword?: string; // nuevo
};

export default function RegisterScreen() {
  const { signUp, reloadUser } = useAuth();
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [confirmEmail, setConfirmEmail] = useState(''); // nuevo
  const [password, setPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState(''); // nuevo
  const [role, setRole] = useState<UserRole>('PATIENT');
  const [doctorForm, setDoctorForm] = useState(EMPTY_DOCTOR_REQUEST_FORM);
  const [fieldErrors, setFieldErrors] = useState<FieldErrors>({});
  const [doctorErrors, setDoctorErrors] = useState<DoctorRequestErrors>({});
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const scrollRef = useFlashScrollIndicators<ScrollViewInstance>();

  const PASSWORD_MIN_LENGTH = 8;
  const PASSWORD_MAX_LENGTH = 72;
  const HAS_LETTER = /\p{L}/u;
  const HAS_DIGIT = /\d/;

  function validate(): FieldErrors {
    const errors: FieldErrors = {};
    if (!name.trim()) {
      errors.name = 'Ingresá tu nombre.';
    }
    if (!email.includes('@')) {
      errors.email = 'Ingresá un email válido.';
    }
    if (confirmEmail.trim().toLowerCase() !== email.trim().toLowerCase()) {
      errors.confirmEmail = 'Los emails no coinciden.';
    }
    if (
      password.length < PASSWORD_MIN_LENGTH ||
      password.length > PASSWORD_MAX_LENGTH ||
      !HAS_LETTER.test(password) ||
      !HAS_DIGIT.test(password)
    ) {
      errors.password =
        'La contraseña tiene que tener entre 8 y 72 caracteres, con letras y números.';
    }
    if (confirmPassword !== password) {
      errors.confirmPassword = 'Las contraseñas no coinciden.';
    }
    return errors;
  }

  function handleSubmit() {
    const errors = validate();
    const licenseErrors = role === 'DOCTOR' ? validateDoctorRequest(doctorForm) : {};
    setFieldErrors(errors);
    setDoctorErrors(licenseErrors);
    if (Object.keys(errors).length > 0 || Object.keys(licenseErrors).length > 0) {
      return;
    }

    if (role !== 'DOCTOR') {
      createAccount(role, null);
      return;
    }
    const license = toDoctorLicense(doctorForm);
    Alert.alert(
      '¿Los datos de tu matrícula son correctos?',
      `Especialidad: ${license.specialty}\n${describeLicense(license)}`,
      [
        { text: 'Corregir', style: 'cancel' },
        { text: 'Crear cuenta', onPress: () => createAccount('PATIENT', license) },
      ],
    );
  }

  async function createAccount(accountRole: UserRole, license: DoctorLicense | null) {
    setError(null);
    setLoading(true);
    try {
      await signUp({ name, email, password, role: accountRole });
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Ocurrió un error inesperado.');
      setLoading(false);
      return;
    }
    if (license) {
      await sendDoctorRequest(license);
    }
  }

  async function sendDoctorRequest(license: DoctorLicense) {
    try {
      await requestDoctor(license);
    } catch {
      Alert.alert(
        'Tu cuenta se creó',
        'Pero no pudimos enviar tu pedido de médico. Podés reenviarlo desde Perfil, en "Quiero ser médico".',
      );
      return;
    }
    await reloadUser().catch(() => undefined);
    Alert.alert(
      'Cuenta creada',
      'Vas a usar la app como paciente hasta que verifiquemos tu matrícula. Podés ver cómo va tu pedido en Perfil, en "Quiero ser médico".',
    );
  }

  return (
    <Screen hasHeader>
      <ScrollView
        ref={scrollRef}
        contentContainerStyle={styles.container}
        keyboardShouldPersistTaps="handled"
        persistentScrollbar
      >
        <Image source={require('../../assets/icon.png')} style={styles.icon} />
        <Logo />
        <Text style={styles.title}>Crear cuenta</Text>
        <TextField label="Nombre" value={name} onChangeText={setName} error={fieldErrors.name} />
        <TextField
          label="Email"
          value={email}
          onChangeText={setEmail}
          keyboardType="email-address"
          autoCapitalize="none"
          error={fieldErrors.email}
        />
        <TextField
          label="Repetí el email"
          value={confirmEmail}
          onChangeText={setConfirmEmail}
          keyboardType="email-address"
          autoCapitalize="none"
          error={fieldErrors.confirmEmail}
        />
        <TextField
          label="Contraseña"
          value={password}
          onChangeText={setPassword}
          secureTextEntry
          placeholder="Al menos 8 caracteres, con letras y números"
          autoCapitalize="none"
          error={fieldErrors.password}
        />
        <TextField
          label="Repetí la contraseña"
          value={confirmPassword}
          onChangeText={setConfirmPassword}
          secureTextEntry
          autoCapitalize="none"
          error={fieldErrors.confirmPassword}
        />
        <RoleSelector value={role} onChange={setRole} />
        {role === 'DOCTOR' ? (
          <>
            <Text style={styles.hint}>
              Tu cuenta se crea como paciente y tu matrícula queda en revisión. Cuando la
              verifiquemos, pasa a ser solo de médico: las citas que hayas sacado como paciente se
              cancelan, se quitan los tutores que hayas agregado y dejás de ver tus tratamientos.
            </Text>
            <DoctorRequestFields
              value={doctorForm}
              onChange={setDoctorForm}
              errors={doctorErrors}
            />
          </>
        ) : null}
        {error ? <Text style={styles.error}>{error}</Text> : null}
        <AppButton title="Crear cuenta" onPress={handleSubmit} loading={loading} />
      </ScrollView>
    </Screen>
  );
}

const styles = StyleSheet.create({
  container: {
    flexGrow: 1,
    justifyContent: 'center',
    gap: 16,
    paddingVertical: 24,
  },
  icon: {
    width: 72,
    height: 72,
    borderRadius: 18,
  },
  title: {
    fontSize: 28,
    fontWeight: 'bold',
    color: colors.text,
  },
  hint: {
    fontSize: 16,
    color: colors.text,
  },
  error: fieldError,
});
