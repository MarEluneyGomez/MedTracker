import { Image, Pressable, StyleSheet, Text, View } from 'react-native';
import { useNavigation } from '@react-navigation/native';
import type { NativeStackNavigationProp } from '@react-navigation/native-stack';
import type { ProfileStackParamList } from '../navigation/types';
import AppButton from '../components/AppButton';
import Screen from '../components/Screen';
import { useAuth } from '../context/AuthContext';
import { useDoctorRequestNotice } from '../context/DoctorRequestNoticeContext';
import { useMedicalHistoryNotice } from '../context/MedicalHistoryNoticeContext';
import { colors } from '../theme/colors';
import { UserRole } from '../types/api';
import { describeLicense } from '../utils/doctorRequest';

const ROLE_LABELS: Record<UserRole, string> = {
  PATIENT: 'Paciente',
  CAREGIVER: 'Tutor',
  DOCTOR: 'Médico',
};

export default function ProfileScreen() {
  const { user, signOut } = useAuth();
  const { hasRejectionNotice } = useDoctorRequestNotice();
  const { unseenHistoryCount } = useMedicalHistoryNotice();
  const navigation = useNavigation<NativeStackNavigationProp<ProfileStackParamList>>();

  if (!user) {
    return null;
  }

  const approvedLicense =
    user.role === 'DOCTOR' && user.doctorRequest?.status === 'APPROVED' ? user.doctorRequest : null;

  return (
    <Screen>
      <View style={styles.container}>
        <Image source={require('../../assets/icon.png')} style={styles.icon} />
        <Text style={styles.title}>{user?.name}</Text>
        <Text style={styles.subtitle}>Rol: {ROLE_LABELS[user.role]}</Text>
        <Text style={styles.subtitle}>Mail: {user?.email}</Text>
        {approvedLicense ? (
          <>
            <Text style={styles.subtitle}>Especialidad: {approvedLicense.specialty}</Text>
            <Text style={styles.subtitle}>{describeLicense(approvedLicense)}</Text>
          </>
        ) : null}
        <View style={styles.actions}>
          {user.role === 'PATIENT' ? (
            <AppButton
              title="Mi historial médico"
              onPress={() => navigation.navigate('MedicalHistory')}
              hasNotice={unseenHistoryCount > 0}
            />
          ) : null}
          {user.role === 'PATIENT' ? (
            <AppButton title="Mis tutores" onPress={() => navigation.navigate('Caregivers')} />
          ) : null}
          {user.role === 'PATIENT' ? (
            <AppButton
              title="Quiero ser médico"
              onPress={() => navigation.navigate('DoctorRequest')}
              hasNotice={hasRejectionNotice}
            />
          ) : null}
          <AppButton title="Cerrar sesión" variant="danger" onPress={signOut} />
        </View>
      </View>
      {user.role !== 'DOCTOR' ? (
        <Pressable
          style={styles.deleteAccount}
          onPress={() => navigation.navigate('DeactivateAccount')}
          accessibilityRole="button"
        >
          <Text style={styles.deleteAccountText}>Eliminar mi cuenta</Text>
        </Pressable>
      ) : null}
    </Screen>
  );
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
    justifyContent: 'center',
    alignItems: 'center',
  },
  icon: {
    width: 96,
    height: 96,
    marginBottom: 16,
    borderRadius: 22,
  },
  title: {
    fontSize: 24,
    fontWeight: 'bold',
    color: colors.text,
  },
  subtitle: {
    marginTop: 8,
    fontSize: 16,
    color: colors.textSecondary,
  },
  actions: {
    marginTop: 32,
    gap: 12,
  },
  deleteAccount: {
    alignSelf: 'center',
    minHeight: 44,
    justifyContent: 'center',
    marginBottom: 16,
  },
  deleteAccountText: {
    fontSize: 14,
    color: colors.error,
    textDecorationLine: 'underline',
  },
});
