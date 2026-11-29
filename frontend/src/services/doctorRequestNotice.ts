import AsyncStorage from '@react-native-async-storage/async-storage';

const SEEN_REJECTION_PREFIX = 'medtracker.doctor-request-rejection-seen:';

export async function loadSeenRejection(userId: string): Promise<string | null> {
  try {
    return await AsyncStorage.getItem(SEEN_REJECTION_PREFIX + userId);
  } catch {
    return null;
  }
}

export function saveSeenRejection(userId: string, requestedAt: string): Promise<void> {
  return AsyncStorage.setItem(SEEN_REJECTION_PREFIX + userId, requestedAt);
}
