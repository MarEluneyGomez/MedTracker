import { useNavigation } from '@react-navigation/native';
import type { NativeStackNavigationProp } from '@react-navigation/native-stack';
import * as Notifications from 'expo-notifications';
import { useEffect } from 'react';
import type { CaregiverStackParamList } from '../navigation/types';
import { getUserSummary } from '../services/users';

const CAREGIVER_DOSE_REMINDER = 'DOSE_REMINDER_CAREGIVER';

function patientIdFrom(response: Notifications.NotificationResponse): string | null {
  const { content, trigger } = response.notification.request;
  const pushData = trigger && 'remoteMessage' in trigger ? trigger.remoteMessage?.data : undefined;
  const data: Record<string, unknown> = { ...pushData, ...content.data };
  if (data.type !== CAREGIVER_DOSE_REMINDER || typeof data.patientId !== 'string') {
    return null;
  }
  return data.patientId;
}

export function useOpenPatientOnCaregiverNotificationTap() {
  const navigation = useNavigation<NativeStackNavigationProp<CaregiverStackParamList>>();
  const response = Notifications.useLastNotificationResponse();

  useEffect(() => {
    if (!response) {
      return;
    }
    Notifications.clearLastNotificationResponse();
    const patientId = patientIdFrom(response);
    if (!patientId) {
      return;
    }
    getUserSummary(patientId)
      .then((patient) =>
        navigation.navigate('PatientDetail', { patientId, patientName: patient.name }),
      )
      .catch(() => navigation.navigate('CaregiverHome'));
  }, [response, navigation]);
}
