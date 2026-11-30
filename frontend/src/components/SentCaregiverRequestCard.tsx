import { Ionicons } from '@expo/vector-icons';
import { Pressable, StyleSheet, Text, View } from 'react-native';
import AppButton from './AppButton';
import { colors } from '../theme/colors';
import type { OutgoingCaregiverRequest } from '../types/api';
import { formatDate } from '../utils/dates';

type SentCaregiverRequestCardProps = {
  request: OutgoingCaregiverRequest;
  busy: boolean;
  onCancel: () => void;
  onResend: () => void;
};

export default function SentCaregiverRequestCard({
  request,
  busy,
  onCancel,
  onResend,
}: SentCaregiverRequestCardProps) {
  const isPending = request.status === 'PENDING';
  return (
    <View style={styles.card}>
      <Text style={styles.name}>{request.caregiverName}</Text>
      <View style={styles.status}>
        <Ionicons
          name={isPending ? 'time-outline' : 'close-circle-outline'}
          size={22}
          color={isPending ? colors.warning : colors.error}
        />
        <Text style={styles.statusText}>
          {isPending ? 'Esperando que acepte' : 'No aceptó tu solicitud'}
        </Text>
      </View>
      <Text style={styles.date}>Enviada el {formatDate(request.requestedAt)}</Text>
      {isPending ? (
        <Pressable
          style={styles.cancel}
          onPress={onCancel}
          disabled={busy}
          accessibilityRole="button"
        >
          <Text style={styles.cancelText}>Cancelar solicitud</Text>
        </Pressable>
      ) : (
        <View style={styles.actions}>
          <AppButton title="Volver a enviar" onPress={onResend} loading={busy} />
        </View>
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  card: {
    padding: 16,
    gap: 4,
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
  status: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 6,
  },
  statusText: {
    fontSize: 16,
    color: colors.text,
  },
  date: {
    fontSize: 15,
    color: colors.textSecondary,
  },
  cancel: {
    alignSelf: 'flex-start',
    minHeight: 44,
    justifyContent: 'center',
  },
  cancelText: {
    fontSize: 15,
    fontWeight: '600',
    color: colors.error,
  },
  actions: {
    marginTop: 10,
  },
});
