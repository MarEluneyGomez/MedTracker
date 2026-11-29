import { Ionicons } from '@expo/vector-icons';
import { useState } from 'react';
import { FlatList, Modal, Pressable, StyleSheet, Text, View } from 'react-native';
import { SafeAreaProvider, SafeAreaView } from 'react-native-safe-area-context';
import { colors } from '../theme/colors';
import { fieldError, fieldLabel } from '../theme/typography';
import { PROVINCES } from '../utils/doctorRequest';
import { normalizeForSearch } from '../utils/text';
import TextField from './TextField';

const LABEL = 'Provincia de la matrícula';
const PLACEHOLDER = 'Elegí la provincia';

type ProvincePickerProps = {
  value: string | null;
  onChange: (province: string) => void;
  error?: string;
};

export default function ProvincePicker({ value, onChange, error }: ProvincePickerProps) {
  const [isOpen, setIsOpen] = useState(false);
  const [query, setQuery] = useState('');

  const search = normalizeForSearch(query.trim());
  const results = PROVINCES.filter((province) => normalizeForSearch(province).includes(search));

  function open() {
    setQuery('');
    setIsOpen(true);
  }

  function choose(province: string) {
    onChange(province);
    setIsOpen(false);
  }

  return (
    <View>
      <Text style={styles.label}>{LABEL}</Text>
      <Pressable
        style={[styles.field, error ? styles.fieldError : null]}
        onPress={open}
        accessibilityRole="button"
        accessibilityLabel={`${LABEL}: ${value ?? PLACEHOLDER}`}
      >
        <Text style={value ? styles.value : styles.placeholder}>{value ?? PLACEHOLDER}</Text>
        <Ionicons name="chevron-down" size={20} color={colors.textSecondary} />
      </Pressable>
      {error ? <Text style={styles.error}>{error}</Text> : null}

      <Modal visible={isOpen} animationType="slide" onRequestClose={() => setIsOpen(false)}>
        <SafeAreaProvider>
          <SafeAreaView style={styles.modal}>
            <View style={styles.header}>
              <Text style={styles.title}>{LABEL}</Text>
              <Pressable
                style={styles.close}
                onPress={() => setIsOpen(false)}
                accessibilityRole="button"
              >
                <Text style={styles.closeText}>Cerrar</Text>
              </Pressable>
            </View>
            <TextField
              label="Buscar"
              icon="search"
              placeholder="Escribí el nombre de la provincia"
              value={query}
              onChangeText={setQuery}
              autoCapitalize="none"
            />
            <FlatList
              data={results}
              keyExtractor={(province) => province}
              keyboardShouldPersistTaps="handled"
              contentContainerStyle={styles.list}
              renderItem={({ item }) => (
                <Pressable
                  style={[styles.option, item === value ? styles.optionChosen : null]}
                  onPress={() => choose(item)}
                  accessibilityRole="button"
                  accessibilityState={{ selected: item === value }}
                >
                  <Text style={styles.optionText}>{item}</Text>
                  {item === value ? (
                    <Ionicons name="checkmark" size={22} color={colors.primary} />
                  ) : null}
                </Pressable>
              )}
              ListEmptyComponent={
                <Text style={styles.hint}>No hay provincias con ese nombre.</Text>
              }
            />
          </SafeAreaView>
        </SafeAreaProvider>
      </Modal>
    </View>
  );
}

const styles = StyleSheet.create({
  label: fieldLabel,
  field: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    minHeight: 48,
    paddingHorizontal: 14,
    borderWidth: 1,
    borderColor: colors.borderStrong,
    borderRadius: 12,
    backgroundColor: colors.surface,
  },
  fieldError: {
    borderColor: colors.error,
  },
  value: {
    flex: 1,
    fontSize: 16,
    color: colors.text,
  },
  placeholder: {
    flex: 1,
    fontSize: 16,
    color: colors.textSecondary,
  },
  error: { ...fieldError, marginTop: 4 },
  modal: {
    flex: 1,
    paddingHorizontal: 16,
    backgroundColor: colors.background,
  },
  header: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    paddingVertical: 12,
  },
  title: {
    flex: 1,
    fontSize: 22,
    fontWeight: 'bold',
    color: colors.text,
  },
  close: {
    minHeight: 44,
    justifyContent: 'center',
    paddingLeft: 12,
  },
  closeText: {
    fontSize: 16,
    fontWeight: '600',
    color: colors.primary,
  },
  list: {
    paddingVertical: 12,
    gap: 8,
  },
  option: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    minHeight: 52,
    paddingHorizontal: 14,
    borderWidth: 1,
    borderColor: colors.border,
    borderRadius: 12,
    backgroundColor: colors.surface,
  },
  optionChosen: {
    borderColor: colors.primary,
  },
  optionText: {
    flex: 1,
    fontSize: 16,
    color: colors.text,
  },
  hint: {
    fontSize: 15,
    color: colors.textSecondary,
  },
});
