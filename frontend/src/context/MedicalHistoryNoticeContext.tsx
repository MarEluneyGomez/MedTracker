import { createContext, useCallback, useContext, useEffect, useState, type ReactNode } from 'react';
import { AppState } from 'react-native';
import { getMedicalHistory } from '../services/medicalHistory';
import { loadSeenHistoryIds, saveSeenHistoryIds } from '../services/medicalHistoryNotice';
import type { MedicalHistory } from '../types/api';
import { useAuth } from './AuthContext';

type MedicalHistoryNoticeValue = {
  unseenHistoryCount: number;
  markHistorySeen: (records: MedicalHistory[]) => Promise<Set<string>>;
};

const MedicalHistoryNoticeContext = createContext<MedicalHistoryNoticeValue>({
  unseenHistoryCount: 0,
  markHistorySeen: async () => new Set(),
});

export function MedicalHistoryNoticeProvider({ children }: { children: ReactNode }) {
  const { user } = useAuth();
  const [unseenHistoryCount, setUnseenHistoryCount] = useState(0);
  const userId = user?.id;

  useEffect(() => {
    if (!userId) {
      return;
    }
    const patientId = userId;

    async function refresh() {
      const records = await getMedicalHistory(patientId);
      const ids = records.map((record) => record.id);
      const seen = await loadSeenHistoryIds(patientId);
      if (seen === null) {
        await saveSeenHistoryIds(patientId, ids);
        setUnseenHistoryCount(0);
        return;
      }
      const seenIds = new Set(seen);
      setUnseenHistoryCount(ids.filter((id) => !seenIds.has(id)).length);
    }

    refresh().catch(() => undefined);
    const subscription = AppState.addEventListener('change', (state) => {
      if (state === 'active') {
        refresh().catch(() => undefined);
      }
    });
    return () => subscription.remove();
  }, [userId]);

  const markHistorySeen = useCallback(
    async (records: MedicalHistory[]) => {
      if (!userId) {
        return new Set<string>();
      }
      const seen = await loadSeenHistoryIds(userId);
      const seenIds = new Set(seen ?? []);
      const newIds =
        seen === null
          ? new Set<string>()
          : new Set(records.map((record) => record.id).filter((id) => !seenIds.has(id)));
      records.forEach((record) => seenIds.add(record.id));
      await saveSeenHistoryIds(userId, [...seenIds]).catch(() => undefined);
      setUnseenHistoryCount(0);
      return newIds;
    },
    [userId],
  );

  return (
    <MedicalHistoryNoticeContext.Provider value={{ unseenHistoryCount, markHistorySeen }}>
      {children}
    </MedicalHistoryNoticeContext.Provider>
  );
}

export function useMedicalHistoryNotice() {
  return useContext(MedicalHistoryNoticeContext);
}
