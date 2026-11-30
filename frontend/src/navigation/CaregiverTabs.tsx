import { Ionicons } from '@expo/vector-icons';
import { createBottomTabNavigator } from '@react-navigation/bottom-tabs';
import {
  IncomingCaregiverRequestsProvider,
  useIncomingCaregiverRequests,
} from '../context/IncomingCaregiverRequestsContext';
import { useOpenPatientOnCaregiverNotificationTap } from '../hooks/useOpenPatientOnCaregiverNotificationTap';
import { usePushTokenRegistration } from '../hooks/usePushTokenRegistration';
import ProfileStack from './ProfileStack';
import PatientsScreen from '../screens/PatientsScreen';
import { colors } from '../theme/colors';

const Tab = createBottomTabNavigator();

export default function CaregiverTabs() {
  return (
    <IncomingCaregiverRequestsProvider>
      <CaregiverTabNavigator />
    </IncomingCaregiverRequestsProvider>
  );
}

function CaregiverTabNavigator() {
  usePushTokenRegistration();
  useOpenPatientOnCaregiverNotificationTap();
  const { incomingCount } = useIncomingCaregiverRequests();
  return (
    <Tab.Navigator
      screenOptions={{
        headerShown: false,
        tabBarActiveTintColor: colors.primary,
        tabBarInactiveTintColor: colors.textSecondary,
      }}
    >
      <Tab.Screen
        name="Patients"
        component={PatientsScreen}
        options={{
          title: 'Pacientes',
          tabBarBadge: incomingCount > 0 ? incomingCount : undefined,
          tabBarAccessibilityLabel:
            incomingCount > 0
              ? `Pacientes, ${incomingCount} ${incomingCount === 1 ? 'solicitud nueva' : 'solicitudes nuevas'}`
              : undefined,
          tabBarIcon: ({ color, size }) => (
            <Ionicons name="people-outline" color={color} size={size} />
          ),
        }}
      />
      <Tab.Screen
        name="Profile"
        component={ProfileStack}
        options={{
          title: 'Perfil',
          tabBarIcon: ({ color, size }) => (
            <Ionicons name="person-outline" color={color} size={size} />
          ),
        }}
      />
    </Tab.Navigator>
  );
}
