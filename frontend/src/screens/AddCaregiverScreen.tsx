import { Ionicons } from '@expo/vector-icons';
import { useNavigation } from '@react-navigation/native';
import { useState } from 'react';
import { Alert, ScrollView, StyleSheet, Text, View } from 'react-native';
import AppButton from '../components/AppButton';
import Screen from '../components/Screen';
import TextField from '../components/TextField';
import { ApiError } from '../services/api';
import { findCaregiverByEmail, sendCaregiverRequest } from '../services/caregiverRequests';
import { colors } from '../theme/colors';
import { fieldError } from '../theme/typography';
import type { CaregiverSearchResult } from '../types/api';

export default function AddCaregiverScreen() {
  const navigation = useNavigation();
  const [email, setEmail] = useState('');
  const [emailError, setEmailError] = useState<string | undefined>();
  const [caregiver, setCaregiver] = useState<CaregiverSearchResult | null>(null);
  const [notFound, setNotFound] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [searching, setSearching] = useState(false);
  const [sending, setSending] = useState(false);

  function handleEmailChange(text: string) {
    setEmail(text);
    setEmailError(undefined);
    setCaregiver(null);
    setNotFound(false);
    setError(null);
  }

  async function handleSearch() {
    if (!email.includes('@')) {
      setEmailError('Ingresá un email válido.');
      return;
    }
    setError(null);
    setSearching(true);
    try {
      const found = await findCaregiverByEmail(email);
      setCaregiver(found);
      setNotFound(found === null);
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo buscar. Intentá de nuevo.');
    } finally {
      setSearching(false);
    }
  }

  async function handleSend(found: CaregiverSearchResult) {
    setError(null);
    setSending(true);
    try {
      await sendCaregiverRequest(found.id);
    } catch (e) {
      setError(
        e instanceof ApiError ? e.message : 'No se pudo enviar la solicitud. Intentá de nuevo.',
      );
      setSending(false);
      return;
    }
    setSending(false);
    Alert.alert(
      'Solicitud enviada',
      `${found.name} la va a ver en su cuenta. Cuando la acepte, va a aparecer en "Mis tutores".`,
    );
    navigation.goBack();
  }

  return (
    <Screen hasHeader>
      <ScrollView
        contentContainerStyle={styles.container}
        keyboardShouldPersistTaps="handled"
        persistentScrollbar
      >
        <Text style={styles.title}>Agregar tutor</Text>
        <Text style={styles.intro}>
          Escribí el email con el que tu tutor creó su cuenta en MedTracker. Tiene que estar
          registrado como tutor.
        </Text>
        <TextField
          label="Email del tutor"
          value={email}
          onChangeText={handleEmailChange}
          keyboardType="email-address"
          autoCapitalize="none"
          icon="mail-outline"
          error={emailError}
        />
        <AppButton title="Buscar" onPress={handleSearch} loading={searching} />
        {notFound ? (
          <Text style={styles.message}>
            No encontramos un tutor con ese email. Revisá que esté bien escrito y que la persona se
            haya registrado como tutor.
          </Text>
        ) : null}
        {caregiver ? (
          <View style={styles.card}>
            <View style={styles.cardHeader}>
              <Ionicons name="person-circle-outline" size={36} color={colors.primary} />
              <Text style={styles.name}>{caregiver.name}</Text>
            </View>
            <Text style={styles.message}>
              Cuando acepte tu solicitud, va a poder ver y gestionar tus tratamientos y tus tomas.
              No ve tus citas ni tu historial médico.
            </Text>
            <AppButton
              title="Enviar solicitud"
              onPress={() => handleSend(caregiver)}
              loading={sending}
            />
          </View>
        ) : null}
        {error ? <Text style={styles.error}>{error}</Text> : null}
      </ScrollView>
    </Screen>
  );
}

const styles = StyleSheet.create({
  container: {
    gap: 16,
    paddingBottom: 24,
  },
  title: {
    fontSize: 28,
    fontWeight: 'bold',
    color: colors.text,
  },
  intro: {
    fontSize: 16,
    color: colors.text,
  },
  message: {
    fontSize: 16,
    color: colors.textSecondary,
  },
  error: fieldError,
  card: {
    gap: 12,
    padding: 16,
    borderRadius: 12,
    borderWidth: 1,
    borderColor: colors.border,
    backgroundColor: colors.surface,
  },
  cardHeader: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 10,
  },
  name: {
    flex: 1,
    fontSize: 18,
    fontWeight: '600',
    color: colors.text,
  },
});
