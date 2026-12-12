import { useState } from 'react';
import { Image, ScrollView, StyleSheet, Text, View } from 'react-native';
import AppButton from '../components/AppButton';
import Logo from '../components/Logo';
import Screen from '../components/Screen';
import TextField from '../components/TextField';
import { useAuth } from '../context/AuthContext';
import { ApiError } from '../services/api';
import { colors } from '../theme/colors';
import { fieldError } from '../theme/typography';

export default function LoginScreen() {
  const { signIn } = useAuth();
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  async function handleSubmit() {
    if (!email.trim() || !password) {
      setError('Completá el email y la contraseña.');
      return;
    }

    setError(null);
    setLoading(true);
    try {
      await signIn(email, password);
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Ocurrió un error inesperado.');
    } finally {
      setLoading(false);
    }
  }

  async function signInAs(demoEmail: string) {
    setError(null);
    try {
      await signIn(demoEmail, 'demo1234');
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Ocurrió un error inesperado.');
    }
  }

  return (
    <Screen hasHeader>
      <ScrollView contentContainerStyle={styles.container} keyboardShouldPersistTaps="handled">
        <Image source={require('../../assets/icon.png')} style={styles.icon} />
        <Logo />
        <Text style={styles.title}>Iniciar sesión</Text>
        <TextField
          label="Email"
          value={email}
          onChangeText={setEmail}
          keyboardType="email-address"
          autoCapitalize="none"
        />
        <TextField
          label="Contraseña"
          value={password}
          onChangeText={setPassword}
          secureTextEntry
          autoCapitalize="none"
        />
        {error ? <Text style={styles.error}>{error}</Text> : null}
        <AppButton title="Ingresar" onPress={handleSubmit} loading={loading} />
        {__DEV__ ? (
          <View style={styles.devAccess}>
            <Text style={styles.devTitle}>Acceso rápido (solo desarrollo)</Text>
            <AppButton title="Entrar como paciente" onPress={() => signInAs('paciente@demo.com')} />
            <AppButton title="Entrar como tutor" onPress={() => signInAs('tutor@demo.com')} />
            <AppButton title="Entrar como médico" onPress={() => signInAs('medico@demo.com')} />
          </View>
        ) : null}
      </ScrollView>
    </Screen>
  );
}

const styles = StyleSheet.create({
  container: {
    flexGrow: 1,
    gap: 16,
    paddingTop: 24,
    paddingBottom: 24,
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
  error: fieldError,
  devAccess: {
    marginTop: 24,
    gap: 12,
  },
  devTitle: {
    fontSize: 14,
    color: colors.textSecondary,
  },
});
