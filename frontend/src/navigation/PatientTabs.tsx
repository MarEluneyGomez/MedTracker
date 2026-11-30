import { Ionicons } from '@expo/vector-icons';
import { createBottomTabNavigator } from '@react-navigation/bottom-tabs';
import HistoryScreen from '../screens/HistoryScreen';
import AppointmentsStack from './AppointmentsStack';
import ProfileStack from './ProfileStack';
import TodayScreen from '../screens/TodayScreen';
import { colors } from '../theme/colors';
import {
  DoctorRequestNoticeProvider,
  useDoctorRequestNotice,
} from '../context/DoctorRequestNoticeContext';
import {
  MedicalHistoryNoticeProvider,
  useMedicalHistoryNotice,
} from '../context/MedicalHistoryNoticeContext';
import {
  PendingAppointmentsProvider,
  usePendingAppointments,
} from '../context/PendingAppointmentsContext';
import TreatmentsStack from './TreatmentsStack';
import { useDoseNotificationsSync } from '../hooks/useDoseNotificationsSync';
import { useOpenTodayOnNotificationTap } from '../hooks/useOpenTodayOnNotificationTap';
import { usePushTokenRegistration } from '../hooks/usePushTokenRegistration';

const Tab = createBottomTabNavigator();

export default function PatientTabs() {
  return (
    <DoctorRequestNoticeProvider>
      <MedicalHistoryNoticeProvider>
        <PendingAppointmentsProvider>
          <PatientTabNavigator />
        </PendingAppointmentsProvider>
      </MedicalHistoryNoticeProvider>
    </DoctorRequestNoticeProvider>
  );
}

function PatientTabNavigator() {
  useDoseNotificationsSync();
  useOpenTodayOnNotificationTap();
  usePushTokenRegistration();
  const { hasRejectionNotice } = useDoctorRequestNotice();
  const { awaitingConfirmationCount } = usePendingAppointments();
  const { unseenHistoryCount } = useMedicalHistoryNotice();
  const profileNoticeCount = unseenHistoryCount + (hasRejectionNotice ? 1 : 0);
  return (
    <Tab.Navigator
      screenOptions={{
        headerShown: false,
        tabBarActiveTintColor: colors.primary,
        tabBarInactiveTintColor: colors.textSecondary,
      }}
    >
      <Tab.Screen
        name="Today"
        component={TodayScreen}
        options={{
          title: 'Hoy',
          tabBarIcon: ({ color, size }) => (
            <Ionicons name="today-outline" color={color} size={size} />
          ),
        }}
      />

      <Tab.Screen
        name="Treatments"
        component={TreatmentsStack}
        options={{
          title: 'Tratamientos',
          tabBarIcon: ({ color, size }) => (
            <Ionicons name="medkit-outline" color={color} size={size} />
          ),
        }}
      />

      <Tab.Screen
        name="History"
        component={HistoryScreen}
        options={{
          title: 'Historial',
          tabBarIcon: ({ color, size }) => (
            <Ionicons name="stats-chart-outline" color={color} size={size} />
          ),
        }}
      />

      <Tab.Screen
        name="Appointments"
        component={AppointmentsStack}
        options={{
          title: 'Citas',
          tabBarBadge: awaitingConfirmationCount > 0 ? awaitingConfirmationCount : undefined,
          tabBarAccessibilityLabel:
            awaitingConfirmationCount > 0
              ? `Citas, ${awaitingConfirmationCount} por confirmar`
              : undefined,
          tabBarIcon: ({ color, size }) => (
            <Ionicons name="calendar-outline" color={color} size={size} />
          ),
        }}
      />

      <Tab.Screen
        name="Profile"
        component={ProfileStack}
        options={{
          title: 'Perfil',
          tabBarBadge: profileNoticeCount > 0 ? profileNoticeCount : undefined,
          tabBarAccessibilityLabel:
            profileNoticeCount > 0
              ? `Perfil, tenés ${profileNoticeCount === 1 ? 'un aviso' : `${profileNoticeCount} avisos`}`
              : undefined,
          tabBarIcon: ({ color, size }) => (
            <Ionicons name="person-outline" color={color} size={size} />
          ),
        }}
      />
    </Tab.Navigator>
  );
}
