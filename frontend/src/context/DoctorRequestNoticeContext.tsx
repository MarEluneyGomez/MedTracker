import { createContext, useCallback, useContext, useEffect, useState, type ReactNode } from 'react';
import { loadSeenRejection, saveSeenRejection } from '../services/doctorRequestNotice';
import { useAuth } from './AuthContext';

type DoctorRequestNoticeValue = {
  hasRejectionNotice: boolean;
  markRejectionSeen: () => void;
};

const DoctorRequestNoticeContext = createContext<DoctorRequestNoticeValue>({
  hasRejectionNotice: false,
  markRejectionSeen: () => undefined,
});

export function DoctorRequestNoticeProvider({ children }: { children: ReactNode }) {
  const { user } = useAuth();
  const [seenRequestedAt, setSeenRequestedAt] = useState<string | null | undefined>(undefined);
  const userId = user?.id;
  const rejectedAt =
    user?.doctorRequest?.status === 'REJECTED' ? user.doctorRequest.requestedAt : null;

  useEffect(() => {
    if (!userId) {
      return;
    }
    loadSeenRejection(userId).then(setSeenRequestedAt);
  }, [userId]);

  const markRejectionSeen = useCallback(() => {
    if (!userId || !rejectedAt) {
      return;
    }
    setSeenRequestedAt(rejectedAt);
    saveSeenRejection(userId, rejectedAt).catch(() => undefined);
  }, [userId, rejectedAt]);

  const hasRejectionNotice =
    rejectedAt !== null && seenRequestedAt !== undefined && seenRequestedAt !== rejectedAt;

  return (
    <DoctorRequestNoticeContext.Provider value={{ hasRejectionNotice, markRejectionSeen }}>
      {children}
    </DoctorRequestNoticeContext.Provider>
  );
}

export function useDoctorRequestNotice() {
  return useContext(DoctorRequestNoticeContext);
}
