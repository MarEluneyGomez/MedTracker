import { ActivityIndicator, Pressable, StyleSheet, Text, View } from 'react-native';
import { colors } from '../theme/colors';

type AppButtonProps = {
  title: string;
  onPress: () => void;
  loading?: boolean;
  variant?: 'primary' | 'danger';
  hasNotice?: boolean;
};

export default function AppButton({
  title,
  onPress,
  loading,
  variant = 'primary',
  hasNotice = false,
}: AppButtonProps) {
  return (
    <Pressable
      onPress={onPress}
      disabled={loading}
      accessibilityLabel={hasNotice ? `${title}, tenés un aviso` : undefined}
      style={({ pressed }) => [
        styles.button,
        variant === 'danger' && styles.danger,
        pressed && styles.pressed,
        loading && styles.disabled,
      ]}
    >
      {loading ? (
        <ActivityIndicator color={colors.onPrimary} />
      ) : (
        <Text style={styles.text}>{title}</Text>
      )}
      {hasNotice ? <View style={styles.noticeDot} /> : null}
    </Pressable>
  );
}

const NOTICE_DOT_SIZE = 16;

const styles = StyleSheet.create({
  button: {
    backgroundColor: colors.primary,
    paddingVertical: 14,
    paddingHorizontal: 24,
    borderRadius: 12,
    alignItems: 'center',
  },
  danger: {
    backgroundColor: colors.error,
  },
  text: {
    color: colors.onPrimary,
    fontSize: 16,
    fontWeight: '600',
  },
  pressed: {
    opacity: 0.8,
  },
  disabled: {
    opacity: 0.6,
  },
  noticeDot: {
    position: 'absolute',
    top: -NOTICE_DOT_SIZE / 3,
    right: -NOTICE_DOT_SIZE / 3,
    width: NOTICE_DOT_SIZE,
    height: NOTICE_DOT_SIZE,
    borderRadius: NOTICE_DOT_SIZE / 2,
    borderWidth: 2,
    borderColor: colors.surface,
    backgroundColor: colors.error,
  },
});
