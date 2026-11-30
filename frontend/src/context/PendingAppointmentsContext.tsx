import { createContext, useCallback, useContext, useEffect, useState, type ReactNode } from 'react';
import { AppState } from 'react-native';
import { getAppointments } from '../services/appointments';
import type { MedicalAppointment } from '../types/api';
import { countAwaitingConfirmation } from '../utils/appointments';

type PendingAppointmentsValue = {
  awaitingConfirmationCount: number;
  reportAppointments: (appointments: MedicalAppointment[]) => void;
};

const PendingAppointmentsContext = createContext<PendingAppointmentsValue>({
  awaitingConfirmationCount: 0,
  reportAppointments: () => undefined,
});

export function PendingAppointmentsProvider({ children }: { children: ReactNode }) {
  const [awaitingConfirmationCount, setAwaitingConfirmationCount] = useState(0);

  const reportAppointments = useCallback((appointments: MedicalAppointment[]) => {
    setAwaitingConfirmationCount(countAwaitingConfirmation(appointments, new Date()));
  }, []);

  useEffect(() => {
    function refresh() {
      getAppointments()
        .then(reportAppointments)
        .catch(() => undefined);
    }
    refresh();
    const subscription = AppState.addEventListener('change', (state) => {
      if (state === 'active') {
        refresh();
      }
    });
    return () => subscription.remove();
  }, [reportAppointments]);

  return (
    <PendingAppointmentsContext.Provider value={{ awaitingConfirmationCount, reportAppointments }}>
      {children}
    </PendingAppointmentsContext.Provider>
  );
}

export function usePendingAppointments() {
  return useContext(PendingAppointmentsContext);
}
