import { Pressable, StyleSheet, Text, View } from 'react-native';
import AppButton from './AppButton';
import { colors } from '../theme/colors';
import type { IncomingCaregiverRequest } from '../types/api';
import { formatDate } from '../utils/dates';

type IncomingCaregiverRequestCardProps = {
  request: IncomingCaregiverRequest;
  busy: boolean;
  onAccept: () => void;
  onReject: () => void;
};

export default function IncomingCaregiverRequestCard({
  request,
  busy,
  onAccept,
  onReject,
}: IncomingCaregiverRequestCardProps) {
  return (
    <View style={styles.card}>
      <Text style={styles.name}>{request.patientName}</Text>
      <Text style={styles.text}>Te pidió que seas su tutor.</Text>
      <Text style={styles.date}>Enviada el {formatDate(request.requestedAt)}</Text>
      <Text style={styles.text}>
        Si aceptás, vas a poder ver y gestionar sus tratamientos y sus tomas.
      </Text>
      <View style={styles.actions}>
        <AppButton title="Aceptar" onPress={onAccept} loading={busy} />
      </View>
      <Pressable
        style={styles.reject}
        onPress={onReject}
        disabled={busy}
        accessibilityRole="button"
      >
        <Text style={styles.rejectText}>Rechazar</Text>
      </Pressable>
    </View>
  );
}

const styles = StyleSheet.create({
  card: {
    padding: 16,
    gap: 4,
    borderRadius: 12,
    borderWidth: 2,
    borderColor: colors.primary,
    backgroundColor: colors.surface,
  },
  name: {
    fontSize: 18,
    fontWeight: '600',
    color: colors.text,
  },
  text: {
    fontSize: 16,
    color: colors.text,
  },
  date: {
    fontSize: 15,
    color: colors.textSecondary,
  },
  actions: {
    marginTop: 10,
  },
  reject: {
    alignSelf: 'center',
    minHeight: 44,
    justifyContent: 'center',
  },
  rejectText: {
    fontSize: 16,
    fontWeight: '600',
    color: colors.error,
  },
});
