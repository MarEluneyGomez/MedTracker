import { Ionicons } from '@expo/vector-icons';
import { useFocusEffect, useNavigation } from '@react-navigation/native';
import type { NativeStackNavigationProp } from '@react-navigation/native-stack';
import { useCallback, useEffect, useState } from 'react';
import {
  ActivityIndicator,
  Alert,
  FlatList,
  Pressable,
  StyleSheet,
  Text,
  View,
} from 'react-native';
import AppButton from '../components/AppButton';
import EmptyState from '../components/EmptyState';
import IncomingCaregiverRequestCard from '../components/IncomingCaregiverRequestCard';
import Screen from '../components/Screen';
import { useAuth } from '../context/AuthContext';
import { useIncomingCaregiverRequests } from '../context/IncomingCaregiverRequestsContext';
import { useFlashScrollIndicators } from '../hooks/useFlashScrollIndicators';
import type { CaregiverStackParamList } from '../navigation/types';
import { ApiError } from '../services/api';
import { getCaregiverPatients, removeCaregiverLink } from '../services/caregiverLinks';
import {
  acceptCaregiverRequest,
  getIncomingCaregiverRequests,
  rejectCaregiverRequest,
} from '../services/caregiverRequests';
import { colors } from '../theme/colors';
import type { IncomingCaregiverRequest, UserSummary } from '../types/api';

