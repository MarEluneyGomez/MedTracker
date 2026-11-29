import type { Doctor, DoctorLicense, LicenseType } from '../types/api';

export const PROVINCES = [
  'Buenos Aires',
  'Catamarca',
  'Chaco',
  'Chubut',
  'Ciudad Autónoma de Buenos Aires',
  'Córdoba',
  'Corrientes',
  'Entre Ríos',
  'Formosa',
  'Jujuy',
  'La Pampa',
  'La Rioja',
  'Mendoza',
  'Misiones',
  'Neuquén',
  'Río Negro',
  'Salta',
  'San Juan',
  'San Luis',
  'Santa Cruz',
  'Santa Fe',
  'Santiago del Estero',
  'Tierra del Fuego',
  'Tucumán',
];

export const LICENSE_TYPE_LABELS: Record<LicenseType, string> = {
  NATIONAL: 'Nacional',
  PROVINCIAL: 'Provincial',
};

export type DoctorRequestForm = {
  specialty: string;
  licenseType: LicenseType | null;
  licenseNumber: string;
  confirmLicenseNumber: string;
  licenseProvince: string | null;
};

export type DoctorRequestErrors = Partial<Record<keyof DoctorRequestForm, string>>;

export const EMPTY_DOCTOR_REQUEST_FORM: DoctorRequestForm = {
  specialty: '',
  licenseType: null,
  licenseNumber: '',
  confirmLicenseNumber: '',
  licenseProvince: null,
};

const SPECIALTY_MAX_LENGTH = 100;
const HAS_LETTER = /\p{L}/u;
const FORBIDDEN_IN_SPECIALTY = /[\p{Cc}\p{Cf}\p{Zl}\p{Zp}]|(?! )\p{Zs}/u;
const LICENSE_NUMBER = /^(?=.{1,20}$)(?=.*[1-9])[A-Za-z0-9]+(?:-[A-Za-z0-9]+)*$/;

function normalizeLicenseNumber(licenseNumber: string): string {
  return licenseNumber.trim().toUpperCase();
}

export function validateDoctorRequest(form: DoctorRequestForm): DoctorRequestErrors {
  const errors: DoctorRequestErrors = {};
  const specialty = form.specialty.trim();
  if (
    !specialty ||
    specialty.length > SPECIALTY_MAX_LENGTH ||
    !HAS_LETTER.test(specialty) ||
    FORBIDDEN_IN_SPECIALTY.test(specialty)
  ) {
    errors.specialty = 'Ingresá tu especialidad, por ejemplo "Cardiología".';
  }
  if (!form.licenseType) {
    errors.licenseType = 'Elegí si tu matrícula es nacional o provincial.';
  }
  if (!LICENSE_NUMBER.test(form.licenseNumber.trim())) {
    errors.licenseNumber =
      'El número puede tener hasta 20 letras y números, separados por guiones.';
  }
  if (
    normalizeLicenseNumber(form.confirmLicenseNumber) !== normalizeLicenseNumber(form.licenseNumber)
  ) {
    errors.confirmLicenseNumber = 'Los números de matrícula no coinciden.';
  }
  if (form.licenseType === 'PROVINCIAL' && !form.licenseProvince) {
    errors.licenseProvince = 'Elegí la provincia de tu matrícula.';
  }
  return errors;
}

export function toDoctorRequestForm(license: DoctorLicense): DoctorRequestForm {
  return {
    specialty: license.specialty,
    licenseType: license.licenseType,
    licenseNumber: license.licenseNumber,
    confirmLicenseNumber: '',
    licenseProvince: license.licenseProvince,
  };
}

export function toDoctorLicense(form: DoctorRequestForm): DoctorLicense {
  if (!form.licenseType) {
    throw new Error('Falta el tipo de matrícula');
  }
  return {
    specialty: form.specialty.trim(),
    licenseType: form.licenseType,
    licenseNumber: normalizeLicenseNumber(form.licenseNumber),
    licenseProvince: form.licenseType === 'PROVINCIAL' ? form.licenseProvince : null,
  };
}

export function describeLicense({
  licenseType,
  licenseNumber,
  licenseProvince,
}: DoctorLicense): string {
  const description = `Matrícula ${LICENSE_TYPE_LABELS[licenseType].toLowerCase()} ${licenseNumber}`;
  return licenseProvince ? `${description} (${licenseProvince})` : description;
}

export function licenseOf({
  specialty,
  licenseType,
  licenseNumber,
  licenseProvince,
}: Doctor): DoctorLicense | null {
  if (!specialty || !licenseType || !licenseNumber) {
    return null;
  }
  return { specialty, licenseType, licenseNumber, licenseProvince };
}
