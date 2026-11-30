export type UserRole = 'PATIENT' | 'CAREGIVER' | 'DOCTOR';

export type LicenseType = 'NATIONAL' | 'PROVINCIAL';

export type DoctorRequestStatus = 'PENDING' | 'APPROVED' | 'REJECTED';

export type DoctorLicense = {
  specialty: string;
  licenseType: LicenseType;
  licenseNumber: string;
  licenseProvince: string | null;
};

export type DoctorRequest = DoctorLicense & {
  status: DoctorRequestStatus;
  requestedAt: string;
  rejectionReason?: string | null;
};

export type User = {
  id: string;
  name: string;
  email: string;
  role: UserRole;
  fcmToken: string | null;
  createdAt: string;
  updatedAt: string;
  doctorRequest?: DoctorRequest | null;
};

export type Medication = {
  id: number;
  name: string;
  administrationForm: string;
  createdAt: string;
  updatedAt: string;
};

export type Treatment = {
  id: string;
  userId: string;
  medicationId: number;
  dosage: string;
  frequency: string;
  startDate: string;
  endDate: string | null;
  startTime: string | null;
  endTime: string | null;
  completed: boolean;
  hasActiveReminders: boolean;
};

export type WeekDay = 'MON' | 'TUE' | 'WED' | 'THU' | 'FRI' | 'SAT' | 'SUN';

export type Reminder = {
  id: string;
  treatmentId: string;
  time: string;
  daysOfWeek: WeekDay[] | null;
  intervalDays: number | null;
  startDate: string | null;
  message: string;
  active: boolean;
};

export type DoseStatus = 'PENDING' | 'CONFIRMED' | 'SKIPPED';

export type Dose = {
  id: string;
  reminderId: string;
  scheduledAt: string;
  confirmedAt: string | null;
  status: DoseStatus;
};

export type Notification = {
  id: string;
  userId: string;
  reminderId: string | null;
  message: string;
  read: boolean;
  sentAt: string;
};

export type CaregiverLink = {
  caregiverId: string;
  patientId: string;
  createdAt: string;
  updatedAt: string;
};

export type CaregiverRequestStatus = 'PENDING' | 'ACCEPTED' | 'REJECTED';

export type CaregiverSearchResult = {
  id: string;
  name: string;
};

export type IncomingCaregiverRequest = {
  patientId: string;
  patientName: string;
  requestedAt: string;
};

export type OutgoingCaregiverRequest = {
  caregiverId: string;
  caregiverName: string;
  status: CaregiverRequestStatus;
  requestedAt: string;
  respondedAt: string | null;
};

export type AppointmentStatus = 'PENDING' | 'CONFIRMED' | 'CANCELLED';

export type MedicalAppointment = {
  id: string;
  patientId: string;
  doctorId: string;
  dateTime: string;
  reason: string;
  status: AppointmentStatus;
};

export type Doctor = {
  id: string;
  name: string;
  specialty: string | null;
  licenseType: LicenseType | null;
  licenseNumber: string | null;
  licenseProvince: string | null;
};

export type UserSummary = {
  id: string;
  name: string;
  email: string;
  role: UserRole;
};

export type MedicalHistory = {
  id: string;
  patientId: string;
  diagnosis: string;
  notes: string | null;
  recordDate: string;
  authorId?: string | null;
  authorName?: string | null;
  authorRole?: UserRole | null;
};