export default function PatientsScreen() {
  const { user } = useAuth();
  const navigation = useNavigation<NativeStackNavigationProp<CaregiverStackParamList>>();
  const [patients, setPatients] = useState<UserSummary[]>([]);
  const [requests, setRequests] = useState<IncomingCaregiverRequest[]>([]);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [busyId, setBusyId] = useState<string | null>(null);
  const listRef = useFlashScrollIndicators<FlatList<UserSummary>>(!loading);
  const { reportIncomingRequests } = useIncomingCaregiverRequests();

  useEffect(() => {
    if (!loading && !error) {
      reportIncomingRequests(requests);
    }
  }, [requests, loading, error, reportIncomingRequests]);

  async function load() {
    if (!user) {
      return;
    }
    try {
      const [linked, received] = await Promise.all([
        getCaregiverPatients(user.id),
        getIncomingCaregiverRequests(),
      ]);
      setPatients([...linked].sort((a, b) => a.name.localeCompare(b.name)));
      setRequests([...received].sort((a, b) => b.requestedAt.localeCompare(a.requestedAt)));
      setError(null);
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudieron cargar tus pacientes.');
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }

  useFocusEffect(
    useCallback(() => {
      load();
    }, [user]),
  );

  function handleRefresh() {
    setRefreshing(true);
    load();
  }

  function handleRetry() {
    setLoading(true);
    load();
  }

  async function handleAccept(request: IncomingCaregiverRequest) {
    setBusyId(request.patientId);
    try {
      await acceptCaregiverRequest(request.patientId);
      await load();
      Alert.alert(
        'Solicitud aceptada',
        `Ya podés ver y gestionar los tratamientos y las tomas de ${request.patientName}.`,
      );
    } catch (e) {
      Alert.alert('No se pudo aceptar', e instanceof ApiError ? e.message : 'Intentá de nuevo.');
    } finally {
      setBusyId(null);
    }
  }

  function confirmReject(request: IncomingCaregiverRequest) {
    Alert.alert(
      'Rechazar solicitud',
      `¿Rechazar la solicitud de ${request.patientName}? No vas a poder ver sus tratamientos ni sus tomas.`,
      [
        { text: 'Volver', style: 'cancel' },
        { text: 'Rechazar', style: 'destructive', onPress: () => handleReject(request) },
      ],
    );
  }

  async function handleReject(request: IncomingCaregiverRequest) {
    setBusyId(request.patientId);
    try {
      await rejectCaregiverRequest(request.patientId);
      setRequests((current) => current.filter((item) => item.patientId !== request.patientId));
    } catch (e) {
      Alert.alert('No se pudo rechazar', e instanceof ApiError ? e.message : 'Intentá de nuevo.');
    } finally {
      setBusyId(null);
    }
  }

  function confirmStopCaring(patient: UserSummary) {
    Alert.alert(
      'Dejar de cuidar',
      `¿Dejar de cuidar a ${patient.name}? Vas a dejar de ver y gestionar sus tratamientos y sus tomas.`,
      [
        { text: 'Volver', style: 'cancel' },
        { text: 'Dejar de cuidar', style: 'destructive', onPress: () => handleStopCaring(patient) },
      ],
    );
  }

  async function handleStopCaring(patient: UserSummary) {
    if (!user) {
      return;
    }
    setBusyId(patient.id);
    try {
      await removeCaregiverLink(user.id, patient.id);
      setPatients((current) => current.filter((item) => item.id !== patient.id));
    } catch (e) {
      Alert.alert('No se pudo guardar', e instanceof ApiError ? e.message : 'Intentá de nuevo.');
    } finally {
      setBusyId(null);
    }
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
        data={patients}
        persistentScrollbar
        keyExtractor={(patient) => patient.id}
        refreshing={refreshing}
        onRefresh={handleRefresh}
        contentContainerStyle={styles.list}
        ListHeaderComponent={
          <View>
            <Text style={styles.title}>Mis pacientes</Text>
            {requests.length > 0 ? (
              <>
                <Text style={styles.sectionTitle}>Solicitudes nuevas</Text>
                <View style={styles.requests}>
                  {requests.map((request) => (
                    <IncomingCaregiverRequestCard
                      key={request.patientId}
                      request={request}
                      busy={busyId === request.patientId}
                      onAccept={() => handleAccept(request)}
                      onReject={() => confirmReject(request)}
                    />
                  ))}
                </View>
                <Text style={styles.sectionTitle}>Tus pacientes</Text>
              </>
            ) : null}
          </View>
        }
        ListEmptyComponent={
          <EmptyState
            icon="people-outline"
            message="Todavía no tenés pacientes a cargo. Cuando un paciente te mande una solicitud, la vas a ver acá."
          />
        }
        renderItem={({ item }) => (
          <View style={styles.card}>
            <Pressable
              style={styles.patientRow}
              onPress={() =>
                navigation.navigate('PatientDetail', { patientId: item.id, patientName: item.name })
              }
              accessibilityRole="button"
              accessibilityHint="Abre las tomas, los tratamientos y el historial del paciente"
            >
              <View style={styles.cardText}>
                <Text style={styles.name}>{item.name}</Text>
                <Text style={styles.email}>{item.email}</Text>
              </View>
              <Ionicons name="chevron-forward" size={24} color={colors.primary} />
            </Pressable>
            <Pressable
              style={styles.stopCaring}
              onPress={() => confirmStopCaring(item)}
              disabled={busyId === item.id}
              accessibilityRole="button"
            >
              <Text style={styles.stopCaringText}>Dejar de cuidar</Text>
            </Pressable>
          </View>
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
  title: {
    marginTop: 16,
    fontSize: 28,
    fontWeight: 'bold',
    color: colors.text,
  },
  sectionTitle: {
    marginTop: 16,
    marginBottom: 8,
    fontSize: 20,
    fontWeight: 'bold',
    color: colors.text,
  },
  requests: {
    gap: 12,
  },
  message: {
    fontSize: 16,
    textAlign: 'center',
    color: colors.textSecondary,
  },
  card: {
    padding: 16,
    borderRadius: 12,
    borderWidth: 1,
    borderColor: colors.border,
    backgroundColor: colors.surface,
  },
  patientRow: {
    flexDirection: 'row',
    alignItems: 'center',
  },
  stopCaring: {
    alignSelf: 'flex-start',
    minHeight: 44,
    justifyContent: 'center',
    marginTop: 4,
  },
  stopCaringText: {
    fontSize: 15,
    fontWeight: '600',
    color: colors.error,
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
