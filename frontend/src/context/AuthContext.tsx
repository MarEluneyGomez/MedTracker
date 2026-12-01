import * as Notifications from 'expo-notifications';
import { createContext, useCallback, useContext, useEffect, useState, type ReactNode } from 'react';
import { Alert, AppState } from 'react-native';
import {
  ApiError,
  UNAUTHORIZED,
  renewSessionNow,
  setAuthToken,
  setSessionRenewer,
} from '../services/api';
import { clearCache } from '../services/cache';
import { clearPendingDoseActions } from '../services/pendingDoseActions';
import { cancelDoseNotifications } from '../services/doseNotifications';
import { DOCTOR_REQUEST_PUSH, notificationDataOf } from '../services/notifications';
import { markOnline } from '../services/connection';
import {
  clearSession,
  loadSession,
  login,
  logout,
  refreshSession,
  register,
  saveSession,
  type RegisterData,
  type Session,
} from '../services/auth';
import { getOwnProfile } from '../services/users';
import type { User } from '../types/api';

type AuthContextValue = {
  user: User | null;
  isRestoring: boolean;
  signIn: (email: string, password: string) => Promise<void>;
  signUp: (data: RegisterData) => Promise<void>;
  signOut: () => Promise<void>;
  reloadUser: () => Promise<void>;
};

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<User | null>(null);
  const [isRestoring, setIsRestoring] = useState(true);

  useEffect(() => {
    async function restore() {
      const saved = await loadSession();
      // Las sesiones guardadas antes de la sesión renovable no tienen refresh token: se pide login
      if (saved?.refreshToken) {
        startSession(saved);
        reloadUser().catch(() => undefined);
      } else {
        await clearSession();
      }
      setIsRestoring(false);
    }
    restore();
  }, []);

  useEffect(() => {
    setSessionRenewer(renewSession);
    return () => setSessionRenewer(null);
  }, []);

  const role = user?.role;
  useEffect(() => {
    if (role && role !== 'PATIENT') {
      cancelDoseNotifications();
    }
  }, [role]);

  function startSession(session: Session) {
    setAuthToken(session.token);
    setUser(session.user);
  }

  async function renewSession(): Promise<string | null> {
    const saved = await loadSession();
    if (!saved) {
      return null;
    }
    try {
      const session = await refreshSession(saved.refreshToken);
      await saveSession(session);
      startSession(session);
      return session.token;
    } catch (e) {
      // Sin conexión no se cierra la sesión: el pedido falla y se puede reintentar
      if (!(e instanceof ApiError) || e.status !== UNAUTHORIZED) {
        throw e;
      }
      await signOut();
      Alert.alert('Tu sesión expiró', 'Volvé a iniciar sesión para seguir usando la app.');
      return null;
    }
  }

  const reloadUser = useCallback(async () => {
    const saved = await loadSession();
    if (!saved) {
      return;
    }
    const profile = await getOwnProfile(saved.user.id);
    if (profile.role !== saved.user.role) {
      await renewSessionNow();
      return;
    }
    const current = await loadSession();
    if (current) {
      await saveSession({ ...current, user: profile });
      setUser(profile);
    }
  }, []);

  useEffect(() => {
    const subscription = AppState.addEventListener('change', (state) => {
      if (state === 'active') {
        reloadUser().catch(() => undefined);
      }
    });
    return () => subscription.remove();
  }, [reloadUser]);

  useEffect(() => {
    const subscription = Notifications.addNotificationReceivedListener((notification) => {
      if (notificationDataOf(notification).type === DOCTOR_REQUEST_PUSH) {
        reloadUser().catch(() => undefined);
      }
    });
    return () => subscription.remove();
  }, [reloadUser]);

  async function signIn(email: string, password: string) {
    const session = await login(email, password);
    await saveSession(session);
    startSession(session);
  }

  async function signUp(data: RegisterData) {
    await register(data);
    await signIn(data.email, data.password);
  }

  async function signOut() {
    setAuthToken(null);
    setUser(null);
    const saved = await loadSession();
    await clearSession();
    await clearCache();
    await cancelDoseNotifications();
    await clearPendingDoseActions();
    markOnline();

    // Si no se puede avisar al servidor, el refresh token vence solo
    if (saved) {
      logout(saved.refreshToken).catch(() => undefined);
    }
  }

  return (
    <AuthContext.Provider value={{ user, isRestoring, signIn, signUp, signOut, reloadUser }}>
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth() {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error('useAuth tiene que usarse dentro de AuthProvider');
  }
  return context;
}
