import { Ionicons } from '@expo/vector-icons';
import { useFocusEffect } from '@react-navigation/native';
import { useCallback, useEffect, useState, type ComponentProps } from 'react';
import { Alert, Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';
import AppButton from '../components/AppButton';
import DoctorRequestFields from '../components/DoctorRequestFields';
import Screen from '../components/Screen';
import { useAuth } from '../context/AuthContext';
import { useDoctorRequestNotice } from '../context/DoctorRequestNoticeContext';
import { ApiError } from '../services/api';
import { requestDoctor } from '../services/users';
import { colors, type ColorName } from '../theme/colors';
import { fieldError } from '../theme/typography';
import type { DoctorLicense, DoctorRequestStatus } from '../types/api';
import { formatDate } from '../utils/dates';
import {
  EMPTY_DOCTOR_REQUEST_FORM,
  describeLicense,
  toDoctorLicense,
  toDoctorRequestForm,
  validateDoctorRequest,
  type DoctorRequestErrors,
} from '../utils/doctorRequest';

type StatusInfo = {
  title: string;
  description: string;
  icon: ComponentProps<typeof Ionicons>['name'];
  color: ColorName;
  background: ColorName;
};

const STATUS_INFO: Record<DoctorRequestStatus, StatusInfo> = {
  PENDING: {
    title: 'Tu pedido está en revisión',
    description:
      'Estamos verificando tu matrícula. Mientras tanto seguís usando la app como paciente.',
    icon: 'time-outline',
    color: 'warning',
    background: 'warningBackground',
  },
  REJECTED: {
    title: 'No pudimos aprobar tu pedido',
    description: 'Revisá que tus datos sean correctos y volvé a enviarlo.',
    icon: 'close-circle-outline',
    color: 'error',
    background: 'errorBackground',
  },
  APPROVED: {
    title: 'Tu pedido fue aprobado',
    description: 'En un momento vas a ver las pantallas de médico.',
    icon: 'checkmark-circle-outline',
    color: 'success',
    background: 'successBackground',
  },
};

type RequestStatusBannerProps = {
  status: DoctorRequestStatus;
  rejectionReason?: string | null;
};

function RequestStatusBanner({ status, rejectionReason }: RequestStatusBannerProps) {
  const { title, description, icon, color, background } = STATUS_INFO[status];
  const reason = status === 'REJECTED' ? rejectionReason?.trim() : undefined;
  return (
    <View style={[styles.status, { backgroundColor: colors[background] }]}>
      <Ionicons name={icon} size={28} color={colors[color]} />
      <View style={styles.statusBody}>
        <Text style={styles.statusTitle}>{title}</Text>
        {reason ? (
          <Text style={styles.statusText}>
            <Text style={styles.reasonLabel}>Motivo: </Text>
            {reason}
          </Text>
        ) : null}
        <Text style={styles.statusText}>{description}</Text>
      </View>
    </View>
  );
}

export default function DoctorRequestScreen() {
  const { user, reloadUser } = useAuth();
  const { hasRejectionNotice, markRejectionSeen } = useDoctorRequestNotice();
  const [isEditing, setIsEditing] = useState(false);
  const [form, setForm] = useState(EMPTY_DOCTOR_REQUEST_FORM);
  const [fieldErrors, setFieldErrors] = useState<DoctorRequestErrors>({});
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  useFocusEffect(
    useCallback(() => {
      reloadUser().catch(() => undefined);
    }, [reloadUser]),
  );

  useEffect(() => {
    if (hasRejectionNotice) {
      markRejectionSeen();
    }
  }, [hasRejectionNotice, markRejectionSeen]);

  if (!user || user.role !== 'PATIENT') {
    return null;
  }

  const request = user.doctorRequest ?? null;

  function startEditing() {
    if (request) {
      setForm(toDoctorRequestForm(request));
    }
    setFieldErrors({});
    setError(null);
    setIsEditing(true);
  }

  function stopEditing() {
    setForm(EMPTY_DOCTOR_REQUEST_FORM);
    setFieldErrors({});
    setError(null);
    setIsEditing(false);
  }

  function confirmSubmit() {
    const errors = validateDoctorRequest(form);
    setFieldErrors(errors);
    if (Object.keys(errors).length > 0) {
      return;
    }
    const license = toDoctorLicense(form);
    Alert.alert(
      '¿Los datos son correctos?',
      `Especialidad: ${license.specialty}\n${describeLicense(license)}`,
      [
        { text: 'Corregir', style: 'cancel' },
        { text: 'Enviar', onPress: () => handleSubmit(license) },
      ],
    );
  }

  async function handleSubmit(license: DoctorLicense) {
    setError(null);
    setSaving(true);
    try {
      await requestDoctor(license);
    } catch (e) {
      setError(
        e instanceof ApiError ? e.message : 'No se pudo enviar el pedido. Intentá de nuevo.',
      );
      setSaving(false);
      return;
    }
    await reloadUser().catch(() => undefined);
    setSaving(false);
    stopEditing();
    Alert.alert('Pedido enviado', 'Podés ver cómo va tu pedido en esta misma pantalla.');
  }

  return (
    <Screen hasHeader>
      <ScrollView
        contentContainerStyle={styles.container}
        keyboardShouldPersistTaps="handled"
        persistentScrollbar
      >
        <Text style={styles.title}>Quiero ser médico</Text>
        {isEditing || !request ? (
          <>
            <Text style={styles.intro}>
              Completá los datos de tu matrícula. Los vamos a verificar y, si están bien, tu cuenta
              pasa a ser de médico. Mientras tanto seguís usando la app como paciente.
            </Text>
            <View style={styles.warning}>
              <Ionicons name="alert-circle-outline" size={24} color={colors.warning} />
              <Text style={styles.warningText}>
                Si te aprueban, tu cuenta pasa a ser solo de médico: se cancelan tus citas como
                paciente, se quitan tus tutores y dejás de ver tus tratamientos y tus tomas en la
                app.
              </Text>
            </View>
            {request?.status === 'PENDING' ? (
              <Text style={styles.intro}>
                Si corregís los datos, tu pedido se vuelve a revisar con los datos nuevos.
              </Text>
            ) : null}
            <DoctorRequestFields value={form} onChange={setForm} errors={fieldErrors} />
            {error ? <Text style={styles.error}>{error}</Text> : null}
            <AppButton title="Enviar pedido" onPress={confirmSubmit} loading={saving} />
            {request ? (
              <Pressable style={styles.cancel} onPress={stopEditing} accessibilityRole="button">
                <Text style={styles.cancelText}>Volver sin cambios</Text>
              </Pressable>
            ) : null}
          </>
        ) : (
          <>
            <RequestStatusBanner
              status={request.status}
              rejectionReason={request.rejectionReason}
            />
            <View style={styles.details}>
              <Text style={styles.detailLabel}>Especialidad</Text>
              <Text style={styles.detailValue}>{request.specialty}</Text>
              <Text style={styles.detailLabel}>Matrícula</Text>
              <Text style={styles.detailValue}>{describeLicense(request)}</Text>
              <Text style={styles.detailLabel}>Enviado el</Text>
              <Text style={styles.detailValue}>{formatDate(request.requestedAt)}</Text>
            </View>
            {request.status !== 'APPROVED' ? (
              <AppButton
                title={request.status === 'PENDING' ? 'Corregir mis datos' : 'Corregir y reenviar'}
                onPress={startEditing}
              />
            ) : null}
          </>
        )}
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
  error: fieldError,
  warning: {
    flexDirection: 'row',
    alignItems: 'flex-start',
    gap: 8,
    padding: 14,
    borderRadius: 12,
    backgroundColor: colors.warningBackground,
  },
  warningText: {
    flex: 1,
    fontSize: 16,
    color: colors.text,
  },
  cancel: {
    alignSelf: 'center',
    minHeight: 44,
    justifyContent: 'center',
  },
  cancelText: {
    fontSize: 16,
    fontWeight: '600',
    color: colors.primary,
  },
  status: {
    flexDirection: 'row',
    alignItems: 'flex-start',
    gap: 10,
    padding: 14,
    borderRadius: 12,
  },
  statusBody: {
    flex: 1,
    gap: 4,
  },
  statusTitle: {
    fontSize: 18,
    fontWeight: 'bold',
    color: colors.text,
  },
  statusText: {
    fontSize: 16,
    color: colors.text,
  },
  reasonLabel: {
    fontWeight: 'bold',
  },
  details: {
    gap: 4,
    padding: 14,
    borderWidth: 1,
    borderColor: colors.border,
    borderRadius: 12,
    backgroundColor: colors.surface,
  },
  detailLabel: {
    marginTop: 6,
    fontSize: 15,
    color: colors.textSecondary,
  },
  detailValue: {
    fontSize: 17,
    fontWeight: '600',
    color: colors.text,
  },
});
