import type {
  CaregiverLink,
  CaregiverSearchResult,
  IncomingCaregiverRequest,
  OutgoingCaregiverRequest,
} from '../types/api';
import { apiRequest } from './api';

export async function findCaregiverByEmail(email: string): Promise<CaregiverSearchResult | null> {
  const results = await apiRequest<CaregiverSearchResult[]>(
    'POST',
    '/caregiver-requests/caregiver-search',
    { email: email.trim() },
  );
  return results[0] ?? null;
}

export function sendCaregiverRequest(caregiverId: string): Promise<void> {
  return apiRequest<void>('POST', '/caregiver-requests', { caregiverId });
}

export function getOutgoingCaregiverRequests(): Promise<OutgoingCaregiverRequest[]> {
  return apiRequest<OutgoingCaregiverRequest[]>('GET', '/caregiver-requests/outgoing');
}

export function cancelCaregiverRequest(caregiverId: string): Promise<void> {
  return apiRequest<void>('DELETE', `/caregiver-requests/${caregiverId}`);
}

export function getIncomingCaregiverRequests(): Promise<IncomingCaregiverRequest[]> {
  return apiRequest<IncomingCaregiverRequest[]>('GET', '/caregiver-requests/incoming');
}

export function acceptCaregiverRequest(patientId: string): Promise<CaregiverLink> {
  return apiRequest<CaregiverLink>('PUT', `/caregiver-requests/${patientId}/accept`);
}

export function rejectCaregiverRequest(patientId: string): Promise<void> {
  return apiRequest<void>('PUT', `/caregiver-requests/${patientId}/reject`);
}
