import AsyncStorage from '@react-native-async-storage/async-storage';

const SEEN_HISTORY_PREFIX = 'medtracker.medical-history-seen:';

export async function loadSeenHistoryIds(userId: string): Promise<string[] | null> {
  try {
    const saved = await AsyncStorage.getItem(SEEN_HISTORY_PREFIX + userId);
    return saved ? (JSON.parse(saved) as string[]) : null;
  } catch {
    return null;
  }
}

export function saveSeenHistoryIds(userId: string, ids: string[]): Promise<void> {
  return AsyncStorage.setItem(SEEN_HISTORY_PREFIX + userId, JSON.stringify(ids));
}
