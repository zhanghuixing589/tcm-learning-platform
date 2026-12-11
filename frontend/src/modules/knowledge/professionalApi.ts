import { api } from '../../shared/api/client';
import type { Envelope } from '../../shared/api/types';
export interface ProfessionalDomain { id: string; code: string; name: string; keywords: string[]; active: boolean; lockVersion: number }
export interface ProfessionalClassification { taskId: string; domainNames?: Record<string, string>; state: 'PENDING' | 'CONFIRMED' | 'NOT_REQUIRED'; systemDomainIds: string[]; supplementDomainIds: string[]; requiredDomainIds: string[]; lockVersion: number }
export interface ProfessionalGrant { id: string; userId: string; domainId: string; operation: string; startsAt: string; expiresAt: string; status: string; evidence: string; verifiedBy: string; reason: string; lockVersion: number }
async function get<T>(url: string, params?: object) { return (await api.http.get<Envelope<T>>(url, { params })).data.data; }
async function write<T>(url: string, body: object, patch = false) { return (await api.http[patch ? 'patch' : 'post']<Envelope<T>>(url, body)).data.data; }
export const professionalApi = {
  submissionDomains: () => get<ProfessionalDomain[]>('/professional/submission-domains'),
  domains: (admin = false) => get<ProfessionalDomain[]>(admin ? '/admin/professional/domains' : '/professional/domains'),
  saveDomain: (body: object, id?: string) => write<ProfessionalDomain>(`/admin/professional/domains${id ? '/' + id : ''}`, body, !!id),
  grants: (userId: string) => get<ProfessionalGrant[]>('/admin/professional/authorizations', { userId }),
  saveGrant: (body: object, id?: string) => write<ProfessionalGrant>(`/admin/professional/authorizations${id ? '/' + id : ''}`, body, !!id),
  classification: (kind: string, id: string) => get<ProfessionalClassification>(`/professional/classifications/${kind}/${id}`),
  supplement: (task: string, body: object) => write<ProfessionalClassification>(`/professional/classifications/${task}/supplement`, body),
  confirm: (task: string, body: object) => write<ProfessionalClassification>(`/reviews/${task}/professional-confirmation`, body),
};
