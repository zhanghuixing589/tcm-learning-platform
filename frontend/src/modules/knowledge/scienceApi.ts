import { api } from '../../shared/api/client';
import type { Envelope, Page } from '../../shared/api/types';
import type { UnitSummary, ReadingUnit, ReadingProgress, Outline, ReadingMode, ReaderCapabilities, ReaderWarning } from './readerApi';

// Independent science objects: publication, review and reader permissions are checked by their own APIs.
export interface ScienceRights { licenseType: 'UNKNOWN' | 'OWNED' | 'AUTHORIZED' | 'PUBLIC_DOMAIN' | 'OPEN_LICENSE'; copyrightSource?: string; authorizationScope?: string; publicReadingAllowed: boolean; publicDownloadAllowed: boolean }
export interface ScienceInput { fileId: string; title: string; rights: ScienceRights; expectedRevisionId?: string; metadata?: Record<string, unknown> }
export interface ScienceResource { originSourceId?: string | null; id: string; revisionId: string; versionNo: number; title: string; fileId: string; rights: ScienceRights; reviewState: string; professionalState: string; publicationState: string; lockVersion: number; productId: string | null; processingState: string; submittedBy: string; publishedRevisionId: string | null; currentRevisionId: string | null; currentTakedownEventId: string | null; catalogKind: string; catalogConfig: Record<string, unknown>; sortOrder: number; featured: boolean; metadata: Record<string, unknown>; riskLevel: string; systemRiskLevel: string; riskBasis?: string; riskRuleVersion?: string; exemptionReason?: string; requiredDomainIds: string[]; access: { read: boolean; download: boolean }; reviews: { id: string; purpose: string; status: string; lockVersion: number; reviewerId?: string; reviewNote?: string; reviewedAt?: string }[]; publicationEvents: { id: string; revisionId: string; actorId: string; action: string; category: string; reason: string; basis: string; impactScope: string[]; createdAt: string }[] }
export interface ScienceProcess { productId: string; jobId: string | null; status: string }
export interface ScienceReading { resourceId: string; revisionId: string; edition: { id: string; format: string; layoutMode: string; capabilities: ReaderCapabilities; availableReadingModes: ReadingMode[]; warnings: ReaderWarning[]; overallOutcome: string }; outline: Outline[]; units: UnitSummary[]; assets: { id: string; ref: string; mimeType: string }[]; progress: ReadingProgress | null }
export interface ScienceCase { id: string; resourceId: string; revisionId: string; type: string; category: string; takedownEventId: string | null; originalTaskId: string | null; requestedBy: string; reason: string; evidence: string[]; requiredDomainIds: string[]; status: string; outcome: string | null; resolution: string | null; lockVersion: number; tasks: { id: string; status: string; purpose: string; reviewerId: string | null; lockVersion: number }[]; originalOpinions: { id: string; domainId: string; reviewerId: string; outcome: string; note: string; evidence: string[]; basisHash: string }[] }
export const scienceLabels: Record<string, string> = { LOW: '低风险', GENERAL: '一般专业内容', HIGH: '高风险', UNKNOWN: '待判定，须专业复核', UNDETERMINED: '待判定', REQUIRED: '需要专业复核', NOT_REQUIRED: '已确认低风险免复核', IN_REVIEW: '审核中', APPROVED: '已通过', REJECTED: '已退回', DISPUTED: '专业争议待复核', NEEDS_EVIDENCE: '须补充依据', DRAFT: '草稿', PUBLISHED: '已发布', SUSPENDED: '已下架', OPEN: '待处理', RESOLVED: '复核已结束', UPHOLD: '维持下架', RESTORE_ALLOWED: '允许另行恢复发布', REVISE_REQUIRED: '须修改重审', OPERATIONS: '运营审核', PROFESSIONAL: '专业复核', DISPUTE: '专业争议复核', TAKEDOWN: '运营下架复核', TAKEDOWN_MEDICAL: '医学下架复核', WITHDRAWN: '已撤回' };
async function get<T>(path: string, params?: object) { return (await api.http.get<Envelope<T>>(path, { params })).data.data; }
async function post<T>(path: string, input?: object) { return (await api.http.post<Envelope<T>>(path, input)).data.data; }
const root = '/science/resources';
export interface RecentReading {
  id:string; revisionId:string; title:string; unitTitle:string|null; unitNo:number; updatedAt:string|null;
}
export const scienceApi = {
  history: (limit = 20) => get<RecentReading[]>('/science/reading-history', {limit}),
  upload: async (file: File) => { const body = new FormData(); body.append('file', file); return (await api.http.post<Envelope<{ id: string; sha256: string }>>('/science/files', body)).data.data; },
  fromSource: (id:string, expectedVersion:number, requestKey:string, draft:ScienceInput) =>
    post<ScienceResource>(`${root}/from-source/${encodeURIComponent(id)}`, {expectedVersion,requestKey,draft}),
  create: (input: ScienceInput) => post<ScienceResource>(root, input),
  revise: (id: string, input: ScienceInput) => post<ScienceResource>(`${root}/${id}/revisions`, input),
  detail: (id: string, revisionId?: string) => get<ScienceResource>(`${root}/${id}`, { revisionId }),
  mine: (page = 1, pageSize = 20) => get<{ items: ScienceResource[]; total: number; page: number; pageSize: number }>(root, { page, pageSize }),
  process: (id: string) => post<ScienceProcess>(`${root}/${id}/process`),
  reader: (id: string, revisionId?: string) => get<ScienceReading>(`${root}/${id}/reader`, { revisionId }),
  unit: (id: string, unit: string, revisionId?: string, mode?: string) => get<ReadingUnit>(`${root}/${id}/reader/units/${unit}`, { revisionId, mode }),
  progress: (id: string, revisionId?: string) => get<ReadingProgress | null>(`${root}/${id}/reading-progress`, { revisionId }),
  saveProgress: async (id: string, input: object, revisionId?: string) => (await api.http.put<Envelope<ReadingProgress>>(`${root}/${id}/reading-progress`, input, { params: { revisionId } })).data.data,
  file: async (id: string, revisionId?: string) => (await api.http.get<Blob>(`${root}/${id}/file`, { responseType: 'blob', params: { revisionId } })).data,
  asset: async (id: string, asset: string, revisionId?: string) => (await api.http.get<Blob>(`${root}/${id}/reader/assets/${asset}`, { responseType: 'blob', params: { revisionId } })).data,
  catalog: (params: object) => get<Page<ScienceResource>>('/science/catalog', params),
  operations: (page = 1) => get<Page<ScienceResource>>('/science/operations', { page }),
  submit: (r: ScienceResource) => post<ScienceResource>(`${root}/${r.id}/submit`, { revisionId: r.revisionId, lockVersion: r.lockVersion }),
  risk: (r: ScienceResource, riskLevel: string, basis: string, exemptionReason: string) => post<ScienceResource>(`${root}/${r.id}/risk`, { revisionId: r.revisionId, lockVersion: r.lockVersion, riskLevel, basis, exemptionReason }),
  refer: (r: ScienceResource) => post<{ taskId: string; reused: boolean }>(`${root}/${r.id}/professional-referral`, { revisionId: r.revisionId, lockVersion: r.lockVersion }),
  publish: (r: ScienceResource) => post<ScienceResource>(`${root}/${r.id}/publish`, { revisionId: r.revisionId, lockVersion: r.lockVersion }),
  takedown: (r: ScienceResource, body: object) => post<ScienceResource>(`${root}/${r.id}/takedown`, { ...body, revisionId: r.publishedRevisionId, lockVersion: r.lockVersion }),
  restore: (r: ScienceResource) => post<ScienceResource>(`${root}/${r.id}/restore`, { revisionId: r.publishedRevisionId, lockVersion: r.lockVersion }),
  revoke: (r: ScienceResource, reason: string, basis: string) => post<ScienceResource>(`${root}/${r.id}/rights-revocation`, { revisionId: r.publishedRevisionId, lockVersion: r.lockVersion, reason, basis }),
  configure: async (r: ScienceResource, body: object) => (await api.http.patch<Envelope<ScienceResource>>(`${root}/${r.id}/catalog`, { ...body, lockVersion: r.lockVersion })).data.data,
  sharedRisk: (r: ScienceResource, body: object) => post<{ impactIds: string[] }>(`${root}/${r.id}/shared-risks`, { ...body, revisionId: r.revisionId }),
  cases: () => get<ScienceCase[]>('/science/cases'),
  caseDetail: (id: string) => get<ScienceCase>(`/science/cases/${id}`),
  requestReview: (event: string, reason: string, evidence: string[]) => post<ScienceCase>(`/science/takedowns/${event}/reviews`, { reason, evidence }),
  coordinate: (item: ScienceCase, assignments: object[], basis: string) => post<ScienceCase>(`/science/cases/${item.id}/coordinate`, { assignments, basis, lockVersion: item.lockVersion }),
  caseMedical: (id: string, basis: string) => post<ScienceCase>(`/science/cases/${id}/medical-referral`, { basis }),
  decide: (task: string, body: object) => post<Record<string, unknown>>(`/reviews/${task}/decisions`, body),
  preview: async (id: string, revisionId: string) => (await api.http.get<Blob>(`${root}/${id}/original-preview`, { responseType: 'blob', params: { revisionId } })).data,

};
