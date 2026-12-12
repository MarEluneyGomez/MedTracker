import { Ionicons } from '@expo/vector-icons';
import { useFocusEffect, useNavigation, useRoute } from '@react-navigation/native';
import type { NativeStackNavigationProp } from '@react-navigation/native-stack';
import { useCallback, useState } from 'react';
import { ActivityIndicator, FlatList, StyleSheet, Text, View } from 'react-native';
import AppButton from '../components/AppButton';
import EmptyState from '../components/EmptyState';
import Screen from '../components/Screen';
import { useAuth } from '../context/AuthContext';
import { useMedicalHistoryNotice } from '../context/MedicalHistoryNoticeContext';
import { useFlashScrollIndicators } from '../hooks/useFlashScrollIndicators';
import type { DoctorPatientsStackParamList } from '../navigation/types';
import { ApiError } from '../services/api';
import { getMedicalHistory } from '../services/medicalHistory';
import { colors } from '../theme/colors';
import type { MedicalHistory } from '../types/api';
import { formatDate } from '../utils/dates';

function describeAuthor(record: MedicalHistory, userId: string | undefined): string | null {
  if (!record.authorId) {
    return null;
  }
  if (record.authorId === userId) {
    return 'Cargado por vos';
  }
  if (record.authorRole === 'PATIENT') {
    return 'Cargado por el paciente';
  }
  return `Cargado por ${record.authorName}`;
}

export default function MedicalHistoryScreen() {
  const { user } = useAuth();
  const navigation = useNavigation<NativeStackNavigationProp<DoctorPatientsStackParamList>>();
  const route = useRoute();
  const patient = route.params as { patientId: string; patientName: string } | undefined;
  const patientId = patient?.patientId ?? user?.id;
  const [records, setRecords] = useState<MedicalHistory[]>([]);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [newIds, setNewIds] = useState<Set<string>>(new Set());
  const { markHistorySeen } = useMedicalHistoryNotice();
  const listRef = useFlashScrollIndicators<FlatList<MedicalHistory>>(!loading);

  async function load() {
    if (!patientId) {
      return;
    }
    try {
      const history = await getMedicalHistory(patientId);
      setRecords([...history].sort((a, b) => b.recordDate.localeCompare(a.recordDate)));
      setError(null);
      if (!patient) {
        const unseen = await markHistorySeen(history);
        setNewIds((current) => new Set([...current, ...unseen]));
      }
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo cargar el historial médico.');
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }

  useFocusEffect(
    useCallback(() => {
      load();
    }, [patientId]),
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
      <Screen hasHeader>
        <View style={styles.center}>
          <ActivityIndicator size="large" color={colors.primary} />
        </View>
      </Screen>
    );
  }

  if (error) {
    return (
      <Screen hasHeader>
        <View style={styles.center}>
          <Text style={styles.message}>{error}</Text>
          <AppButton title="Reintentar" onPress={handleRetry} />
        </View>
      </Screen>
    );
  }

  return (
    <Screen hasHeader>
      <FlatList
        ref={listRef}
        data={records}
        persistentScrollbar
        keyExtractor={(record) => record.id}
        refreshing={refreshing}
        onRefresh={handleRefresh}
        contentContainerStyle={styles.list}
        ListHeaderComponent={
          <View style={styles.header}>
            <Text style={styles.title}>{patient?.patientName ?? 'Historial médico'}</Text>
            {patient ? (
              <>
                <AppButton
                  title="Agregar registro"
                  onPress={() => navigation.navigate('MedicalHistoryForm', patient)}
                />
                <AppButton
                  title="Agendar cita"
                  onPress={() => navigation.navigate('AppointmentForm', patient)}
                />
              </>
            ) : null}
          </View>
        }
        ListEmptyComponent={
          <EmptyState
            icon="document-text-outline"
            message={
              patient
                ? 'Todavía no hay registros en el historial de este paciente.'
                : 'Todavía no tenés registros en tu historial médico. Los carga tu médico después de una cita.'
            }
          />
        }
        renderItem={({ item }) => {
          const author = describeAuthor(item, user?.id);
          return (
            <View style={styles.card}>
              <View style={styles.cardTop}>
                <Text style={styles.date}>{formatDate(item.recordDate)}</Text>
                {newIds.has(item.id) ? (
                  <View style={styles.newBadge}>
                    <Text style={styles.newBadgeText}>Nuevo</Text>
                  </View>
                ) : null}
              </View>
              <Text style={styles.diagnosis}>{item.diagnosis}</Text>
              {item.notes ? <Text style={styles.notes}>{item.notes}</Text> : null}
              {author ? (
                <View style={styles.author}>
                  <Ionicons name="person-outline" size={18} color={colors.textSecondary} />
                  <Text style={styles.authorText}>{author}</Text>
                </View>
              ) : null}
            </View>
          );
        }}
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
    padding: 16,
    gap: 4,
    borderRadius: 12,
    borderWidth: 1,
    borderColor: colors.border,
    backgroundColor: colors.surface,
  },
  cardTop: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: 8,
  },
  date: {
    fontSize: 15,
    color: colors.textSecondary,
  },
  newBadge: {
    paddingHorizontal: 10,
    paddingVertical: 2,
    borderRadius: 999,
    backgroundColor: colors.primary,
  },
  newBadgeText: {
    fontSize: 14,
    fontWeight: 'bold',
    color: colors.onPrimary,
  },
  diagnosis: {
    fontSize: 18,
    fontWeight: '600',
    color: colors.text,
  },
  notes: {
    fontSize: 16,
    color: colors.text,
  },
  author: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 6,
    marginTop: 6,
  },
  authorText: {
    flex: 1,
    fontSize: 15,
    color: colors.textSecondary,
  },
});
