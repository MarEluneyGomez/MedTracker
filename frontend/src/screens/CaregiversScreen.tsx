import { useFocusEffect, useNavigation } from '@react-navigation/native';
import type { NativeStackNavigationProp } from '@react-navigation/native-stack';
import { useCallback, useState } from 'react';
import { ActivityIndicator, Alert, FlatList, StyleSheet, Text, View } from 'react-native';
import AppButton from '../components/AppButton';
import EmptyState from '../components/EmptyState';
import Screen from '../components/Screen';
import SentCaregiverRequestCard from '../components/SentCaregiverRequestCard';
import { useAuth } from '../context/AuthContext';
import { useFlashScrollIndicators } from '../hooks/useFlashScrollIndicators';
import type { ProfileStackParamList } from '../navigation/types';
import { ApiError } from '../services/api';
import { getPatientCaregivers, removeCaregiverLink } from '../services/caregiverLinks';
import {
  cancelCaregiverRequest,
  getOutgoingCaregiverRequests,
  sendCaregiverRequest,
} from '../services/caregiverRequests';
import { colors } from '../theme/colors';
import type { OutgoingCaregiverRequest, UserSummary } from '../types/api';

function sortRequests(requests: OutgoingCaregiverRequest[]): OutgoingCaregiverRequest[] {
  return [...requests].sort((a, b) => {
    if (a.status !== b.status) {
      return a.status === 'PENDING' ? -1 : 1;
    }
    return b.requestedAt.localeCompare(a.requestedAt);
  });
}

export default function CaregiversScreen() {
  const { user } = useAuth();
  const navigation = useNavigation<NativeStackNavigationProp<ProfileStackParamList>>();
  const [caregivers, setCaregivers] = useState<UserSummary[]>([]);
  const [requests, setRequests] = useState<OutgoingCaregiverRequest[]>([]);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [busyId, setBusyId] = useState<string | null>(null);
  const listRef = useFlashScrollIndicators<FlatList<UserSummary>>(!loading);

  async function load() {
    if (!user) {
      return;
    }
    try {
      const [linked, sent] = await Promise.all([
        getPatientCaregivers(user.id),
        getOutgoingCaregiverRequests(),
      ]);
      setCaregivers([...linked].sort((a, b) => a.name.localeCompare(b.name)));
      setRequests(sortRequests(sent));
      setError(null);
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudieron cargar tus tutores.');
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

  function confirmRemove(caregiver: UserSummary) {
    Alert.alert(
      'Quitar tutor',
      `¿Quitar a ${caregiver.name} como tutor? Va a dejar de ver y gestionar tus tratamientos y tus tomas.`,
      [
        { text: 'Volver', style: 'cancel' },
        { text: 'Quitar', style: 'destructive', onPress: () => handleRemove(caregiver) },
      ],
    );
  }

  async function handleRemove(caregiver: UserSummary) {
    if (!user) {
      return;
    }
    setBusyId(caregiver.id);
    try {
      await removeCaregiverLink(caregiver.id, user.id);
      setCaregivers((current) => current.filter((item) => item.id !== caregiver.id));
    } catch (e) {
      Alert.alert('No se pudo quitar', e instanceof ApiError ? e.message : 'Intentá de nuevo.');
    } finally {
      setBusyId(null);
    }
  }

  function confirmCancelRequest(request: OutgoingCaregiverRequest) {
    Alert.alert(
      'Cancelar solicitud',
      `¿Cancelar la solicitud que le enviaste a ${request.caregiverName}?`,
      [
        { text: 'Volver', style: 'cancel' },
        {
          text: 'Cancelar solicitud',
          style: 'destructive',
          onPress: () => handleCancelRequest(request),
        },
      ],
    );
  }

  async function handleCancelRequest(request: OutgoingCaregiverRequest) {
    setBusyId(request.caregiverId);
    try {
      await cancelCaregiverRequest(request.caregiverId);
      setRequests((current) => current.filter((item) => item.caregiverId !== request.caregiverId));
    } catch (e) {
      Alert.alert('No se pudo cancelar', e instanceof ApiError ? e.message : 'Intentá de nuevo.');
    } finally {
      setBusyId(null);
    }
  }

  async function handleResendRequest(request: OutgoingCaregiverRequest) {
    setBusyId(request.caregiverId);
    try {
      await sendCaregiverRequest(request.caregiverId);
      await load();
      Alert.alert('Solicitud enviada', `${request.caregiverName} la va a ver en su cuenta.`);
    } catch (e) {
      Alert.alert('No se pudo enviar', e instanceof ApiError ? e.message : 'Intentá de nuevo.');
    } finally {
      setBusyId(null);
    }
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
        data={caregivers}
        persistentScrollbar
        keyExtractor={(caregiver) => caregiver.id}
        refreshing={refreshing}
        onRefresh={handleRefresh}
        contentContainerStyle={styles.list}
        ListHeaderComponent={
          <View style={styles.header}>
            <Text style={styles.title}>Mis tutores</Text>
            <Text style={styles.subtitle}>
              Pueden ver y gestionar tus tratamientos y tus tomas. No ven tus citas ni tu historial
              médico.
            </Text>
            <View style={styles.addButton}>
              <AppButton
                title="Agregar tutor"
                onPress={() => navigation.navigate('AddCaregiver')}
              />
            </View>
            {requests.length > 0 ? (
              <>
                <Text style={styles.sectionTitle}>Solicitudes enviadas</Text>
                <View style={styles.requests}>
                  {requests.map((request) => (
                    <SentCaregiverRequestCard
                      key={request.caregiverId}
                      request={request}
                      busy={busyId === request.caregiverId}
                      onCancel={() => confirmCancelRequest(request)}
                      onResend={() => handleResendRequest(request)}
                    />
                  ))}
                </View>
                <Text style={styles.sectionTitle}>Tus tutores</Text>
              </>
            ) : null}
          </View>
        }
        ListEmptyComponent={
          <EmptyState icon="people-outline" message="Todavía no tenés tutores." />
        }
        renderItem={({ item }) => (
          <View style={styles.card}>
            <Text style={styles.name}>{item.name}</Text>
            <Text style={styles.email}>{item.email}</Text>
            <View style={styles.actions}>
              <AppButton
                title="Quitar tutor"
                variant="danger"
                loading={busyId === item.id}
                onPress={() => confirmRemove(item)}
              />
            </View>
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
  header: {
    gap: 4,
  },
  title: {
    fontSize: 28,
    fontWeight: 'bold',
    color: colors.text,
  },
  subtitle: {
    fontSize: 15,
    color: colors.textSecondary,
  },
  addButton: {
    marginTop: 12,
  },
  sectionTitle: {
    marginTop: 16,
    marginBottom: 4,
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
    gap: 2,
    borderRadius: 12,
    borderWidth: 1,
    borderColor: colors.border,
    backgroundColor: colors.surface,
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
  actions: {
    marginTop: 10,
  },
});
