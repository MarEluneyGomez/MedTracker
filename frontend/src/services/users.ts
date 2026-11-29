import type { DoctorLicense, User, UserSummary } from '../types/api';
import { apiRequest } from './api';

export function getUserSummary(id: string): Promise<UserSummary> {
  return apiRequest<UserSummary>('GET', `/users/${id}`);
}

export function getOwnProfile(userId: string): Promise<User> {
  return apiRequest<User>('GET', `/users/${userId}`);
}

export function requestDoctor(license: DoctorLicense): Promise<void> {
  return apiRequest<void>('PUT', '/users/me/doctor-request', license);
}
