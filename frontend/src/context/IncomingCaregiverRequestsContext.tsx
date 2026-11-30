import { createContext, useCallback, useContext, useEffect, useState, type ReactNode } from 'react';
import { AppState } from 'react-native';
import { getIncomingCaregiverRequests } from '../services/caregiverRequests';
import type { IncomingCaregiverRequest } from '../types/api';

type IncomingCaregiverRequestsValue = {
  incomingCount: number;
  reportIncomingRequests: (requests: IncomingCaregiverRequest[]) => void;
};

const IncomingCaregiverRequestsContext = createContext<IncomingCaregiverRequestsValue>({
  incomingCount: 0,
  reportIncomingRequests: () => undefined,
});

export function IncomingCaregiverRequestsProvider({ children }: { children: ReactNode }) {
  const [incomingCount, setIncomingCount] = useState(0);

  const reportIncomingRequests = useCallback((requests: IncomingCaregiverRequest[]) => {
    setIncomingCount(requests.length);
  }, []);

  useEffect(() => {
    function refresh() {
      getIncomingCaregiverRequests()
        .then(reportIncomingRequests)
        .catch(() => undefined);
    }
    refresh();
    const subscription = AppState.addEventListener('change', (state) => {
      if (state === 'active') {
        refresh();
      }
    });
    return () => subscription.remove();
  }, [reportIncomingRequests]);

  return (
    <IncomingCaregiverRequestsContext.Provider value={{ incomingCount, reportIncomingRequests }}>
      {children}
    </IncomingCaregiverRequestsContext.Provider>
  );
}

export function useIncomingCaregiverRequests() {
  return useContext(IncomingCaregiverRequestsContext);
}
