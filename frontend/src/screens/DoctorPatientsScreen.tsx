import { Ionicons } from '@expo/vector-icons';
import { useFocusEffect, useNavigation } from '@react-navigation/native';
import type { NativeStackNavigationProp } from '@react-navigation/native-stack';
import { useCallback, useState } from 'react';
import { ActivityIndicator, FlatList, Pressable, StyleSheet, Text, View } from 'react-native';
import AppButton from '../components/AppButton';
import EmptyState from '../components/EmptyState';
import Screen from '../components/Screen';
import TextField from '../components/TextField';
import { useAuth } from '../context/AuthContext';
import { useFlashScrollIndicators } from '../hooks/useFlashScrollIndicators';
import type { DoctorPatientsStackParamList } from '../navigation/types';
import { ApiError } from '../services/api';
import { getAppointments, getConfirmedPatients } from '../services/appointments';
import { colors } from '../theme/colors';
import type { UserSummary } from '../types/api';
import { normalizeForSearch } from '../utils/text';

export default function DoctorPatientsScreen() {
  const { user } = useAuth();
  const navigation = useNavigation<NativeStackNavigationProp<DoctorPatientsStackParamList>>();
  const [patients, setPatients] = useState<UserSummary[]>([]);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [search, setSearch] = useState('');
  const listRef = useFlashScrollIndicators<FlatList<UserSummary>>(!loading);

  const query = normalizeForSearch(search.trim());
  const visiblePatients = query
    ? patients.filter(
        (patient) =>
          normalizeForSearch(patient.name).includes(query) ||
          normalizeForSearch(patient.email).includes(query),
      )
    : patients;

  async function load() {
    try {
      if (!user) {
        return;
      }
      const confirmed = await getConfirmedPatients(await getAppointments(), user.id);
      setPatients([...confirmed].sort((a, b) => a.name.localeCompare(b.name)));
      setError(null);
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudieron cargar los pacientes.');
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }

  useFocusEffect(
    useCallback(() => {
      load();
    }, []),
  );

  function handleRefresh() {
    setRefreshing(true);
    load();
  }

  function handleRetry() {
    setLoading(true);
    load();
  }

  if (loading) {
    return (
      <Screen>
        <View style={styles.center}>
          <ActivityIndicator size="large" color={colors.primary} />
        </View>
      </Screen>
    );
  }

  if (error) {
    return (
      <Screen>
        <View style={styles.center}>
          <Text style={styles.message}>{error}</Text>
          <AppButton title="Reintentar" onPress={handleRetry} />
        </View>
      </Screen>
    );
  }

  return (
    <Screen>
      <FlatList
        ref={listRef}
        data={visiblePatients}
        persistentScrollbar
        keyboardShouldPersistTaps="handled"
        keyExtractor={(patient) => patient.id}
        refreshing={refreshing}
        onRefresh={handleRefresh}
        contentContainerStyle={styles.list}
        ListHeaderComponent={
          <View style={styles.header}>
            <Text style={styles.title}>Mis pacientes</Text>
            {patients.length > 0 ? (
              <TextField
                label="Buscar paciente"
                icon="search"
                placeholder="Nombre o email"
                value={search}
                onChangeText={setSearch}
                autoCapitalize="none"
              />
            ) : null}
          </View>
        }
        ListEmptyComponent={
          patients.length > 0 ? (
            <EmptyState icon="search-outline" message="Ningún paciente coincide con la búsqueda." />
          ) : (
            <EmptyState
              icon="people-outline"
              message="Todavía no tenés pacientes. Un paciente aparece acá cuando confirma una cita con vos."
            />
          )
        }
        renderItem={({ item }) => (
          <Pressable
            style={styles.card}
            onPress={() =>
              navigation.navigate('PatientHistory', { patientId: item.id, patientName: item.name })
            }
            accessibilityRole="button"
            accessibilityHint="Abre el historial médico del paciente"
          >
            <View style={styles.cardText}>
              <Text style={styles.name}>{item.name}</Text>
              <Text style={styles.email}>{item.email}</Text>
            </View>
            <Ionicons name="chevron-forward" size={24} color={colors.primary} />
          </Pressable>
        )}
      />
    </Screen>
  );
}

const styles = StyleSheet.create({
  center: {
    flex: 1,
    justifyContent: 'center',
    gap: 16,
  },
  list: {
    flexGrow: 1,
    gap: 12,
    paddingBottom: 24,
  },
  header: {
    gap: 12,
  },
  title: {
    marginTop: 16,
    fontSize: 28,
    fontWeight: 'bold',
    color: colors.text,
  },
  message: {
    fontSize: 16,
    textAlign: 'center',
    color: colors.textSecondary,
  },
  card: {
    flexDirection: 'row',
    alignItems: 'center',
    padding: 16,
    borderRadius: 12,
    borderWidth: 1,
    borderColor: colors.border,
    backgroundColor: colors.surface,
  },
  cardText: {
    flex: 1,
    gap: 2,
  },
  name: {
    fontSize: 18,
    fontWeight: '600',
    color: colors.text,
  },
  email: {
    fontSize: 15,
    color: colors.textSecondary,
  },
});
